package com.ishii.geminireceiptscanner.data

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import com.ishii.geminireceiptscanner.model.BatchPhase
import com.ishii.geminireceiptscanner.model.LedgerEntry
import com.ishii.geminireceiptscanner.model.LedgerEntryDraft
import com.ishii.geminireceiptscanner.model.ParsedReceiptInfo
import com.ishii.geminireceiptscanner.model.ReceiptRecord
import com.ishii.geminireceiptscanner.model.ReceiptStats
import com.ishii.geminireceiptscanner.model.ScannerSettings
import com.ishii.geminireceiptscanner.model.UploadProgressState
import com.ishii.geminireceiptscanner.model.UploadStatus
import com.ishii.geminireceiptscanner.network.GasLedgerClient
import com.ishii.geminireceiptscanner.network.GasLedgerListResult
import com.ishii.geminireceiptscanner.network.GasLedgerMutationResult
import com.ishii.geminireceiptscanner.network.GasReceiptUploader
import com.ishii.geminireceiptscanner.network.GasUploadResult
import com.ishii.geminireceiptscanner.widget.ReceiptScannerWidget
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.charset.StandardCharsets
import java.util.UUID

sealed class ProcessAndUploadOutcome {
    data class Uploaded(
        val fileName: String,
        val message: String,
        val parsed: ParsedReceiptInfo? = null
    ) : ProcessAndUploadOutcome()

    data class QueuedForRetry(val fileName: String, val reason: String) : ProcessAndUploadOutcome()
    data class FailedBeforeQueue(val reason: String) : ProcessAndUploadOutcome()
}

data class BatchUploadSummary(
    val totalRequested: Int,
    val stagedCount: Int,
    val succeededCount: Int,
    val failedCount: Int,
    val prepareFailedCount: Int
)

class ReceiptRepository(context: Context) {

    private val appContext = context.applicationContext

    val settingsStore = EncryptedSettingsStore(appContext)
    val historyStore = ReceiptHistoryStore(appContext)
    val ledgerStore = LedgerStore(appContext)
    val imageProcessor = ReceiptImageProcessor(appContext)
    private val uploader = GasReceiptUploader()
    private val ledgerClient = GasLedgerClient()

    val settings: StateFlow<ScannerSettings> = settingsStore.settings
    val records: StateFlow<List<ReceiptRecord>> = historyStore.records
    val stats: StateFlow<ReceiptStats> = historyStore.stats
    val ledgerEntries: StateFlow<List<LedgerEntry>> = ledgerStore.entries
    val ledgerLastSyncedAtMillis: StateFlow<Long?> = ledgerStore.lastSyncedAtMillis

    fun createTempCaptureFile(): File = imageProcessor.createTempCaptureFile()

    fun deleteTempFile(file: File?) = imageProcessor.deleteFileQuietly(file)

    suspend fun loadPreviewBitmap(file: File): Bitmap? = imageProcessor.decodePreviewBitmap(file)

    fun saveSettings(updated: ScannerSettings): ScannerSettings = settingsStore.save(updated)

    suspend fun syncLedgerEntries(): GasLedgerListResult {
        val url = settingsStore.current().ledgerGasWebAppUrl
        val result = ledgerClient.fetchEntries(url)
        if (result is GasLedgerListResult.Success) {
            ledgerStore.replaceAll(result.entries, System.currentTimeMillis())
        }
        return result
    }

    suspend fun addLedgerEntry(draft: LedgerEntryDraft): GasLedgerMutationResult {
        val url = settingsStore.current().ledgerGasWebAppUrl
        val result = ledgerClient.addEntry(url, draft)
        if (result is GasLedgerMutationResult.Success) {
            val returned = result.entry
            if (returned != null) {
                ledgerStore.upsertEntry(returned, System.currentTimeMillis())
            } else {
                syncLedgerEntries()
            }
        }
        return result
    }

