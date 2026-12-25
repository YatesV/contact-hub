package com.yatesv.contacthub.engine

import com.yatesv.contacthub.Hub
import com.yatesv.contacthub.data.HubLog
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONArray
import org.json.JSONObject
import java.math.BigInteger
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Locking and signing for live games. A game's random key gives each side a place on the relays (a signing key), and
 * locks what's left there, so relays only see scrambled bytes. The same as docs/play/live.js, which has the details.
 */
object LiveLock {
    private const val KIND = 30078
    private const val SPOT = "orbit-game"
    private val P = BigInteger("FFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFEFFFFFC2F", 16)
    private val N = BigInteger("FFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFEBAAEDCE6AF48A03BBFD25E8CD0364141", 16)
    private val G = BigInteger("79BE667EF9DCBBAC55A06295CE870B07029BFCDB2DCE28D959F2815B16F81798", 16) to BigInteger("483ADA7726A3C4655DA4FBFC0E1108A8FD17B448A68554199C47D08FFB10D4B8", 16)
    private val two = BigInteger.TWO
    private val rnd = SecureRandom()

    /** One side's place. [secret] signs, [pub] is the public name of it. */
    class Side(val secret: BigInteger, val pub: String)
    private val sides = ConcurrentHashMap<String, Side>()

    private fun sha(vararg p: ByteArray) = MessageDigest.getInstance("SHA-256").run { p.forEach { update(it) }; digest() }
    fun hex(b: ByteArray) = b.joinToString("") { "%02x".format(it) }
    private fun num(b: ByteArray) = BigInteger(1, b)
    private fun bytes(n: BigInteger) = n.toByteArray().let { b -> ByteArray(32).also { o -> val c = minOf(32, b.size); System.arraycopy(b, b.size - c, o, 32 - c, c) } }

    private fun add(a: Pair<BigInteger, BigInteger>?, b: Pair<BigInteger, BigInteger>?): Pair<BigInteger, BigInteger>? {
        if (a == null) return b; if (b == null) return a
        if (a.first == b.first && a.second != b.second) return null
        val l = if (a.first == b.first) a.first.pow(2) * BigInteger.valueOf(3) * (a.second * two).modInverse(P) else (b.second - a.second) * (b.first - a.first).modInverse(P)
        val x = (l * l - a.first - b.first).mod(P)
        return x to (l * (a.first - x) - a.second).mod(P)
    }
    private fun mul(k: BigInteger): Pair<BigInteger, BigInteger> { var r: Pair<BigInteger, BigInteger>? = null; var q: Pair<BigInteger, BigInteger>? = G; for (i in 0 until k.bitLength()) { if (k.testBit(i)) r = add(r, q); q = add(q, q) }; return r!! }
    private fun tagged(tag: String, vararg p: ByteArray): ByteArray { val t = sha(tag.toByteArray()); return sha(t, t, *p) }

    /** A BIP-340 signature, which is what relays check. */
    fun sign(msg: ByteArray, secret: BigInteger, aux: ByteArray = ByteArray(32).also { rnd.nextBytes(it) }): String {
        val p = mul(secret); val d = if (p.second.testBit(0)) N - secret else secret; val px = bytes(p.first)
        val t = bytes(d.xor(num(tagged("BIP0340/aux", aux))))
        val k0 = num(tagged("BIP0340/nonce", t, px, msg)).mod(N); val r = mul(k0); val k = if (r.second.testBit(0)) N - k0 else k0; val rx = bytes(r.first)
        val e = num(tagged("BIP0340/challenge", rx, px, msg)).mod(N)
        return hex(rx) + hex(bytes((k + e * d).mod(N)))
    }

    /** [who]: 'a' made the key, 'b' got it in a link. */
    fun side(key: String, who: Char): Side = sides.getOrPut("$who$key") { val s = num(sha("orbit-$who:$key".toByteArray())).mod(N - BigInteger.ONE) + BigInteger.ONE; Side(s, hex(bytes(mul(s).first))) }

    private fun cipher(mode: Int, key: String, iv: ByteArray) = Cipher.getInstance("AES/GCM/NoPadding").apply { init(mode, SecretKeySpec(sha("orbit-lock:$key".toByteArray()), "AES"), GCMParameterSpec(128, iv)) }
    fun seal(key: String, text: String): String { val iv = ByteArray(12).also { rnd.nextBytes(it) }; return Base64.getEncoder().encodeToString(iv + cipher(Cipher.ENCRYPT_MODE, key, iv).doFinal(text.toByteArray())) }
    /** Null unless it was locked with the same key. */
    fun unseal(key: String, text: String): String? = runCatching { val b = Base64.getDecoder().decode(text); String(cipher(Cipher.DECRYPT_MODE, key, b.copyOf(12)).doFinal(b, 12, b.size - 12)) }.getOrNull()

