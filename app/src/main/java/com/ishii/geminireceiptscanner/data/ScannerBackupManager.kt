package com.ishii.geminireceiptscanner.data

import com.ishii.geminireceiptscanner.model.ReceiptRecord
import com.ishii.geminireceiptscanner.model.ReceiptStats
import com.ishii.geminireceiptscanner.model.ReceiptStorePayload
import com.ishii.geminireceiptscanner.model.ScannerSettings
import com.ishii.geminireceiptscanner.model.UploadStatus
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import java.io.File
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

@Serializable
data class BackupStatsSnapshot(
    val todayCount: Int = 0,
    val thisMonthCount: Int = 0,
    val lastMonthCount: Int = 0,
    val totalCount: Int = 0
)

@Serializable
data class ScannerBackupDocument(
    val schemaVersion: Int = CURRENT_SCHEMA_VERSION,
    val appId: String = APP_ID,
    val exportedAtMillis: Long = System.currentTimeMillis(),
    val settings: ScannerSettings = ScannerSettings(),
    val statsSnapshot: BackupStatsSnapshot = BackupStatsSnapshot(),
    val successTimestamps: List<Long> = emptyList(),
    val records: List<ReceiptRecord> = emptyList()
) {
    companion object {
        const val CURRENT_SCHEMA_VERSION = 1
        const val APP_ID = "com.ishii.geminireceiptscanner"
    }
}

sealed class BackupExportResult {
    data class Success(
        val recordCount: Int,
        val totalCount: Int,
        val byteCount: Int
    ) : BackupExportResult()

    data class Failure(val reason: String) : BackupExportResult()
}

sealed class BackupImportResult {
    data class Success(
        val restoredRecordCount: Int,
        val restoredTotalCount: Int,
        val hasGasUrl: Boolean
    ) : BackupImportResult()

    data class Failure(val reason: String) : BackupImportResult()
}

/**
 * Pure serializer & validator for full app settings, counter timestamps, and upload history JSON backups.
 */
object ScannerBackupSerializer {

    private val prettyJson = Json {
        prettyPrint = true
        encodeDefaults = true
        ignoreUnknownKeys = true
        isLenient = false
    }

    private val parseJson = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
    }

    fun suggestBackupFileName(now: LocalDateTime = LocalDateTime.now()): String {
        val stamp = now.format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss"))
        return "gemini_receipt_scanner_backup_${stamp}.json"
    }

    fun encode(
        settings: ScannerSettings,
        payload: ReceiptStorePayload,
        stats: ReceiptStats,
        exportedAtMillis: Long = System.currentTimeMillis()
    ): String {
        val doc = ScannerBackupDocument(
            schemaVersion = ScannerBackupDocument.CURRENT_SCHEMA_VERSION,
            appId = ScannerBackupDocument.APP_ID,
            exportedAtMillis = exportedAtMillis,
            settings = settings,
            statsSnapshot = BackupStatsSnapshot(
                todayCount = stats.todayCount,
                thisMonthCount = stats.thisMonthCount,
                lastMonthCount = stats.lastMonthCount,
                totalCount = stats.totalCount
            ),
            successTimestamps = payload.successTimestamps,
            records = payload.records
        )
        return prettyJson.encodeToString(doc)
    }

    fun decodeAndValidate(
        rawJson: String,
        cacheFileExists: (String) -> Boolean = { path -> File(path).exists() }
    ): Result<ScannerBackupDocument> {
        val trimmed = rawJson.trim().removePrefix("\uFEFF")
        if (trimmed.isBlank()) {
            return Result.failure(IllegalArgumentException("選択されたファイルが空です"))
        }

        val rootElement = runCatching {
            parseJson.parseToJsonElement(trimmed)
        }.getOrElse {
            return Result.failure(
                IllegalArgumentException("JSONの解析に失敗しました（破損しているか、JSON形式ではありません）")
            )
        }

        val rootObj = rootElement as? JsonObject
            ?: return Result.failure(
                IllegalArgumentException("バックアップJSONの形式が不正です（オブジェクト形式ではありません）")
            )

        val hasRecognizedKeys = rootObj.containsKey("settings") ||
            rootObj.containsKey("records") ||
            rootObj.containsKey("successTimestamps")
        if (!hasRecognizedKeys) {
            return Result.failure(
                IllegalArgumentException("このJSONファイルには Gemini レシートスキャナーのバックアップデータが含まれていません")
            )
        }

        val decoded = runCatching {
            parseJson.decodeFromString<ScannerBackupDocument>(trimmed)
        }.getOrElse {
            return Result.failure(
                IllegalArgumentException("バックアップデータの読み込みに失敗しました（項目形式が破損しています）")
            )
        }

        if (decoded.schemaVersion < 1) {
            return Result.failure(
                IllegalArgumentException("対応していないバックアップバージョンです（schemaVersion=${decoded.schemaVersion}）")
            )
        }

        if (decoded.appId.isNotBlank() && decoded.appId != ScannerBackupDocument.APP_ID) {
            return Result.failure(
                IllegalArgumentException("別アプリのバックアップファイルのためインポートできません")
            )
        }

        val cleanSettings = ScannerSettings(
            gasWebAppUrl = decoded.settings.gasWebAppUrl.trim(),
            ledgerGasWebAppUrl = decoded.settings.ledgerGasWebAppUrl.trim(),
            driveFolderId = decoded.settings.driveFolderId.trim(),
            filePrefix = decoded.settings.filePrefix
                .trim()
                .replace(Regex("[^A-Za-z0-9_\\-]"), "")
                .ifBlank { ScannerSettings.DEFAULT_FILE_PREFIX }
        )

        val cleanTimestamps = decoded.successTimestamps
            .filter { it > 0L }
            .sorted()

        val cleanRecords = decoded.records.mapNotNull { rec ->
            if (rec.id.isBlank() || rec.fileName.isBlank()) return@mapNotNull null
            when (rec.status) {
                UploadStatus.SUCCESS -> rec.copy(
                    cachedFilePath = null,
                    errorMessage = null
                )
                UploadStatus.PENDING_RETRY,
                UploadStatus.QUEUED,
                UploadStatus.UPLOADING -> {
                    val path = rec.cachedFilePath
                    if (!path.isNullOrBlank() && cacheFileExists(path)) {
                        rec.copy(status = UploadStatus.PENDING_RETRY)
                    } else {
                        // Drop un-retryable temp entries whose local cache file does not exist on this device
                        null
                    }
                }
            }
        }

        return Result.success(
            decoded.copy(
                settings = cleanSettings,
                successTimestamps = cleanTimestamps,
                records = cleanRecords
            )
        )
    }
}
