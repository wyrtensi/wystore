package dev.wystore.data

import android.content.Context

/**
 * Local-only storage for an optional GitHub Personal Access Token (PAT).
 *
 * Deliberately stored in its own private SharedPreferences file ([PREFS_NAME], [Context.MODE_PRIVATE]),
 * completely separate from AppSettings/StoreSettings, JSON backups, and diagnostics reports so the
 * token never leaks into exports, logs, or bug reports.
 */
class GitHubTokenStore internal constructor(
    private val storage: Storage
) {
    constructor(context: Context) : this(SharedPrefsStorage(context))

    internal interface Storage {
        fun readToken(): String?
        fun writeToken(token: String?)
    }

    fun token(): String? =
        storage.readToken()?.let(::normalize)?.takeIf(::isValid)

    fun hasToken(): Boolean = token() != null

    /**
     * Trims whitespace and stores the token. Blank or null input clears any stored token.
     * Rejects values containing whitespace or non-ASCII/control characters so the token is
     * always safe to send in an HTTP Authorization header.
     */
    fun save(token: String?) {
        val normalized = normalize(token)
        if (normalized == null) {
            clear()
            return
        }
        require(isValid(normalized)) { "GitHub token contains invalid characters" }
        storage.writeToken(normalized)
    }

    fun clear() {
        storage.writeToken(null)
    }

    override fun toString(): String = "GitHubTokenStore(hasToken=${hasToken()})"

    private class SharedPrefsStorage(context: Context) : Storage {
        private val preferences = (context.applicationContext ?: context)
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

        override fun readToken(): String? = preferences.getString(KEY_TOKEN, null)

        override fun writeToken(token: String?) {
            val editor = preferences.edit()
            if (token == null) {
                editor.remove(KEY_TOKEN)
            } else {
                editor.putString(KEY_TOKEN, token)
            }
            // commit() rather than apply() so background workers and immediate API calls see the change.
            editor.commit()
        }
    }

    companion object {
        const val PREFS_NAME = "github_auth_prefs"
        private const val KEY_TOKEN = "personal_access_token"
        const val MAX_TOKEN_LENGTH = 512

        /** Trims surrounding whitespace; returns null for null or blank inputs. */
        fun normalize(raw: String?): String? = raw?.trim()?.takeIf { it.isNotEmpty() }

        /**
         * Validates that [raw] trims to a non-empty token composed strictly of printable
         * non-whitespace ASCII characters (`0x21..0x7E`), preventing invalid HTTP header values.
         */
        fun isValid(raw: String?): Boolean {
            val normalized = normalize(raw) ?: return false
            return normalized.length <= MAX_TOKEN_LENGTH &&
                normalized.all { it in '\u0021'..'\u007E' }
        }
    }
}
