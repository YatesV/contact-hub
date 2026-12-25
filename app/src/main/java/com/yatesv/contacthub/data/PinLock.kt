package com.yatesv.contacthub.data

import android.content.Context
import android.os.SystemClock
import android.provider.Settings.Global
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/** Slow, salted key derivation shared by the PIN and the backup password. */
internal fun pbkdf2(secret: String, salt: ByteArray, iterations: Int): ByteArray {
    val spec = PBEKeySpec(secret.toCharArray(), salt, iterations, 256)
    try { return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded } finally { spec.clearPassword() }
}

/** How the PIN is stored: "v2:<rounds>:<digits>:<salt>:<hash>". Older builds stored a plain fast hash, which is replaced the next time the PIN is typed. */
object PinHash {
    private const val ROUNDS = 150_000

    fun make(pin: String, rounds: Int = ROUNDS): String {
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val b = Base64.getEncoder()
        return "v2:$rounds:${pin.length}:${b.encodeToString(salt)}:${b.encodeToString(pbkdf2(pin, salt, rounds))}"
    }

    fun isOld(stored: String) = stored.isNotBlank() && !stored.startsWith("v2:")

    /** How many digits the PIN has (so it can be checked once, when the last one is typed), or 0 if not known. */
    fun digits(stored: String): Int = if (stored.startsWith("v2:")) stored.split(':').getOrNull(2)?.toIntOrNull() ?: 0 else 0

    fun matches(pin: String, stored: String): Boolean = runCatching {
        if (stored.isBlank()) return false
        if (isOld(stored)) {
            val old = MessageDigest.getInstance("SHA-256").digest(("contacthub:" + pin).toByteArray()).joinToString("") { "%02x".format(it) }
            return MessageDigest.isEqual(old.toByteArray(), stored.toByteArray())
        }
        val (_, rounds, _, salt, hash) = stored.split(':')
        MessageDigest.isEqual(pbkdf2(pin, Base64.getDecoder().decode(salt), rounds.toInt()), Base64.getDecoder().decode(hash))
    }.getOrDefault(false)
}

/**
 * Limits PIN guesses. Five wrong tries, then a wait that gets longer each time. Saved, so closing Orbit
 * doesn't reset it, and timed by the phone's uptime, so changing the clock doesn't skip it.
 */
object PinTries {
    enum class Result { OK, WRONG, WAIT }

    /** Wait after this many wrong tries in a row. */
    fun waitAfter(wrong: Int): Long = when {
        wrong < 5 -> 0L
        wrong == 5 -> 30_000L
        wrong == 6 -> 60_000L
        wrong == 7 -> 5 * 60_000L
        wrong < 10 -> 15 * 60_000L
        else -> 60 * 60_000L
    }

    private fun prefs(ctx: Context) = ctx.applicationContext.getSharedPreferences("pintries", Context.MODE_PRIVATE)
    private fun boot(ctx: Context) = runCatching { Global.getInt(ctx.contentResolver, Global.BOOT_COUNT) }.getOrDefault(0)

    /** Milliseconds until another try is allowed (0 = now). */
    fun remaining(ctx: Context, now: Long = SystemClock.elapsedRealtime()): Long {
        val p = prefs(ctx)
        val wait = waitAfter(p.getInt("wrong", 0))
        if (wait == 0L) return 0
        // Restarted since: the uptime started over, so the whole wait counts from the restart
        val from = if (p.getInt("boot", 0) == boot(ctx)) p.getLong("at", 0) else 0L
        return (wait - (now - from)).coerceIn(0, wait)
    }

    fun wrong(ctx: Context) = prefs(ctx).getInt("wrong", 0)
    fun reset(ctx: Context) { prefs(ctx).edit().clear().commit() }

    /** Checks a PIN. The try is written down before it's checked, so closing Orbit mid-check doesn't get a free guess. Slow on purpose: call it off the main thread. */
    @Synchronized fun check(ctx: Context, pin: String, stored: String): Result {
        if (remaining(ctx) > 0) return Result.WAIT
        prefs(ctx).edit().putInt("wrong", wrong(ctx) + 1).putLong("at", SystemClock.elapsedRealtime()).putInt("boot", boot(ctx)).commit()
        if (!PinHash.matches(pin, stored)) return Result.WRONG
        reset(ctx)
        return Result.OK
    }
}