    suspend fun updateLedgerEntry(draft: LedgerEntryDraft): GasLedgerMutationResult {
        val url = settingsStore.current().ledgerGasWebAppUrl
        val result = ledgerClient.updateEntry(url, draft)
        if (result is GasLedgerMutationResult.Success) {
            val returned = result.entry
            if (returned != null) {
                ledgerStore.upsertEntry(returned, System.currentTimeMillis())
            } else if (!draft.entryId.isNullOrBlank()) {
                ledgerStore.upsertEntry(
                    LedgerEntry(
                        entryId = draft.entryId,
                        receiptId = draft.receiptId,
                        purchaseDate = LedgerEntry.normalizeDateString(draft.purchaseDate),
                        storeName = draft.storeName.trim(),
                        itemName = draft.itemName.trim(),
                        amount = draft.amount,
                        tag = draft.tag.trim(),
                        mode = draft.mode.trim(),
                        memo = draft.memo.trim(),
                        registeredAt = draft.registeredAt
                    ),
                    System.currentTimeMillis()
                )
            } else {
                syncLedgerEntries()
            }
        }
        return result
    }

    suspend fun deleteLedgerEntry(entryId: String): GasLedgerMutationResult {
        val url = settingsStore.current().ledgerGasWebAppUrl
        val result = ledgerClient.deleteEntry(url, entryId)
        if (result is GasLedgerMutationResult.Success) {
            ledgerStore.removeEntry(result.deletedEntryId ?: entryId, System.currentTimeMillis())
        }
        return result
    }

    fun suggestBackupFileName(): String = ScannerBackupSerializer.suggestBackupFileName()

    suspend fun exportBackupToUri(uri: Uri): BackupExportResult = withContext(Dispatchers.IO) {
        try {
            val currentSettings = settingsStore.current()
            val payload = historyStore.exportPayload()
            val currentStats = historyStore.stats.value
            val jsonText = ScannerBackupSerializer.encode(
                settings = currentSettings,
                payload = payload,
                stats = currentStats
            )
            val bytes = jsonText.toByteArray(StandardCharsets.UTF_8)
            val outputStream = appContext.contentResolver.openOutputStream(uri, "wt")
                ?: appContext.contentResolver.openOutputStream(uri)
                ?: return@withContext BackupExportResult.Failure("保存先ファイルを開けませんでした")

            outputStream.use { out ->
                out.write(bytes)
                out.flush()
            }
            BackupExportResult.Success(
                recordCount = payload.records.size,
                totalCount = payload.successTimestamps.size,
                byteCount = bytes.size
            )
        } catch (e: Exception) {
            BackupExportResult.Failure("エクスポートに失敗しました: ${e.localizedMessage ?: "書き込みエラー"}")
        }
    }

    suspend fun importBackupFromUri(uri: Uri): BackupImportResult = withContext(Dispatchers.IO) {
        try {
            val rawText = appContext.contentResolver.openInputStream(uri)?.use { input ->
                val buffer = ByteArray(MAX_BACKUP_BYTES + 1)
                var totalRead = 0
                while (totalRead < buffer.size) {
                    val read = input.read(buffer, totalRead, buffer.size - totalRead)
                    if (read <= 0) break
                    totalRead += read
                }
                if (totalRead > MAX_BACKUP_BYTES) {
                    return@withContext BackupImportResult.Failure("ファイルサイズが大きすぎます（10MB以下のJSONファイルを選択してください）")
                }
                String(buffer, 0, totalRead, StandardCharsets.UTF_8)
            } ?: return@withContext BackupImportResult.Failure("選択したファイルを開けませんでした")

            val parsedDoc = ScannerBackupSerializer.decodeAndValidate(rawText).getOrElse { err ->
                return@withContext BackupImportResult.Failure(
                    err.message ?: "JSONファイルの読み込みに失敗しました"
                )
            }

            settingsStore.save(parsedDoc.settings)
            historyStore.importPayload(
                com.ishii.geminireceiptscanner.model.ReceiptStorePayload(
                    successTimestamps = parsedDoc.successTimestamps,
                    records = parsedDoc.records
                )
            )
            ReceiptScannerWidget.updateAllWidgets(appContext)

            BackupImportResult.Success(
                restoredRecordCount = parsedDoc.records.size,
                restoredTotalCount = parsedDoc.successTimestamps.size,
                hasGasUrl = parsedDoc.settings.gasWebAppUrl.isNotBlank()
            )
        } catch (e: Exception) {
            BackupImportResult.Failure("インポートに失敗しました: ${e.localizedMessage ?: "読み込みエラー"}")
        }
    }

    suspend fun refreshWidgets() {
        ReceiptScannerWidget.updateAllWidgets(appContext)
    }

