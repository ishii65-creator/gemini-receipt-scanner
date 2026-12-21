package com.ishii.geminireceiptscanner.ui

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.ishii.geminireceiptscanner.ReceiptScannerApp
import com.ishii.geminireceiptscanner.data.BackupExportResult
import com.ishii.geminireceiptscanner.data.BackupImportResult
import com.ishii.geminireceiptscanner.data.ProcessAndUploadOutcome
import com.ishii.geminireceiptscanner.model.BatchPhase
import com.ishii.geminireceiptscanner.model.ReceiptRecord
import com.ishii.geminireceiptscanner.model.ReceiptStats
import com.ishii.geminireceiptscanner.model.ScannerSettings
import com.ishii.geminireceiptscanner.model.UploadProgressState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.File

data class BackupStatusMessage(
    val isError: Boolean,
    val message: String
)

class ScannerViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = ReceiptScannerApp.getRepository(application)

    val settings: StateFlow<ScannerSettings> = repository.settings
    val records: StateFlow<List<ReceiptRecord>> = repository.records
    val stats: StateFlow<ReceiptStats> = repository.stats

    private val _isBusy = MutableStateFlow(false)
    val isBusy: StateFlow<Boolean> = _isBusy.asStateFlow()

    private val _uploadProgress = MutableStateFlow<UploadProgressState?>(null)
    val uploadProgress: StateFlow<UploadProgressState?> = _uploadProgress.asStateFlow()

    private val _statusBanner = MutableStateFlow<String?>(null)
    val statusBanner: StateFlow<String?> = _statusBanner.asStateFlow()

    private val _backupStatus = MutableStateFlow<BackupStatusMessage?>(null)
    val backupStatus: StateFlow<BackupStatusMessage?> = _backupStatus.asStateFlow()

    fun createTempCaptureFile(): File = repository.createTempCaptureFile()

    fun deleteTempFile(file: File?) = repository.deleteTempFile(file)

    suspend fun loadPreviewBitmap(file: File): Bitmap? = repository.loadPreviewBitmap(file)

    fun refreshStatsForDate() {
        repository.historyStore.refreshDateRolloverStats()
        viewModelScope.launch {
            repository.refreshWidgets()
        }
    }

    fun clearBanner() {
        _statusBanner.value = null
    }

    fun clearBackupStatus() {
        _backupStatus.value = null
    }

    fun saveSettings(updated: ScannerSettings) {
        repository.saveSettings(updated)
        _statusBanner.value = "設定を暗号化保存しました"
    }

    fun suggestBackupFileName(): String = repository.suggestBackupFileName()

    fun exportBackup(uri: Uri) {
        viewModelScope.launch {
            _isBusy.value = true
            try {
                when (val result = repository.exportBackupToUri(uri)) {
                    is BackupExportResult.Success -> {
                        val msg = "JSONバックアップを保存しました（履歴 ${result.recordCount}件・累計 ${result.totalCount}枚）"
                        _backupStatus.value = BackupStatusMessage(isError = false, message = msg)
                        _statusBanner.value = msg
                    }
                    is BackupExportResult.Failure -> {
                        _backupStatus.value = BackupStatusMessage(isError = true, message = result.reason)
                        _statusBanner.value = result.reason
                    }
                }
            } finally {
                _isBusy.value = false
            }
        }
    }

    fun importBackup(uri: Uri) {
        viewModelScope.launch {
            _isBusy.value = true
            try {
                when (val result = repository.importBackupFromUri(uri)) {
                    is BackupImportResult.Success -> {
                        val urlNote = if (result.hasGasUrl) "GAS URL 含む" else "GAS URL 未設定"
                        val msg = "バックアップを復元しました（設定[$urlNote]・履歴 ${result.restoredRecordCount}件・累計 ${result.restoredTotalCount}枚）"
                        _backupStatus.value = BackupStatusMessage(isError = false, message = msg)
                        _statusBanner.value = msg
                    }
                    is BackupImportResult.Failure -> {
                        _backupStatus.value = BackupStatusMessage(isError = true, message = result.reason)
                        _statusBanner.value = result.reason
                    }
                }
            } finally {
                _isBusy.value = false
            }
        }
    }

    fun uploadCapturedReceipt(rawCaptureFile: File) {
        viewModelScope.launch {
            _isBusy.value = true
            _uploadProgress.value = UploadProgressState(BatchPhase.UPLOADING, current = 1, total = 1)
            try {
                when (val outcome = repository.uploadCapturedFile(rawCaptureFile)) {
                    is ProcessAndUploadOutcome.Uploaded -> {
                        val label = formatUploadedLabel(outcome)
                        _statusBanner.value = "送信完了＆端末削除済（$label）"
                    }
                    is ProcessAndUploadOutcome.QueuedForRetry -> {
                        _statusBanner.value = "送信失敗のため再送信キューに保留しました：${outcome.reason}"
                    }
                    is ProcessAndUploadOutcome.FailedBeforeQueue -> {
                        _statusBanner.value = "処理エラー：${outcome.reason}"
                    }
                }
            } finally {
                _uploadProgress.value = null
                _isBusy.value = false
            }
        }
    }

    fun uploadGalleryReceipts(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            _isBusy.value = true
            try {
                if (uris.size == 1) {
                    _uploadProgress.value = UploadProgressState(BatchPhase.UPLOADING, current = 1, total = 1)
                    when (val outcome = repository.uploadGalleryUri(uris.first())) {
                        is ProcessAndUploadOutcome.Uploaded -> {
                            val label = formatUploadedLabel(outcome)
                            _statusBanner.value = "送信完了＆一時ファイル削除済（$label）"
                        }
                        is ProcessAndUploadOutcome.QueuedForRetry -> {
                            _statusBanner.value = "送信失敗のため再送信キューに保留しました：${outcome.reason}"
                        }
                        is ProcessAndUploadOutcome.FailedBeforeQueue -> {
                            _statusBanner.value = "読み込みエラー：${outcome.reason}"
                        }
                    }
                } else {
                    val summary = repository.uploadGalleryUris(uris) { progress ->
                        _uploadProgress.value = progress
                    }
                    _statusBanner.value = when {
                        summary.stagedCount == 0 ->
                            "選択した${summary.totalRequested}枚の読み込みに失敗しました"
                        summary.failedCount == 0 && summary.prepareFailedCount == 0 ->
                            "${summary.succeededCount}枚のレシートを送信完了＆端末から自動削除しました"
                        summary.succeededCount > 0 -> {
                            val pendingNote = if (summary.failedCount > 0) "・${summary.failedCount}枚は再送信待機中" else ""
                            val readErrNote = if (summary.prepareFailedCount > 0) "・${summary.prepareFailedCount}枚は読込失敗" else ""
                            "${summary.totalRequested}枚中 ${summary.succeededCount}枚送信完了${pendingNote}${readErrNote}"
                        }
                        else ->
                            "${summary.failedCount}枚の送信に失敗しました（キャッシュに保持済・再送信できます）"
                    }
                }
            } finally {
                _uploadProgress.value = null
                _isBusy.value = false
            }
        }
    }

    fun retryRecord(recordId: String) {
        viewModelScope.launch {
            _isBusy.value = true
            _uploadProgress.value = UploadProgressState(BatchPhase.RETRYING, current = 1, total = 1)
            try {
                when (val outcome = repository.retryRecord(recordId)) {
                    is ProcessAndUploadOutcome.Uploaded -> {
                        val label = formatUploadedLabel(outcome)
                        _statusBanner.value = "再送信完了＆端末削除済（$label）"
                    }
                    is ProcessAndUploadOutcome.QueuedForRetry -> {
                        _statusBanner.value = "再送信に失敗しました：${outcome.reason}"
                    }
                    is ProcessAndUploadOutcome.FailedBeforeQueue -> {
                        _statusBanner.value = outcome.reason
                    }
                }
            } finally {
                _uploadProgress.value = null
                _isBusy.value = false
            }
        }
    }

    private fun formatUploadedLabel(outcome: ProcessAndUploadOutcome.Uploaded): String {
        val parsed = outcome.parsed
        val parts = listOfNotNull(
            parsed?.title?.takeIf { it.isNotBlank() },
            parsed?.total?.takeIf { it.isNotBlank() }
        )
        return if (parts.isNotEmpty()) parts.joinToString(" / ") else outcome.fileName
    }

    fun retryAllPending() {
        viewModelScope.launch {
            _isBusy.value = true
            try {
                val (ok, fail) = repository.retryAllPending { progress ->
                    _uploadProgress.value = progress
                }
                _statusBanner.value = when {
                    ok > 0 && fail == 0 -> "保留中の${ok}件をすべて送信＆削除しました"
                    ok > 0 && fail > 0 -> "${ok}件送信完了 / ${fail}件は再送信待機中です"
                    fail > 0 -> "再送信に失敗しました（通信状況またはGAS URLを確認してください）"
                    else -> "再送信対象のレシートはありません"
                }
            } finally {
                _uploadProgress.value = null
                _isBusy.value = false
            }
        }
    }

    fun discardPendingRecord(recordId: String) {
        repository.discardPendingRecord(recordId)
        _statusBanner.value = "保留中のレシート一時ファイルを削除しました"
    }
}
