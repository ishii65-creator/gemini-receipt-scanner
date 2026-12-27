package com.ishii.geminireceiptscanner.data

import android.content.Context
import android.util.Log
import com.ishii.geminireceiptscanner.model.LedgerCachePayload
import com.ishii.geminireceiptscanner.model.LedgerEntry
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Local SharedPreferences cache for Google Sheets "家計簿データ" entries and last sync timestamp.
 */
class LedgerStore(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val lock = Any()

    private var payload: LedgerCachePayload = loadPayload()

    private val _entries = MutableStateFlow(payload.entries)
    val entries: StateFlow<List<LedgerEntry>> = _entries.asStateFlow()

    private val _lastSyncedAtMillis = MutableStateFlow(payload.lastSyncedAtMillis)
    val lastSyncedAtMillis: StateFlow<Long?> = _lastSyncedAtMillis.asStateFlow()

    fun replaceAll(entries: List<LedgerEntry>, syncedAtMillis: Long = System.currentTimeMillis()) {
        synchronized(lock) {
            payload = LedgerCachePayload(
                lastSyncedAtMillis = syncedAtMillis,
                entries = entries
            )
            persist(payload)
            publish()
        }
    }

    fun upsertEntry(entry: LedgerEntry, syncedAtMillis: Long = System.currentTimeMillis()) {
        synchronized(lock) {
            val mutable = payload.entries.toMutableList()
            val idx = mutable.indexOfFirst { it.entryId == entry.entryId }
            if (idx >= 0) {
                mutable[idx] = entry
            } else {
                mutable.add(0, entry)
            }
            payload = LedgerCachePayload(
                lastSyncedAtMillis = syncedAtMillis,
                entries = mutable
            )
            persist(payload)
            publish()
        }
    }

    fun removeEntry(entryId: String, syncedAtMillis: Long = System.currentTimeMillis()) {
        synchronized(lock) {
            val filtered = payload.entries.filterNot { it.entryId == entryId }
            payload = LedgerCachePayload(
                lastSyncedAtMillis = syncedAtMillis,
                entries = filtered
            )
            persist(payload)
            publish()
        }
    }

    private fun publish() {
        _entries.value = payload.entries
        _lastSyncedAtMillis.value = payload.lastSyncedAtMillis
    }

    private fun loadPayload(): LedgerCachePayload {
        val raw = prefs.getString(KEY_LEDGER_JSON, null) ?: return LedgerCachePayload()
        return runCatching {
            json.decodeFromString<LedgerCachePayload>(raw)
        }.getOrElse {
            Log.w(TAG, "Failed to decode ledger cache", it)
            LedgerCachePayload()
        }
    }

    private fun persist(data: LedgerCachePayload) {
        runCatching {
            prefs.edit().putString(KEY_LEDGER_JSON, json.encodeToString(data)).apply()
        }.onFailure {
            Log.e(TAG, "Failed to persist ledger cache", it)
        }
    }

    companion object {
        private const val TAG = "LedgerStore"
        private const val PREFS_NAME = "gemini_receipt_scanner_ledger_cache"
        private const val KEY_LEDGER_JSON = "ledger_payload_v1"
    }
}