    suspend fun uploadCapturedFile(rawCaptureFile: File): ProcessAndUploadOutcome {
        val currentSettings = settingsStore.current()
        val compressed = runCatching {
            imageProcessor.compressCapturedFile(rawCaptureFile, currentSettings.filePrefix)
        }.getOrElse { ex ->
            return ProcessAndUploadOutcome.FailedBeforeQueue(ex.localizedMessage ?: "画像の圧縮に失敗しました")
        }
        return enqueueAndUploadCompressed(compressed, currentSettings)
    }

    suspend fun uploadGalleryUri(uri: Uri): ProcessAndUploadOutcome {
        val currentSettings = settingsStore.current()
        val compressed = runCatching {
            imageProcessor.compressGalleryUri(uri, currentSettings.filePrefix)
        }.getOrElse { ex ->
            return ProcessAndUploadOutcome.FailedBeforeQueue(ex.localizedMessage ?: "画像の読み込みに失敗しました")
        }
        return enqueueAndUploadCompressed(compressed, currentSettings)
    }

    /**
     * Copies & compresses all selected gallery URIs into app-private cacheDir sequentially,
     * enqueues them in history, and then uploads them strictly one-by-one (serially) to GAS
     * to prevent GAS congestion / HTTP 503 errors.
     * - On status == "success", the cached file is immediately deleted and stats/history update.
     * - On failure (e.g. 503 / timeout), that item stays in cacheDir as PENDING_RETRY while
     *   remaining items continue uploading.
     */
    suspend fun uploadGalleryUris(
        uris: List<Uri>,
        onProgress: (UploadProgressState) -> Unit = {}
    ): BatchUploadSummary {
        if (uris.isEmpty()) {
            return BatchUploadSummary(0, 0, 0, 0, 0)
        }

        val currentSettings = settingsStore.current()
        val staged = mutableListOf<Pair<ReceiptRecord, File>>()
        var prepareFailed = 0

        // Phase 1: Sequentially copy & compress all selected URIs into app-private cacheDir and enqueue
        uris.forEachIndexed { index, uri ->
            onProgress(
                UploadProgressState(
                    phase = BatchPhase.PREPARING,
                    current = index + 1,
                    total = uris.size
                )
            )
            val compressed = runCatching {
                imageProcessor.compressGalleryUri(
                    uri = uri,
                    prefix = currentSettings.filePrefix,
                    sequenceIndex = if (uris.size > 1) index + 1 else null
                )
            }.getOrNull()

            if (compressed == null) {
                prepareFailed++
            } else {
                val record = ReceiptRecord(
                    id = UUID.randomUUID().toString(),
                    fileName = compressed.fileName,
                    createdAtMillis = System.currentTimeMillis() + index,
                    status = UploadStatus.QUEUED,
                    cachedFilePath = compressed.file.absolutePath,
                    fileSizeKb = compressed.sizeKb
                )
                historyStore.upsertRecord(record)
                staged.add(record to compressed.file)
            }
        }

        if (staged.isEmpty()) {
            return BatchUploadSummary(
                totalRequested = uris.size,
                stagedCount = 0,
                succeededCount = 0,
                failedCount = 0,
                prepareFailedCount = prepareFailed
            )
        }

        // Phase 2: Strictly serial 1-by-1 upload to GAS
        var succeeded = 0
        var failed = 0
        staged.forEachIndexed { index, (record, cachedFile) ->
            onProgress(
                UploadProgressState(
                    phase = BatchPhase.UPLOADING,
                    current = index + 1,
                    total = staged.size,
                    succeeded = succeeded,
                    failed = failed
                )
            )
            historyStore.upsertRecord(record.copy(status = UploadStatus.UPLOADING, errorMessage = null))
            when (executeUploadAndCleanup(record, cachedFile, currentSettings)) {
                is ProcessAndUploadOutcome.Uploaded -> succeeded++
                else -> failed++
            }
            onProgress(
                UploadProgressState(
                    phase = BatchPhase.UPLOADING,
                    current = index + 1,
                    total = staged.size,
                    succeeded = succeeded,
                    failed = failed
                )
            )
            if (index < staged.lastIndex) {
                delay(SERIAL_UPLOAD_INTERVAL_MS)
            }
        }

        return BatchUploadSummary(
            totalRequested = uris.size,
            stagedCount = staged.size,
            succeededCount = succeeded,
            failedCount = failed,
            prepareFailedCount = prepareFailed
        )
    }

