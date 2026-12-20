package company.kunj.orangenotes.features.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import company.kunj.orangenotes.core.data.NoteCrypto
import java.io.File
import java.security.KeyStore
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/** Supplies the AES-256 key that protects locked notes. [id] is written into every ciphertext so the right key is found again. */
interface NoteKeyProvider {
    /** One character, [A-Z]. */
    val id: Char
    fun key(): SecretKey
}

/**
 * AES-256-GCM for locked-note content.
 *
 * Wire format (text, safe to keep in the notes table): `ON1<keyId>:` + Base64( ivLength(1 byte) | iv | ciphertext+tag ).
 * A fresh random IV is used for every message. Text without the `ON1` prefix is returned unchanged by [decrypt], so notes
 * locked before the cipher was installed (plain JSON) still open.
 *
 * [encryptWith] is the provider for new ciphertext; [others] are only consulted for decrypting older ciphertext.
 */
class AesGcmNoteCrypto(private val encryptWith: NoteKeyProvider, private val others: List<NoteKeyProvider> = emptyList()) : NoteCrypto {

    override fun encrypt(plain: String): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        // No IV supplied: the provider generates a random 96-bit one (AndroidKeyStore insists on this).
        cipher.init(Cipher.ENCRYPT_MODE, encryptWith.key())
        val body = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
        val iv = cipher.iv
        val blob = ByteArray(1 + iv.size + body.size)
        blob[0] = iv.size.toByte()
        System.arraycopy(iv, 0, blob, 1, iv.size)
        System.arraycopy(body, 0, blob, 1 + iv.size, body.size)
        return PREFIX + encryptWith.id + ":" + Base64.getEncoder().withoutPadding().encodeToString(blob)
    }

    /** @throws java.security.GeneralSecurityException / IllegalArgumentException when the text is corrupt or the key is gone. */
    override fun decrypt(cipher: String): String {
        if (!isEncrypted(cipher)) return cipher
        val keyId = cipher[PREFIX.length]
        val provider = (listOf(encryptWith) + others).firstOrNull { it.id == keyId }
            ?: throw IllegalArgumentException("No key '$keyId' for this locked note")
        val blob = Base64.getDecoder().decode(cipher.substring(PREFIX.length + 2))
        require(blob.isNotEmpty()) { "Empty ciphertext" }
        val ivLen = blob[0].toInt()
        require(ivLen in 12..16 && blob.size > 1 + ivLen) { "Malformed ciphertext" }
        val c = Cipher.getInstance(TRANSFORMATION)
        c.init(Cipher.DECRYPT_MODE, provider.key(), GCMParameterSpec(TAG_BITS, blob, 1, ivLen))
        return String(c.doFinal(blob, 1 + ivLen, blob.size - 1 - ivLen), Charsets.UTF_8)
    }

    companion object {
        const val PREFIX = "ON1"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val TAG_BITS = 128

        fun isEncrypted(text: String): Boolean =
            text.length > PREFIX.length + 1 && text.startsWith(PREFIX) && text[PREFIX.length] in 'A'..'Z' && text[PREFIX.length + 1] == ':'
    }
}

/** Hardware-backed key in the AndroidKeyStore; the key material never leaves the device (or the secure element). */
class AndroidKeystoreKeyProvider(private val alias: String = "orange_notes_lock_v1") : NoteKeyProvider {
    override val id = 'K'

    @Volatile private var cached: SecretKey? = null

    @Synchronized
    override fun key(): SecretKey {
        cached?.let { return it }
        val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val key = (ks.getKey(alias, null) as? SecretKey) ?: KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE).run {
            init(
                KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .build()
            )
            generateKey()
        }
        cached = key
        return key
    }

    /** False where there is no AndroidKeyStore (Robolectric / plain JVM) or it is broken. */
    fun isAvailable(): Boolean = runCatching { key() }.isSuccess

    private companion object { const val ANDROID_KEYSTORE = "AndroidKeyStore" }
}

/**
 * Fallback for environments without an AndroidKeyStore (unit tests, broken keystores): a random 256-bit key kept in
 * [keyFile] inside app-private, no-backup storage. Weaker than the keystore (protected only by the app sandbox).
 */
class FileKeyProvider(private val keyFile: File) : NoteKeyProvider {
    constructor(context: Context) : this(File(context.noBackupFilesDir, "notes_lock.key"))

    override val id = 'S'

    @Volatile private var cached: SecretKey? = null

    @Synchronized
    override fun key(): SecretKey {
        cached?.let { return it }
        val bytes = if (keyFile.exists() && keyFile.length() == 32L) keyFile.readBytes() else ByteArray(32).also {
            SecureRandom().nextBytes(it)
            keyFile.parentFile?.mkdirs()
            keyFile.writeBytes(it)
        }
        return SecretKeySpec(bytes, "AES").also { cached = it }
    }
}

/** In-memory key (tests). */
class StaticKeyProvider(bytes: ByteArray, override val id: Char = 'T') : NoteKeyProvider {
    private val key = SecretKeySpec(bytes.copyOf(), "AES")
    override fun key(): SecretKey = key
}
