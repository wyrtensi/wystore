package dev.wystore.data

import android.content.Context
import androidx.core.content.edit
import org.json.JSONArray
import org.json.JSONObject

/**
 * The last few things that went wrong, kept so a bug report can say what happened.
 *
 * Until now a failure went to Logcat, which nobody reporting a problem can reach, and to the queue
 * row, which disappears the moment the item is retried or cleared. A short list on disk survives
 * both, and a restart.
 *
 * Deliberately small and deliberately not a full log: it holds what the app already decided was a
 * failure, with no file paths, no URLs and no identifiers of the person - the same things the
 * report it feeds is careful not to carry.
 */
class EventLog(context: Context) {

    private val preferences =
        context.applicationContext.getSharedPreferences("wy_store_events", Context.MODE_PRIVATE)

    fun record(packageName: String, code: String, detail: String?) {
        if (DiagnosticsReport.isDeltaTelemetry(code)) {
            recordTelemetry(packageName, code, detail)
            return
        }
        appendToKey(KEY_EVENTS, MAX_EVENTS, packageName, code, detail)
    }

    /**
     * Records non-error informational telemetry (such as successful delta patch summaries) in its
     * own ring buffer so it never evicts failure diagnostics from [read].
     */
    fun recordTelemetry(packageName: String, code: String, detail: String?) {
        appendToKey(KEY_TELEMETRY_EVENTS, MAX_TELEMETRY_EVENTS, packageName, code, detail)
    }

    fun read(): List<DiagnosticsEvent> = synchronized(LOCK) { readFromKey(KEY_EVENTS) }

    fun readTelemetry(): List<DiagnosticsEvent> = synchronized(LOCK) { readFromKey(KEY_TELEMETRY_EVENTS) }

    fun clear() {
        synchronized(LOCK) {
            preferences.edit {
                remove(KEY_EVENTS)
                remove(KEY_TELEMETRY_EVENTS)
            }
        }
    }

    private fun appendToKey(
        key: String,
        maxEvents: Int,
        packageName: String,
        code: String,
        detail: String?
    ) = synchronized(LOCK) {
        val next = appendCapped(
            existing = readFromKey(key),
            entry = DiagnosticsEvent(
                at = System.currentTimeMillis(),
                packageName = packageName,
                code = code,
                detail = detail?.take(MAX_DETAIL)
            ),
            maxEntries = maxEvents
        )
        val kept = JSONArray()
        next.forEach { event ->
            kept.put(
                JSONObject()
                    .put(KEY_AT, event.at)
                    .put(KEY_PACKAGE, event.packageName)
                    .put(KEY_CODE, event.code)
                    .put(KEY_DETAIL, event.detail ?: JSONObject.NULL)
            )
        }
        preferences.edit { putString(key, kept.toString()) }
    }

    private fun readFromKey(key: String): List<DiagnosticsEvent> {
        val raw = preferences.getString(key, null) ?: return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            (0 until array.length()).map { index ->
                val item = array.getJSONObject(index)
                DiagnosticsEvent(
                    at = item.optLong(KEY_AT),
                    packageName = item.optString(KEY_PACKAGE),
                    code = item.optString(KEY_CODE),
                    detail = item.optString(KEY_DETAIL).takeIf { it.isNotBlank() && it != "null" }
                )
            }
        }.getOrDefault(emptyList())
    }

    internal companion object {
        private val LOCK = Any()
        const val MAX_EVENTS = 50
        const val MAX_TELEMETRY_EVENTS = 50
        const val MAX_DETAIL = 400
        const val KEY_EVENTS = "events"
        const val KEY_TELEMETRY_EVENTS = "telemetry_events"
        const val KEY_AT = "at"
        const val KEY_PACKAGE = "package"
        const val KEY_CODE = "code"
        const val KEY_DETAIL = "detail"

        /** Pure ring-buffer append keeping the newest [maxEntries] entries in chronological order. */
        fun appendCapped(
            existing: List<DiagnosticsEvent>,
            entry: DiagnosticsEvent,
            maxEntries: Int = MAX_EVENTS
        ): List<DiagnosticsEvent> = existing.takeLast((maxEntries - 1).coerceAtLeast(0)) + entry

        /** Routes a recorded event into separate failure and telemetry buffers without cross-eviction. */
        fun routeEvent(
            failures: List<DiagnosticsEvent>,
            telemetry: List<DiagnosticsEvent>,
            entry: DiagnosticsEvent,
            maxFailures: Int = MAX_EVENTS,
            maxTelemetry: Int = MAX_TELEMETRY_EVENTS
        ): Pair<List<DiagnosticsEvent>, List<DiagnosticsEvent>> =
            if (DiagnosticsReport.isDeltaTelemetry(entry)) {
                failures to appendCapped(telemetry, entry, maxTelemetry)
            } else {
                appendCapped(failures, entry, maxFailures) to telemetry
            }
    }
}
