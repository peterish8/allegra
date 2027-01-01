package com.peterish8.luvlyrics.data

import android.content.Context
import android.net.Uri
import com.peterish8.luvlyrics.taste.TasteStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.security.GeneralSecurityException
import java.security.SecureRandom
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * The sealed form of a backup: AES-256-GCM under a key made from the listener's own password. Nobody else has that password, so a
 * forgotten one cannot be recovered, and the file is useless to whoever finds it.
 */
object Seal {
    private val MAGIC = "LUVBACK1".toByteArray(); private const val ROUNDS = 210_000; private const val SALT = 16; private const val IV = 12
    class Wrong(message: String) : IOException(message)

    fun close(plain: ByteArray, password: CharArray, random: SecureRandom = SecureRandom()): ByteArray {
        val salt = ByteArray(SALT).also(random::nextBytes); val iv = ByteArray(IV).also(random::nextBytes); val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, key(password, salt), GCMParameterSpec(128, iv)); c.updateAAD(MAGIC)
        val small = ByteArrayOutputStream().also { o -> GZIPOutputStream(o).use { it.write(plain) } }.toByteArray(); return MAGIC + salt + iv + c.doFinal(small)
    }
    fun open(sealed: ByteArray, password: CharArray): ByteArray {
        val head = MAGIC.size + SALT + IV; if (sealed.size <= head + 16 || !sealed.copyOf(MAGIC.size).contentEquals(MAGIC)) throw Wrong("This isn’t a LuvLyrics backup")
        val c = Cipher.getInstance("AES/GCM/NoPadding"); c.init(Cipher.DECRYPT_MODE, key(password, sealed.copyOfRange(MAGIC.size, MAGIC.size + SALT)), GCMParameterSpec(128, sealed, MAGIC.size + SALT, IV)); c.updateAAD(MAGIC)
        val small = try { c.doFinal(sealed, head, sealed.size - head) } catch (_: GeneralSecurityException) { throw Wrong("That password doesn’t open this backup") }
        return GZIPInputStream(ByteArrayInputStream(small)).use { i -> val o = ByteArrayOutputStream(); val b = ByteArray(64 * 1024); while (true) { val n = i.read(b); if (n < 0) break; o.write(b, 0, n); if (o.size() > MOST) throw Wrong("This backup is too large") }; o.toByteArray() }
    }
    private fun key(password: CharArray, salt: ByteArray) = SecretKeySpec(SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(PBEKeySpec(password, salt, ROUNDS, 256)).encoded, "AES")
    private const val MOST = 64 shl 20; const val SEALED = 32 shl 20
}

/** Writes and reads the listener's whole library as one sealed file, in a place they choose. */
class Backup(private val context: Context, private val library: Library, private val settings: Settings, private val taste: TasteStore) {
    suspend fun save(to: Uri, password: String): Int {
        val crate = library.pack(); val o = JSONObject().put("v", 1).put("madeAt", System.currentTimeMillis()).put("library", crate.json()).put("settings", settings.json()).put("taste", taste.json())
        withContext(Dispatchers.IO) { val b = Seal.close(o.toString().toByteArray(), password.toCharArray()); (context.contentResolver.openOutputStream(to, "wt") ?: throw IOException("That place can’t be written to")).use { it.write(b) } }
        return crate.songs.size
    }
    /** Adds the backup to what is here. Nothing already on the phone is removed. */
    suspend fun load(from: Uri, password: String): Brought {
        val o = withContext(Dispatchers.IO) { val b = (context.contentResolver.openInputStream(from) ?: throw IOException("That file can’t be opened")).use { ImportFile.bytes(it, Seal.SEALED) }; val plain = String(Seal.open(b, password.toCharArray()))
            // Nested without end, it would run the reader out of room, and that is no ordinary error.
            try { JSONObject(plain) } catch (_: StackOverflowError) { throw Seal.Wrong("This backup is damaged") } }
        if (o.optInt("v") > 1) throw Seal.Wrong("This backup is from a newer LuvLyrics. Update the app first.")
        val n = library.bring(Crate.of(o.optJSONObject("library") ?: throw Seal.Wrong("This backup is empty"))); o.optJSONObject("settings")?.let(settings::restore); o.optJSONObject("taste")?.let(taste::restore); return n
    }
}