    /** What goes to a relay. Written out by hand because the signature is over these exact characters. */
    private fun event(s: Side, kind: Int, tags: String, content: String, at: Long): Pair<String, String> {
        val hash = sha("[0,\"${s.pub}\",$at,$kind,$tags,\"$content\"]".toByteArray()); val id = hex(hash)
        return id to "{\"id\":\"$id\",\"pubkey\":\"${s.pub}\",\"created_at\":$at,\"kind\":$kind,\"tags\":$tags,\"content\":\"$content\",\"sig\":\"${sign(hash, s.secret)}\"}"
    }
    fun turn(s: Side, sealed: String, at: Long) = event(s, KIND, "[[\"d\",\"$SPOT\"],[\"expiration\",\"${at + 7 * 86400}\"]]", sealed, at)
    fun auth(s: Side, relay: String, challenge: String) = event(s, 22242, "[[\"relay\",${JSONObject.quote(relay)}],[\"challenge\",\"${challenge.filter { it.isLetterOrDigit() || it in "-_=+." }}\"]]", "", System.currentTimeMillis() / 1000).second
    fun ask(authors: Collection<String>) = "[\"REQ\",\"g\",{\"authors\":${JSONArray(authors)},\"kinds\":[$KIND],\"#d\":[\"$SPOT\"]}]"
}

/** Open lines to the relays. [authors] = the places to watch; [onEvent] gets the place, what's in it, and when it was left there. */
class LiveRelay(private val urls: List<String>, val authors: Set<String>, private val me: LiveLock.Side?, private val onEvent: (String, String, Long) -> Unit) {
    private val socks = ConcurrentHashMap<String, WebSocket>()
    private val open = ConcurrentHashMap.newKeySet<String>()
    private val waiting = ConcurrentHashMap<String, CompletableDeferred<Unit>>()
    /** The newest turn per place, sent again to a relay that comes back. */
    private val out = ConcurrentHashMap<String, String>()
    private val told = ConcurrentHashMap.newKeySet<String>()
    private val first = CompletableDeferred<Unit>(); private val everyone = CompletableDeferred<Unit>()
    @Volatile private var closed = false

    init { urls.forEach { connect(it, 0) } }

    private fun hello(ws: WebSocket) { if (authors.isNotEmpty()) ws.send(LiveLock.ask(authors)); out.values.forEach { ws.send(it) } }

    private fun connect(url: String, tries: Int) {
        if (closed) return
        var again = 2; var fails = tries
        fun gone(ws: WebSocket) {
            open -= url
            if (!closed && socks.remove(url, ws)) Hub.scope.launch { delay(1000L shl minOf(fails, 5)); connect(url, fails + 1) }
        }
        val req = runCatching { Request.Builder().url(url).header("User-Agent", "Orbit").build() }.getOrNull() ?: return
        socks[url] = client.newWebSocket(req, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) { if (closed) webSocket.cancel() else { open += url; hello(webSocket) } }
            override fun onMessage(webSocket: WebSocket, text: String) {
                if (closed || text.length > 20_000) return
                val m = runCatching { JSONArray(text) }.getOrNull() ?: return
                fails = 0
                when (m.optString(0)) {
                    "EVENT" -> m.optJSONObject(2)?.let { e -> if (e.optString("pubkey") in authors) runCatching { onEvent(e.getString("pubkey"), e.getString("content"), e.getLong("created_at") * 1000) }.onFailure { HubLog.w("Live", "bad event", it) } }
                    "EOSE" -> { told += url; first.complete(Unit); if (told.size >= urls.size) everyone.complete(Unit) }
                    "OK" -> if (m.optBoolean(2)) waiting[m.optString(1)]?.complete(Unit) else if (m.optString(3).startsWith("auth-required") && again-- > 0) retry(webSocket)
                    "CLOSED" -> if (m.optString(2).startsWith("auth-required") && again-- > 0) retry(webSocket)
                    "AUTH" -> me?.let { webSocket.send("[\"AUTH\",${LiveLock.auth(it, url, m.optString(1).take(200))}]") }
                }
            }
            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) { webSocket.close(1000, null); gone(webSocket) }
            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) = gone(webSocket)
        })
    }
    private fun retry(ws: WebSocket) { Hub.scope.launch { delay(400); hello(ws) } }

    /** Leaves a turn. True once any relay has it. */
    suspend fun publish(place: String, event: Pair<String, String>, ms: Long = 6000): Boolean {
        val done = CompletableDeferred<Unit>(); waiting[event.first] = done
        val line = "[\"EVENT\",${event.second}]"; out[place] = line
        open.forEach { socks[it]?.send(line) }
        return (withTimeoutOrNull(ms) { done.await() } != null).also { waiting.remove(event.first) }
    }

    /** Waits until what was left on the relays has been read: from the first one, and the others if they're quick. */
    suspend fun caughtUp(ms: Long = 9000): Boolean = withTimeoutOrNull(ms) { first.await(); withTimeoutOrNull(1500) { everyone.await() }; true } == true

    fun close() { closed = true; Hub.scope.launch(Dispatchers.IO) { socks.values.forEach { runCatching { if (!it.close(1000, null)) it.cancel() } } } }

    private companion object {
        val client by lazy { OkHttpClient.Builder().connectTimeout(7, TimeUnit.SECONDS).readTimeout(0, TimeUnit.SECONDS).pingInterval(40, TimeUnit.SECONDS).retryOnConnectionFailure(true).build() }
    }
}
