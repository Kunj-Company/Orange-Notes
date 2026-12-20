package company.kunj.orangenotes.features.security

import androidx.biometric.BiometricManager.Authenticators
import androidx.test.core.app.ApplicationProvider
import company.kunj.orangenotes.core.AppGraph
import company.kunj.orangenotes.core.model.NoteDocument
import company.kunj.orangenotes.core.model.TextBlock
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class NoteLockTest {
    @Before fun setUp() = runBlocking {
        AppGraph.init(ApplicationProvider.getApplicationContext(), inMemory = true)
        AppGraph.repo.ensureSeeded()
        NoteLock.install()
    }

    @Test fun installPutsRealEncryptionIntoTheRepository() = runBlocking {
        val r = AppGraph.repo
        assertTrue(r.crypto is AesGcmNoteCrypto)
        val n = r.createNote()
        r.saveDocument(n.id, NoteDocument(listOf(TextBlock(text = "Diary"), TextBlock(text = "nobody may read this"))))
        r.setLocked(n.id, true)

        val stored = r.getNote(n.id)!!
        assertTrue(stored.locked)
        assertTrue("content must be ciphertext, was: ${stored.contentJson.take(40)}", AesGcmNoteCrypto.isEncrypted(stored.contentJson))
        assertFalse(stored.contentJson.contains("nobody may read this"))
        assertEquals("", stored.plainText); assertEquals("", stored.snippet)
        assertEquals("Diary", stored.title)
        // Through the repository the document still opens, and edits re-encrypt.
        assertEquals("nobody may read this", (r.getDocument(n.id).blocks[1] as TextBlock).text)
        r.saveDocument(n.id, NoteDocument(listOf(TextBlock(text = "Diary"), TextBlock(text = "edited"))))
        assertTrue(AesGcmNoteCrypto.isEncrypted(r.getNote(n.id)!!.contentJson))
        assertEquals("edited", (r.getDocument(n.id).blocks[1] as TextBlock).text)
        // Removing the lock stores plain JSON again.
        r.setLocked(n.id, false)
        assertFalse(AesGcmNoteCrypto.isEncrypted(r.getNote(n.id)!!.contentJson))
        assertEquals("edited", (r.getDocument(n.id).blocks[1] as TextBlock).text)
    }

    @Test fun sessionLockState() {
        NoteLock.lockNow()
        assertFalse(NoteLock.sessionUnlocked.value)
        NoteLock.markUnlocked()
        assertTrue(NoteLock.sessionUnlocked.value)
        NoteLock.lockNow()
        assertFalse(NoteLock.sessionUnlocked.value)
    }

    @Test fun methodSelection() {
        fun m(pw: Boolean, bio: Boolean, bioAvail: Boolean, dev: Boolean) = NoteLock.chooseMethod(pw, bio, bioAvail, dev)
        assertEquals(NoteLock.Method.DEVICE, m(false, true, true, true))
        assertEquals(NoteLock.Method.DEVICE, m(false, false, false, true))
        assertEquals(NoteLock.Method.SETUP_PASSWORD, m(false, true, false, false))
        assertEquals(NoteLock.Method.BIOMETRIC_THEN_PASSWORD, m(true, true, true, true))
        // Custom password set but biometrics switched off or missing: straight to the password.
        assertEquals(NoteLock.Method.CUSTOM_PASSWORD, m(true, false, true, true))
        assertEquals(NoteLock.Method.CUSTOM_PASSWORD, m(true, true, false, true))
        assertEquals(NoteLock.Method.CUSTOM_PASSWORD, m(true, true, false, false))
    }

    @Test fun deviceAuthenticatorsHonourTheBiometricsSetting() {
        val both = Authenticators.BIOMETRIC_WEAK or Authenticators.DEVICE_CREDENTIAL
        assertEquals(both, NoteLock.deviceAuthenticators(useBiometrics = true, sdk = 35))
        assertEquals(Authenticators.DEVICE_CREDENTIAL, NoteLock.deviceAuthenticators(useBiometrics = false, sdk = 35))
        // Credential-only prompts do not exist before Android 11.
        assertEquals(both, NoteLock.deviceAuthenticators(useBiometrics = false, sdk = 29))
    }
}
