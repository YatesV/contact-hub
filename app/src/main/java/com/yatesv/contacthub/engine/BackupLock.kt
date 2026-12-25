package com.yatesv.contacthub.engine

import android.content.Context
import com.yatesv.contacthub.data.pbkdf2
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.security.GeneralSecurityException
import java.security.SecureRandom
import java.util.Base64
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Locks backup files with a password you pick (AES-256-GCM, key made from the password with PBKDF2).
 * The password itself is never saved. The key made from it stays on this phone so the nightly backup can run;
 * any phone can open the file with the password.
 *
 * File: "ORBITBK1", rounds (4 bytes), salt (16), nonce (12), then the encrypted, compressed backup.
 */
object BackupLock {
    class NeedsPassword : Exception("This backup is locked. Enter its password.")
    class WrongPassword : Exception("That password doesn't open this backup.")
    class Damaged : Exception("This backup file is damaged or incomplete.")

    const val MIN_LENGTH = 8
    private const val ROUNDS = 600_000
    private val MAGIC = "ORBITBK1".toByteArray()
    private const val HEADER = 8 + 4 + 16 + 12

    class Key(val rounds: Int, val salt: ByteArray, val bytes: ByteArray)

    private fun prefs(ctx: Context) = ctx.applicationContext.getSharedPreferences("backuplock", Context.MODE_PRIVATE)

    fun isSet(ctx: Context) = prefs(ctx).contains("key")

    fun current(ctx: Context): Key? = runCatching {
        val p = prefs(ctx); val d = Base64.getDecoder()
        Key(p.getInt("rounds", 0), d.decode(p.getString("salt", null)!!), d.decode(p.getString("key", null)!!))
    }.getOrNull()?.takeIf { it.rounds > 0 && it.bytes.size == 32 }

    fun makeKey(password: String, salt: ByteArray = ByteArray(16).also { SecureRandom().nextBytes(it) }, rounds: Int = ROUNDS) =
        Key(rounds, salt, pbkdf2(password, salt, rounds))

    /** Slow on purpose: call it off the main thread. */
    fun setPassword(ctx: Context, password: String) {
        require(password.length >= MIN_LENGTH)
        val k = makeKey(password); val e = Base64.getEncoder()
        check(prefs(ctx).edit().putInt("rounds", k.rounds).putString("salt", e.encodeToString(k.salt)).putString("key", e.encodeToString(k.bytes)).commit()) { "couldn't save" }
    }

    fun isLocked(file: ByteArray) = file.size >= MAGIC.size && MAGIC.indices.all { file[it] == MAGIC[it] }

    fun lock(text: String, key: Key): ByteArray {
        val nonce = ByteArray(12).also { SecureRandom().nextBytes(it) }
        val header = ByteBuffer.allocate(HEADER).put(MAGIC).putInt(key.rounds).put(key.salt).put(nonce).array()
        val packed = ByteArrayOutputStream().also { o -> GZIPOutputStream(o).use { it.write(text.toByteArray()) } }.toByteArray()
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key.bytes, "AES"), GCMParameterSpec(128, nonce))
        c.updateAAD(header)
        return header + c.doFinal(packed)
    }

    /** Opens a locked file with [password], or with the key saved on this phone if it's the one that locked it. */
    fun open(file: ByteArray, password: String?, saved: Key?): String {
        if (file.size < HEADER + 16) throw Damaged()
        val b = ByteBuffer.wrap(file, MAGIC.size, HEADER - MAGIC.size)
        val rounds = b.int; val salt = ByteArray(16).also { b.get(it) }; val nonce = ByteArray(12).also { b.get(it) }
        // A broken or made-up number here could keep the phone busy for hours
        if (rounds !in 1..5_000_000) throw Damaged()
        val key = when {
            password != null -> pbkdf2(password, salt, rounds)
            saved != null && saved.salt.contentEquals(salt) && saved.rounds == rounds -> saved.bytes
            else -> throw NeedsPassword()
        }
        val packed = try {
            val c = Cipher.getInstance("AES/GCM/NoPadding")
            c.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, nonce))
            c.updateAAD(file, 0, HEADER)
            c.doFinal(file, HEADER, file.size - HEADER)
        } catch (e: GeneralSecurityException) { if (password != null) throw WrongPassword() else throw Damaged() }
        return GZIPInputStream(ByteArrayInputStream(packed)).use { it.readBytes().toString(Charsets.UTF_8) }
    }
}
