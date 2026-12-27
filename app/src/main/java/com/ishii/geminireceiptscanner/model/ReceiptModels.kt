package com.ishii.geminireceiptscanner.model

import kotlinx.serialization.Serializable

@Serializable
data class ScannerSettings(
    val gasWebAppUrl: String = "",
    val ledgerGasWebAppUrl: String = "",
    val driveFolderId: String = "",
    val filePrefix: String = DEFAULT_FILE_PREFIX
) {
    companion object {
        const val DEFAULT_FILE_PREFIX = "receipt_"
    }
}

@Serializable
enum class UploadStatus(val labelJa: String) {
    QUEUED("送信待機中"),
    UPLOADING("送信中"),
    SUCCESS("送信完了・端末削除済"),
    PENDING_RETRY("再送信待機")
}

enum class BatchPhase {
    PREPARING,
    UPLOADING,
    RETRYING
}

data class UploadProgressState(
    val phase: BatchPhase,
    val current: Int,
    val total: Int,
    val succeeded: Int = 0,
    val failed: Int = 0
) {
    val statusText: String
        get() = when (phase) {
            BatchPhase.PREPARING -> "画像を圧縮・準備中... ($current / $total 枚)"
            BatchPhase.UPLOADING -> "アップロード中... ($current / $total 枚)"
            BatchPhase.RETRYING -> "再送信中... ($current / $total 枚)"
        }
}

@Serializable
data class ParsedReceiptInfo(
    val title: String = "",
    val total: String = "",
    val category: String = "",
    val summary: String = ""
) {
    val hasDisplayData: Boolean
        get() = title.isNotBlank() || total.isNotBlank() || category.isNotBlank() || summary.isNotBlank()
}

@Serializable
data class ReceiptRecord(
    val id: String,
    val fileName: String,
    val createdAtMillis: Long,
    val uploadedAtMillis: Long? = null,
    val status: UploadStatus = UploadStatus.UPLOADING,
    val cachedFilePath: String? = null,
    val fileSizeKb: Int = 0,
    val errorMessage: String? = null,
    val parsed: ParsedReceiptInfo? = null
)

data class ReceiptStats(
    val todayCount: Int = 0,
    val thisMonthCount: Int = 0,
    val lastMonthCount: Int = 0,
    val totalCount: Int = 0,
    val pendingCount: Int = 0
)

@Serializable
data class ReceiptStorePayload(
    val successTimestamps: List<Long> = emptyList(),
    val records: List<ReceiptRecord> = emptyList()
)
