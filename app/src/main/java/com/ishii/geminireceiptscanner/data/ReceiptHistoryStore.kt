package com.ishii.geminireceiptscanner.data

import android.content.Context
import android.util.Log
import com.ishii.geminireceiptscanner.model.ParsedReceiptInfo
import com.ishii.geminireceiptscanner.model.ReceiptRecord
import com.ishii.geminireceiptscanner.model.ReceiptStats
import com.ishii.geminireceiptscanner.model.ReceiptStorePayload
import com.ishii.geminireceiptscanner.model.UploadStatus
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

/**
 * Persists successful upload timestamps (for Today / This Month / Last Month / Total stats)
 * and recent upload history / pending retry queue in local SharedPreferences.
 */
class ReceiptHistoryStore(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val lock = Any()

    private val _records = MutableStateFlow<List<ReceiptRecord>>(emptyList())
    val records: StateFlow<List<ReceiptRecord>> = _records.asStateFlow()

    private val _stats = MutableStateFlow(ReceiptStats())
    val stats: StateFlow<ReceiptStats> = _stats.asStateFlow()

    private var payload: ReceiptStorePayload = loadPayload()

    init {
        // Recover any interrupted QUEUED/UPLOADING entries into PENDING_RETRY if their cache file still exists
        val recovered = payload.records.mapNotNull { rec ->
            if (rec.status == UploadStatus.UPLOADING || rec.status == UploadStatus.QUEUED) {
                val exists = rec.cachedFilePath?.let { File(it).exists() } == true
                if (exists) {
                    rec.copy(status = UploadStatus.PENDING_RETRY, errorMessage = "前回送信が中断されました")
                } else {
                    null
                }
            } else {
                rec
            }
        }
        if (recovered != payload.records) {
            payload = payload.copy(records = recovered)
            persist(payload)
        }
        publishState()
    }

    fun upsertRecord(record: ReceiptRecord) {
        synchronized(lock) {
            val mutable = payload.records.toMutableList()
            val idx = mutable.indexOfFirst { it.id == record.id }
            if (idx >= 0) {
                mutable[idx] = record
            } else {
                mutable.add(0, record)
            }
            payload = payload.copy(records = pruneRecords(mutable))
            persist(payload)
            publishState()
        }
    }

    fun markSuccess(
        recordId: String,
        parsed: ParsedReceiptInfo? = null,
        uploadedAtMillis: Long = System.currentTimeMillis()
    ) {
        synchronized(lock) {
            val updatedRecords = payload.records.map { rec ->
                if (rec.id == recordId) {
                    rec.copy(
                        status = UploadStatus.SUCCESS,
                        uploadedAtMillis = uploadedAtMillis,
                        cachedFilePath = null,
                        errorMessage = null,
                        parsed = parsed ?: rec.parsed
                    )
                } else {
                    rec
                }
            }
            val updatedTimestamps = payload.successTimestamps + uploadedAtMillis
            payload = ReceiptStorePayload(
                successTimestamps = updatedTimestamps,
                records = pruneRecords(updatedRecords)
            )
            persist(payload)
            publishState()
        }
    }

    fun markPendingRetry(recordId: String, errorMessage: String) {
        synchronized(lock) {
            val updatedRecords = payload.records.map { rec ->
                if (rec.id == recordId) {
                    rec.copy(
                        status = UploadStatus.PENDING_RETRY,
                        errorMessage = errorMessage
                    )
                } else {
                    rec
                }
            }
            payload = payload.copy(records = pruneRecords(updatedRecords))
            persist(payload)
            publishState()
        }
    }

    fun removeRecord(recordId: String): ReceiptRecord? {
        synchronized(lock) {
            val target = payload.records.firstOrNull { it.id == recordId }
            val filtered = payload.records.filterNot { it.id == recordId }
            payload = payload.copy(records = filtered)
            persist(payload)
            publishState()
            return target
        }
    }

    fun findRecord(recordId: String): ReceiptRecord? =
        synchronized(lock) { payload.records.firstOrNull { it.id == recordId } }

    fun getPendingRecords(): List<ReceiptRecord> =
        synchronized(lock) { payload.records.filter { it.status == UploadStatus.PENDING_RETRY } }

    fun refreshDateRolloverStats() {
        synchronized(lock) { publishState() }
    }

    fun exportPayload(): ReceiptStorePayload = synchronized(lock) {
        payload.copy(
            successTimestamps = payload.successTimestamps.toList(),
            records = payload.records.toList()
        )
    }

    fun importPayload(imported: ReceiptStorePayload) {
        synchronized(lock) {
            payload = ReceiptStorePayload(
                successTimestamps = imported.successTimestamps.filter { it > 0L }.sorted(),
                records = pruneRecords(imported.records)
            )
            persist(payload)
            publishState()
        }
    }

    private fun pruneRecords(all: List<ReceiptRecord>): List<ReceiptRecord> {
        val pending = all.filter { it.status != UploadStatus.SUCCESS }
        val completed = all.filter { it.status == UploadStatus.SUCCESS }.take(MAX_COMPLETED_HISTORY)
        return (pending + completed).sortedByDescending { it.createdAtMillis }
    }

    private fun publishState() {
        _records.value = payload.records
        _stats.value = computeStats(payload)
    }

    private fun computeStats(data: ReceiptStorePayload): ReceiptStats {
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now(zone)
        val thisMonth = YearMonth.from(today)
        val lastMonth = thisMonth.minusMonths(1)

        var todayCount = 0
        var thisMonthCount = 0
        var lastMonthCount = 0

        for (ts in data.successTimestamps) {
            val date = Instant.ofEpochMilli(ts).atZone(zone).toLocalDate()
            if (date == today) todayCount++
            val ym = YearMonth.from(date)
            if (ym == thisMonth) thisMonthCount++
            else if (ym == lastMonth) lastMonthCount++
        }

        val pendingCount = data.records.count { it.status == UploadStatus.PENDING_RETRY }

        return ReceiptStats(
            todayCount = todayCount,
            thisMonthCount = thisMonthCount,
            lastMonthCount = lastMonthCount,
            totalCount = data.successTimestamps.size,
            pendingCount = pendingCount
        )
    }

    private fun loadPayload(): ReceiptStorePayload {
        val raw = prefs.getString(KEY_PAYLOAD_JSON, null) ?: return ReceiptStorePayload()
        return runCatching {
            json.decodeFromString<ReceiptStorePayload>(raw)
        }.getOrElse {
            Log.w(TAG, "Failed to decode receipt store payload", it)
            ReceiptStorePayload()
        }
    }

    private fun persist(data: ReceiptStorePayload) {
        runCatching {
            prefs.edit().putString(KEY_PAYLOAD_JSON, json.encodeToString(data)).apply()
        }.onFailure {
            Log.e(TAG, "Failed to save receipt history", it)
        }
    }

    companion object {
        private const val TAG = "ReceiptHistoryStore"
        private const val PREFS_NAME = "gemini_receipt_scanner_history"
        private const val KEY_PAYLOAD_JSON = "receipt_store_payload_v1"
        private const val MAX_COMPLETED_HISTORY = 60

        private val readerJson = Json {
            ignoreUnknownKeys = true
        }

        /**
         * Reads today's completed receipt count directly from SharedPreferences.
         * Safe to call from Jetpack Glance widgets even during cold start.
         */
        fun readTodayCount(context: Context): Int {
            val prefs = context.applicationContext
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val raw = prefs.getString(KEY_PAYLOAD_JSON, null) ?: return 0
            val payload = runCatching {
                readerJson.decodeFromString<ReceiptStorePayload>(raw)
            }.getOrNull() ?: return 0
            val zone = ZoneId.systemDefault()
            val today = LocalDate.now(zone)
            return payload.successTimestamps.count { ts ->
                Instant.ofEpochMilli(ts).atZone(zone).toLocalDate() == today
            }
        }
    }
}
