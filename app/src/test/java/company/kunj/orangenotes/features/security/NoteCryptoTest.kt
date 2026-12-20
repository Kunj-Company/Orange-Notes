package company.kunj.orangenotes.features.security

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class NoteCryptoTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun key(seed: Int) = ByteArray(32) { (it * 7 + seed).toByte() }
    private val crypto = AesGcmNoteCrypto(StaticKeyProvider(key(1)))

    @Test fun roundTripsUnicodeAndEmpty() {
        for (plain in listOf("", "hello", """{"blocks":[{"t":"p","text":"Sécret ✓ 日本語 🍊"}]}""", "x".repeat(50_000))) {
            val cipher = crypto.encrypt(plain)
            assertTrue(cipher.startsWith("ON1T:"))
            assertTrue(AesGcmNoteCrypto.isEncrypted(cipher))
            if (plain.isNotEmpty()) assertFalse(cipher.contains(plain.take(20)))
            assertEquals(plain, crypto.decrypt(cipher))
        }
    }

    @Test fun everyMessageGetsAFreshIv() {
        val a = crypto.encrypt("same text"); val b = crypto.encrypt("same text")
        assertNotEquals(a, b)
        assertEquals("same text", crypto.decrypt(a)); assertEquals("same text", crypto.decrypt(b))
    }

    @Test fun outputIsPlainBase64Text() {
        val body = crypto.encrypt("abc").removePrefix("ON1T:")
        assertTrue(body.matches(Regex("[A-Za-z0-9+/]+")))
        // 1 length byte + 12 byte IV + 3 bytes + 16 byte tag
        assertEquals(32, java.util.Base64.getDecoder().decode(body).size)
    }

    @Test fun tamperingIsDetected() {
        val cipher = crypto.encrypt("do not touch")
        val i = cipher.length - 5
        val flipped = cipher.substring(0, i) + (if (cipher[i] == 'A') 'B' else 'A') + cipher.substring(i + 1)
        try { crypto.decrypt(flipped); fail("tampered ciphertext must not decrypt") } catch (e: Exception) { /* expected */ }
        try { crypto.decrypt("ON1T:"); fail("empty ciphertext must not decrypt") } catch (e: Exception) { /* expected */ }
    }

    @Test fun wrongKeyFails() {
        val other = AesGcmNoteCrypto(StaticKeyProvider(key(2)))
        try { other.decrypt(crypto.encrypt("secret")); fail("wrong key must not decrypt") } catch (e: Exception) { /* expected */ }
    }

    @Test fun textWithoutPrefixIsLegacyPlaintext() {
        val json = """{"blocks":[]}"""
        assertFalse(AesGcmNoteCrypto.isEncrypted(json))
        assertEquals(json, crypto.decrypt(json))
        assertFalse(AesGcmNoteCrypto.isEncrypted("ON1"))
        assertFalse(AesGcmNoteCrypto.isEncrypted("ON1x:abc"))
    }

    @Test fun decryptPicksTheKeyNamedInThePrefix() {
        val old = StaticKeyProvider(key(3), id = 'S')
        val written = AesGcmNoteCrypto(old).encrypt("written with the fallback key")
        val current = AesGcmNoteCrypto(StaticKeyProvider(key(4), id = 'K'), others = listOf(old))
        assertTrue(written.startsWith("ON1S:"))
        assertEquals("written with the fallback key", current.decrypt(written))
        assertTrue(current.encrypt("new").startsWith("ON1K:"))
        try { AesGcmNoteCrypto(StaticKeyProvider(key(4), id = 'K')).decrypt(written); fail("no provider for key S") } catch (e: IllegalArgumentException) { /* expected */ }
    }

    @Test fun fileKeyProviderPersistsItsKey() {
        val file = File(tmp.root, "keys/notes_lock.key")
        val cipher = AesGcmNoteCrypto(FileKeyProvider(file)).encrypt("persisted")
        assertEquals(32L, file.length())
        // A new provider instance (new process) reads the same key back.
        assertEquals("persisted", AesGcmNoteCrypto(FileKeyProvider(file)).decrypt(cipher))
    }
}
