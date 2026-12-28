package dev.wystore.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GitHubTokenStoreTest {

    private class InMemoryStorage(var raw: String? = null) : GitHubTokenStore.Storage {
        override fun readToken(): String? = raw
        override fun writeToken(token: String?) {
            raw = token
        }
    }

    @Test
    fun normalizeTrimsWhitespaceAndTreatsBlankAsNull() {
        assertNull(GitHubTokenStore.normalize(null))
        assertNull(GitHubTokenStore.normalize(""))
        assertNull(GitHubTokenStore.normalize("   \t\n  "))
        assertEquals("ghp_abc123", GitHubTokenStore.normalize("  ghp_abc123 \n"))
    }

    @Test
    fun isValidAcceptsStandardTokensAndRejectsUnsafeHeaderCharacters() {
        assertTrue(GitHubTokenStore.isValid("ghp_1234567890abcdef"))
        assertTrue(GitHubTokenStore.isValid("  github_pat_11AABB_xyz-987  "))
        assertFalse(GitHubTokenStore.isValid(null))
        assertFalse(GitHubTokenStore.isValid("   "))
        assertFalse(GitHubTokenStore.isValid("ghp_with space"))
        assertFalse(GitHubTokenStore.isValid("ghp_with\nnewline"))
        assertFalse(GitHubTokenStore.isValid("ghp_with\rcarriage"))
        assertFalse(GitHubTokenStore.isValid("ghp_non_ascii_токен"))
        assertFalse(GitHubTokenStore.isValid("a".repeat(GitHubTokenStore.MAX_TOKEN_LENGTH + 1)))
    }

    @Test
    fun saveTrimsTokenAndClearRemovesIt() {
        val storage = InMemoryStorage()
        val store = GitHubTokenStore(storage)

        assertFalse(store.hasToken())
        assertNull(store.token())

        store.save("  ghp_validToken999  ")
        assertTrue(store.hasToken())
        assertEquals("ghp_validToken999", store.token())
        assertEquals("ghp_validToken999", storage.raw)

        store.clear()
        assertFalse(store.hasToken())
        assertNull(store.token())
        assertNull(storage.raw)
    }

    @Test
    fun saveBlankOrNullClearsExistingToken() {
        val storage = InMemoryStorage("ghp_existing")
        val store = GitHubTokenStore(storage)

        assertTrue(store.hasToken())
        store.save("   ")
        assertFalse(store.hasToken())
        assertNull(storage.raw)

        store.save("ghp_second")
        assertTrue(store.hasToken())
        store.save(null)
        assertFalse(store.hasToken())
        assertNull(storage.raw)
    }

    @Test
    fun saveRejectsInvalidCharactersWithoutLeakingSecretInMessage() {
        val store = GitHubTokenStore(InMemoryStorage())
        val secretWithSpace = "ghp_superSecret value"
        val error = runCatching { store.save(secretWithSpace) }.exceptionOrNull()

        assertTrue(error is IllegalArgumentException)
        assertFalse(error?.message.orEmpty().contains("ghp_superSecret"))
        assertFalse(store.hasToken())
    }

    @Test
    fun tokenReturnsNullWhenStorageContainsInvalidHeaderChars() {
        val store = GitHubTokenStore(InMemoryStorage("ghp_corrupt\r\nInjected: yes"))
        assertNull(store.token())
        assertFalse(store.hasToken())
    }

    @Test
    fun toStringNeverLeaksStoredToken() {
        val store = GitHubTokenStore(InMemoryStorage("ghp_doNotLeakMe"))
        val rendered = store.toString()
        assertFalse(rendered.contains("ghp_doNotLeakMe"))
        assertTrue(rendered.contains("hasToken=true"))
    }
}
