package company.kunj.orangenotes.features.security

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NotesPasswordTest {
    private val fast = 1_000

    @Test fun hashVerifiesOnlyTheRightPassword() {
        val record = PasswordHasher.hash("correct horse", fast)
        assertTrue(PasswordHasher.verify("correct horse", record))
        assertFalse(PasswordHasher.verify("correct horsE", record))
        assertFalse(PasswordHasher.verify("", record))
        assertFalse(record.contains("correct horse"))
        assertTrue(record.startsWith("pbkdf2-sha256\$$fast\$"))
    }

    @Test fun saltMakesEveryRecordDifferent() {
        val a = PasswordHasher.hash("pw", fast); val b = PasswordHasher.hash("pw", fast)
        assertNotEquals(a, b)
        assertTrue(PasswordHasher.verify("pw", a)); assertTrue(PasswordHasher.verify("pw", b))
    }

    @Test fun knownVector() {
        // PBKDF2-HMAC-SHA256("password", "salt", 1 iteration, 32 bytes): the widely published test vector.
        val salt = "salt".toByteArray()
        val record = PasswordHasher.hash("password", 1, salt)
        val hash = java.util.Base64.getDecoder().decode(record.split('$')[3])
        assertEquals("120fb6cffcf8b32c43e7225256c4f837a86548c92ccc35480805987cb70be17b", hash.joinToString("") { "%02x".format(it) })
    }

    @Test fun malformedRecordsNeverVerify() {
        for (bad in listOf(null, "", "pw", "pbkdf2-sha256$0\$AAAA\$AAAA", "md5$1\$AAAA\$AAAA", "pbkdf2-sha256\$x\$AAAA\$AAAA", "pbkdf2-sha256$1$!!\$AAAA", "pbkdf2-sha256$1\$AAAA$")) {
            assertFalse("record: $bad", PasswordHasher.verify("pw", bad))
        }
    }

    @Test fun storeSetVerifyHintAndClear() {
        val backing = HashMap<String, String>()
        val store = NotesPasswordStore(MapKeyValueStore(backing), fast)
        assertFalse(store.isSet); assertFalse(store.verify("anything")); assertEquals("", store.hint)

        store.set("s3cret", "  my usual  ")
        assertTrue(store.isSet); assertTrue(store.isSetFlow.value)
        assertTrue(store.verify("s3cret")); assertFalse(store.verify("S3cret"))
        assertEquals("my usual", store.hint)
        // Only the salted hash is persisted, never the password.
        assertTrue(backing.values.none { it.contains("s3cret") })

        // A second store over the same data (app restart) sees the password.
        assertTrue(NotesPasswordStore(MapKeyValueStore(backing), fast).let { it.isSet && it.verify("s3cret") })

        store.clear()
        assertFalse(store.isSet); assertFalse(store.verify("s3cret")); assertEquals("", store.hint); assertTrue(backing.isEmpty())
    }

    @Test fun hintEqualToPasswordIsDropped() {
        val store = NotesPasswordStore(MapKeyValueStore(), fast)
        store.set("hunter2", "hunter2")
        assertEquals("", store.hint)
    }

    @Test fun validateAndChange() {
        val store = NotesPasswordStore(MapKeyValueStore(), fast)
        assertEquals(PasswordProblem.EMPTY, store.validate("", ""))
        assertEquals(PasswordProblem.MISMATCH, store.validate("a", "b"))
        assertNull(store.validate("a", "a"))

        store.set("old", "old hint")
        assertEquals(PasswordProblem.WRONG_CURRENT, store.change("nope", "new", "new"))
        assertEquals(PasswordProblem.MISMATCH, store.change("old", "new", "new2"))
        assertTrue(store.verify("old"))
        assertNull(store.change("old", "new", "new", "new hint"))
        assertTrue(store.verify("new")); assertFalse(store.verify("old")); assertEquals("new hint", store.hint)
    }
}