    suspend fun retryRecord(recordId: String): ProcessAndUploadOutcome {
        val record = historyStore.findRecord(recordId)
            ?: return ProcessAndUploadOutcome.FailedBeforeQueue("対象レコードが見つかりません")
        val path = record.cachedFilePath
        val cachedFile = path?.let { File(it) }
        if (cachedFile == null || !cachedFile.exists()) {
            historyStore.removeRecord(recordId)
            return ProcessAndUploadOutcome.FailedBeforeQueue("一時画像が既に削除されているため再送信できません")
        }

        val currentSettings = settingsStore.current()
        historyStore.upsertRecord(record.copy(status = UploadStatus.UPLOADING, errorMessage = null))
        return executeUploadAndCleanup(record, cachedFile, currentSettings)
    }

    suspend fun retryAllPending(
        onProgress: (UploadProgressState) -> Unit = {}
    ): Pair<Int, Int> {
        val pending = historyStore.getPendingRecords()
        var succeeded = 0
        var failed = 0
        pending.forEachIndexed { index, rec ->
            onProgress(
                UploadProgressState(
                    phase = BatchPhase.RETRYING,
                    current = index + 1,
                    total = pending.size,
                    succeeded = succeeded,
                    failed = failed
                )
            )
            when (retryRecord(rec.id)) {
                is ProcessAndUploadOutcome.Uploaded -> succeeded++
                else -> failed++
            }
            if (index < pending.lastIndex) {
                delay(SERIAL_UPLOAD_INTERVAL_MS)
            }
        }
        return succeeded to failed
    }

    fun discardPendingRecord(recordId: String) {
        val removed = historyStore.removeRecord(recordId)
        removed?.cachedFilePath?.let { path ->
            imageProcessor.deleteFileQuietly(File(path))
        }
    }

    private suspend fun enqueueAndUploadCompressed(
        compressed: CompressedReceiptFile,
        settings: ScannerSettings
    ): ProcessAndUploadOutcome {
        val now = System.currentTimeMillis()
        val record = ReceiptRecord(
            id = UUID.randomUUID().toString(),
            fileName = compressed.fileName,
            createdAtMillis = now,
            status = UploadStatus.UPLOADING,
            cachedFilePath = compressed.file.absolutePath,
            fileSizeKb = compressed.sizeKb
        )
        historyStore.upsertRecord(record)
        return executeUploadAndCleanup(record, compressed.file, settings)
    }

    private suspend fun executeUploadAndCleanup(
        record: ReceiptRecord,
        cachedFile: File,
        settings: ScannerSettings
    ): ProcessAndUploadOutcome {
        val base64 = runCatching {
            imageProcessor.encodeToBase64(cachedFile)
        }.getOrElse { ex ->
            val reason = ex.localizedMessage ?: "Base64変換に失敗しました"
            historyStore.markPendingRetry(record.id, reason)
            return ProcessAndUploadOutcome.QueuedForRetry(record.fileName, reason)
        }

        val result = uploader.upload(
            gasWebAppUrl = settings.gasWebAppUrl,
            fileName = record.fileName,
            mimeType = "image/jpeg",
            imageBase64 = base64,
            folderId = settings.driveFolderId
        )

        return when (result) {
            is GasUploadResult.Success -> {
                // Immediately delete the temporary image inside cacheDir upon confirmed status == "success"
                val deleted = runCatching {
                    if (cachedFile.exists()) cachedFile.delete() else true
                }.getOrDefault(false)
                if (!deleted && cachedFile.exists()) {
                    cachedFile.deleteOnExit()
                }
                historyStore.markSuccess(
                    recordId = record.id,
                    parsed = result.parsed,
                    uploadedAtMillis = System.currentTimeMillis()
                )
                ReceiptScannerWidget.updateAllWidgets(appContext)
                ProcessAndUploadOutcome.Uploaded(
                    fileName = record.fileName,
                    message = result.message,
                    parsed = result.parsed
                )
            }

            is GasUploadResult.Failure -> {
                // Keep cached image intact in retry queue for 1-tap retry
                historyStore.markPendingRetry(record.id, result.reason)
                ProcessAndUploadOutcome.QueuedForRetry(record.fileName, result.reason)
            }
        }
    }

    companion object {
        // Gentle spacing between serial GAS uploads to reduce 503 burst throttling
        private const val SERIAL_UPLOAD_INTERVAL_MS = 400L
        // Guard against accidentally selecting huge non-JSON files during SAF import
        private const val MAX_BACKUP_BYTES = 10 * 1024 * 1024
    }
}
