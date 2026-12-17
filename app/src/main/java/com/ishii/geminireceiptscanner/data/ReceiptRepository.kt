package com.ishii.geminireceiptscanner.data

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import com.ishii.geminireceiptscanner.model.ParsedReceiptInfo
import com.ishii.geminireceiptscanner.model.ReceiptRecord
import com.ishii.geminireceiptscanner.model.ReceiptStats
import com.ishii.geminireceiptscanner.model.ScannerSettings
import com.ishii.geminireceiptscanner.model.UploadStatus
import com.ishii.geminireceiptscanner.network.GasReceiptUploader
import com.ishii.geminireceiptscanner.network.GasUploadResult
import com.ishii.geminireceiptscanner.widget.ReceiptScannerWidget
import kotlinx.coroutines.flow.StateFlow
import java.io.File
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

class ReceiptRepository(context: Context) {

    private val appContext = context.applicationContext

    val settingsStore = EncryptedSettingsStore(appContext)
    val historyStore = ReceiptHistoryStore(appContext)
    val imageProcessor = ReceiptImageProcessor(appContext)
    private val uploader = GasReceiptUploader()

    val settings: StateFlow<ScannerSettings> = settingsStore.settings
    val records: StateFlow<List<ReceiptRecord>> = historyStore.records
    val stats: StateFlow<ReceiptStats> = historyStore.stats

    fun createTempCaptureFile(): File = imageProcessor.createTempCaptureFile()

    fun deleteTempFile(file: File?) = imageProcessor.deleteFileQuietly(file)

    suspend fun loadPreviewBitmap(file: File): Bitmap? = imageProcessor.decodePreviewBitmap(file)

    fun saveSettings(updated: ScannerSettings): ScannerSettings = settingsStore.save(updated)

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

    suspend fun retryAllPending(): Pair<Int, Int> {
        val pending = historyStore.getPendingRecords()
        var succeeded = 0
        var failed = 0
        for (rec in pending) {
            when (retryRecord(rec.id)) {
                is ProcessAndUploadOutcome.Uploaded -> succeeded++
                else -> failed++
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
}
