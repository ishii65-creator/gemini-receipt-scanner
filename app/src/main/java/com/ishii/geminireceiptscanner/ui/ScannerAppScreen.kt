package com.ishii.geminireceiptscanner.ui

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import coil.compose.AsyncImage
import coil.drawable.MovieDrawable
import coil.request.ImageRequest
import coil.request.repeatCount
import com.ishii.geminireceiptscanner.R
import com.ishii.geminireceiptscanner.model.BatchPhase
import com.ishii.geminireceiptscanner.model.ReceiptRecord
import com.ishii.geminireceiptscanner.model.ReceiptStats
import com.ishii.geminireceiptscanner.model.ScannerSettings
import com.ishii.geminireceiptscanner.model.UploadProgressState
import com.ishii.geminireceiptscanner.model.UploadStatus
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private const val MAX_GALLERY_PICK_COUNT = 20
private const val MASCOT_GIF_ASSET_NAME = "gemini_receipt.gif"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScannerAppScreen(
    viewModel: ScannerViewModel,
    openCameraTrigger: Int = 0
) {
    val context = LocalContext.current
    val settings by viewModel.settings.collectAsState()
    val records by viewModel.records.collectAsState()
    val stats by viewModel.stats.collectAsState()
    val isBusy by viewModel.isBusy.collectAsState()
    val uploadProgress by viewModel.uploadProgress.collectAsState()
    val statusBanner by viewModel.statusBanner.collectAsState()
    val backupStatus by viewModel.backupStatus.collectAsState()
    val ledgerEntries by viewModel.ledgerEntries.collectAsState()
    val ledgerLastSyncedAtMillis by viewModel.ledgerLastSyncedAtMillis.collectAsState()
    val isLedgerSyncing by viewModel.isLedgerSyncing.collectAsState()
    val isLedgerSaving by viewModel.isLedgerSaving.collectAsState()
    val ledgerError by viewModel.ledgerError.collectAsState()

    var selectedTab by remember { mutableIntStateOf(0) }
    var showCameraScreen by remember { mutableStateOf(false) }
    var pendingImportUri by remember { mutableStateOf<Uri?>(null) }
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(Unit) {
        viewModel.refreshStatsForDate()
    }

    LaunchedEffect(statusBanner) {
        statusBanner?.let { message ->
            snackbarHostState.showSnackbar(message)
            viewModel.clearBanner()
        }
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            showCameraScreen = true
        } else {
            Toast.makeText(
                context,
                "レシート撮影にはカメラ権限が必要です",
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    val galleryPickerLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(MAX_GALLERY_PICK_COUNT)
    ) { uris ->
        if (uris.isNotEmpty()) {
            viewModel.uploadGalleryReceipts(uris)
        }
    }

    val exportBackupLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            viewModel.exportBackup(uri)
        }
    }

    val importBackupLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            pendingImportUri = uri
        }
    }

    val launchCamera: () -> Unit = {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
            PackageManager.PERMISSION_GRANTED
        ) {
            showCameraScreen = true
        } else {
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    LaunchedEffect(openCameraTrigger) {
        if (openCameraTrigger > 0) {
            selectedTab = 0
            launchCamera()
        }
    }

    if (showCameraScreen) {
        CameraCaptureScreen(
            createTempCaptureFile = viewModel::createTempCaptureFile,
            loadPreviewBitmap = viewModel::loadPreviewBitmap,
            onDeleteTempFile = viewModel::deleteTempFile,
            onConfirmUpload = { capturedFile ->
                showCameraScreen = false
                viewModel.uploadCapturedReceipt(capturedFile)
            },
            onClose = { showCameraScreen = false }
        )
        return
    }

    pendingImportUri?.let { uriToRestore ->
        AlertDialog(
            onDismissRequest = { pendingImportUri = null },
            title = { Text("JSONバックアップから復元", fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "選択したJSONファイルの内容で、現在の設定（GAS URL・スプレッドシート連携 URL・フォルダID・プレフィックス）・登録カウンター・送信履歴を上書き復元します。よろしいですか？"
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        pendingImportUri = null
                        viewModel.importBackup(uriToRestore)
                    }
                ) {
                    Text("復元する", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingImportUri = null }) {
                    Text("キャンセル")
                }
            }
        )
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Image(
                            painter = painterResource(R.drawable.mascot_scanner_hero),
                            contentDescription = "ジェミニくん",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.size(38.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Column {
                            Text(
                                text = "Gemini レシートスキャナー",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = when (selectedTab) {
                                    1 -> "家計簿データ（スプレッドシート連携）"
                                    else -> if (settings.gasWebAppUrl.isNotBlank()) {
                                        "Drive保存・Gemini AI読取・Notion自動登録"
                                    } else {
                                        "設定タブで GAS Webアプリ URL を登録してください"
                                    }
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            )
        },
        bottomBar = {
            NavigationBar {
                NavigationBarItem(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    icon = { Icon(Icons.Rounded.Home, contentDescription = null) },
                    label = { Text("ホーム") }
                )
                NavigationBarItem(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    icon = { Icon(Icons.AutoMirrored.Rounded.ReceiptLong, contentDescription = null) },
                    label = { Text("履歴") }
                )
                NavigationBarItem(
                    selected = selectedTab == 2,
                    onClick = { selectedTab = 2 },
                    icon = { Icon(Icons.Rounded.Settings, contentDescription = null) },
                    label = { Text("設定") }
                )
            }
        }
    ) { innerPadding ->
        when (selectedTab) {
            0 -> HomeDashboardContent(
                modifier = Modifier.padding(innerPadding),
                settings = settings,
                stats = stats,
                records = records,
                isBusy = isBusy,
                uploadProgress = uploadProgress,
                onCaptureClick = launchCamera,
                onGalleryClick = {
                    galleryPickerLauncher.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                    )
                },
                onRetrySingleClick = viewModel::retryRecord,
                onRetryAllClick = viewModel::retryAllPending,
                onDiscardPendingClick = viewModel::discardPendingRecord,
                onOpenSettingsClick = { selectedTab = 2 }
            )

            1 -> LedgerHistoryScreenContent(
                modifier = Modifier.padding(innerPadding),
                ledgerGasWebAppUrl = settings.ledgerGasWebAppUrl,
                entries = ledgerEntries,
                lastSyncedAtMillis = ledgerLastSyncedAtMillis,
                isSyncing = isLedgerSyncing,
                isSaving = isLedgerSaving,
                errorMessage = ledgerError,
                onRefreshClick = { viewModel.syncLedger(silentIfNotConfigured = false) },
                onAutoSyncIfNeeded = { viewModel.syncLedger(silentIfNotConfigured = true) },
                onAddEntry = viewModel::addLedgerEntry,
                onUpdateEntry = viewModel::updateLedgerEntry,
                onDeleteEntry = viewModel::deleteLedgerEntry,
                onOpenSettingsClick = { selectedTab = 2 }
            )

            else -> SettingsScreenContent(
                modifier = Modifier.padding(innerPadding),
                settings = settings,
                stats = stats,
                recordCount = records.size,
                isBusy = isBusy,
                backupStatus = backupStatus,
                onSaveSettings = viewModel::saveSettings,
                onExportBackupClick = {
                    viewModel.clearBackupStatus()
                    exportBackupLauncher.launch(viewModel.suggestBackupFileName())
                },
                onImportBackupClick = {
                    viewModel.clearBackupStatus()
                    importBackupLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
                }
            )
        }
    }
}

@Composable
private fun HomeDashboardContent(
    modifier: Modifier,
    settings: ScannerSettings,
    stats: ReceiptStats,
    records: List<ReceiptRecord>,
    isBusy: Boolean,
    uploadProgress: UploadProgressState?,
    onCaptureClick: () -> Unit,
    onGalleryClick: () -> Unit,
    onRetrySingleClick: (String) -> Unit,
    onRetryAllClick: () -> Unit,
    onDiscardPendingClick: (String) -> Unit,
    onOpenSettingsClick: () -> Unit
) {
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        if (isBusy || uploadProgress != null) {
            item {
                UploadProgressCard(progress = uploadProgress)
            }
        }

        // 1. Statistics Dashboard Card (Today / This Month / Last Month / Total)
        item {
            StatsDashboardCard(stats = stats)
        }

        // GAS URL missing prompt
        if (settings.gasWebAppUrl.isBlank()) {
            item {
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)
                    )
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "GAS Webアプリ URL が未設定です",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "設定タブで GAS Webアプリ URL を登録すると、撮影後すぐに Drive 保存・AI 読取・Notion 登録が自動実行されます。",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        FilledTonalButton(onClick = onOpenSettingsClick) {
                            Text("設定へ", fontSize = 12.sp)
                        }
                    }
                }
            }
        }

        // 2. Main Action Area: Large Camera Capture CTA + Multi-Image Gallery Picker
        item {
            Card(
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    AnimatedGeminiMascot(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(132.dp)
                    )

                    Button(
                        onClick = onCaptureClick,
                        enabled = !isBusy,
                        shape = RoundedCornerShape(20.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(62.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CameraAlt,
                            contentDescription = null,
                            modifier = Modifier.size(26.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = "レシートを撮影",
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    OutlinedButton(
                        onClick = onGalleryClick,
                        enabled = !isBusy,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(46.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PhotoLibrary,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "ギャラリーから選択（複数可）",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }

                    Text(
                        text = "撮影したレシートは端末アルバムに保存せず、送信成功と同時にキャッシュから自動削除します（複数選択時は1枚ずつ順番に送信）。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // Pending retry banner if any failed uploads exist
        if (stats.pendingCount > 0) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = Color(0xFFFFF7ED)),
                    modifier = Modifier.border(
                        width = 1.dp,
                        color = Color(0xFFF59E0B),
                        shape = RoundedCornerShape(16.dp)
                    )
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CloudUpload,
                            contentDescription = null,
                            tint = Color(0xFFD97706)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "再送信待機中のレシートが ${stats.pendingCount} 件あります",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFF78350F)
                            )
                            Text(
                                text = "一時キャッシュに安全に保持されています",
                                style = MaterialTheme.typography.bodySmall,
                                color = Color(0xFF92400E)
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Button(
                            onClick = onRetryAllClick,
                            enabled = !isBusy,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Text("一括再送", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }

        // 3. Recent Upload History Header
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "直近の送信履歴",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "${records.size} 件表示",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        if (records.isEmpty()) {
            item {
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                    )
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(18.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ReceiptLong,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Text(
                            text = "まだ送信履歴がありません。上のボタンからレシートを撮影してみましょう！",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        } else {
            items(records, key = { it.id }) { rec ->
                ReceiptHistoryRow(
                    record = rec,
                    isBusy = isBusy,
                    onRetryClick = { onRetrySingleClick(rec.id) },
                    onDiscardClick = { onDiscardPendingClick(rec.id) }
                )
            }
        }

        item { Spacer(modifier = Modifier.height(8.dp)) }
    }
}

@Composable
private fun UploadProgressCard(progress: UploadProgressState?) {
    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.85f)
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.5.dp,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = progress?.statusText ?: "アップロード中...",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }

                if (progress != null && progress.total > 1) {
                    val percent = ((progress.current.toFloat() / progress.total.toFloat()) * 100f)
                        .toInt()
                        .coerceIn(0, 100)
                    Text(
                        text = "$percent%",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }

            if (progress != null && progress.total > 1) {
                LinearProgressIndicator(
                    progress = { (progress.current.toFloat() / progress.total.coerceAtLeast(1)).coerceIn(0f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(8.dp))
                )
                val detail = when (progress.phase) {
                    BatchPhase.PREPARING -> "選択画像をキャッシュへ順次コピー＆圧縮しています…"
                    BatchPhase.UPLOADING, BatchPhase.RETRYING ->
                        "1枚ずつ順番に送信中 · 完了 ${progress.succeeded}件 / エラー待機 ${progress.failed}件"
                }
                Text(
                    text = detail,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
                )
            } else {
                LinearProgressIndicator(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(8.dp))
                )
                Text(
                    text = "レシートを圧縮して送信・Gemini AI 読み取り＆Notion 登録中…",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
                )
            }
        }
    }
}

@Composable
private fun StatsDashboardCard(stats: ReceiptStats) {
    Card(
        shape = RoundedCornerShape(24.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.linearGradient(
                        colors = listOf(Color(0xFFFFB703), Color(0xFFE87A00))
                    )
                )
                .padding(16.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "レシート登録カウンター",
                    color = Color(0xFF451A03),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    StatTile(label = "今日", count = stats.todayCount, modifier = Modifier.weight(1f))
                    StatTile(label = "今月", count = stats.thisMonthCount, modifier = Modifier.weight(1f))
                    StatTile(label = "先月", count = stats.lastMonthCount, modifier = Modifier.weight(1f))
                    StatTile(label = "累計", count = stats.totalCount, modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun StatTile(
    label: String,
    count: Int,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(Color(0xEAFFFFFF))
            .padding(vertical = 10.dp, horizontal = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = label,
            color = Color(0xFF78350F),
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = "$count",
            color = Color(0xFF1C1917),
            fontSize = 22.sp,
            fontWeight = FontWeight.ExtraBold,
            maxLines = 1
        )
        Text(
            text = "枚",
            color = Color(0xFF78716C),
            fontSize = 10.sp
        )
    }
}

@Composable
private fun ReceiptHistoryRow(
    record: ReceiptRecord,
    isBusy: Boolean,
    onRetryClick: () -> Unit,
    onDiscardClick: () -> Unit
) {
    val timeLabel = remember(record.uploadedAtMillis, record.createdAtMillis) {
        val ts = record.uploadedAtMillis ?: record.createdAtMillis
        Instant.ofEpochMilli(ts)
            .atZone(ZoneId.systemDefault())
            .toLocalDateTime()
            .format(DateTimeFormatter.ofPattern("MM/dd HH:mm"))
    }
    val parsed = record.parsed
    val displayTitle = parsed?.title?.takeIf { it.isNotBlank() } ?: record.fileName
    val displayTotal = parsed?.total?.takeIf { it.isNotBlank() }
    val displayCategory = parsed?.category?.takeIf { it.isNotBlank() }
    val displaySummary = parsed?.summary?.takeIf { it.isNotBlank() }

    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Top row: status icon + store title + total amount
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                when (record.status) {
                    UploadStatus.SUCCESS -> Icon(
                        imageVector = Icons.Rounded.CheckCircle,
                        contentDescription = "送信完了",
                        tint = Color(0xFF059669),
                        modifier = Modifier.size(22.dp)
                    )
                    UploadStatus.PENDING_RETRY -> Icon(
                        imageVector = Icons.Rounded.ErrorOutline,
                        contentDescription = "再送信待機",
                        tint = Color(0xFFD97706),
                        modifier = Modifier.size(22.dp)
                    )
                    UploadStatus.QUEUED -> Icon(
                        imageVector = Icons.Rounded.Schedule,
                        contentDescription = "送信待機中",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(22.dp)
                    )
                    UploadStatus.UPLOADING -> CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        strokeWidth = 2.dp
                    )
                }

                Spacer(modifier = Modifier.width(10.dp))

                Text(
                    text = displayTitle,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )

                if (displayTotal != null) {
                    Spacer(modifier = Modifier.width(8.dp))
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(MaterialTheme.colorScheme.primaryContainer)
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = displayTotal,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.ExtraBold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            maxLines = 1
                        )
                    }
                }
            }

            // Middle metadata row: category badge + timestamp + status
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (displayCategory != null) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(MaterialTheme.colorScheme.secondaryContainer)
                            .padding(horizontal = 8.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = displayCategory,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            maxLines = 1
                        )
                    }
                }

                Text(
                    text = "$timeLabel · ${record.status.labelJa}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
            }

            // Summary block when GAS returned parsed.summary
            if (displaySummary != null) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
                        .padding(horizontal = 10.dp, vertical = 8.dp)
                ) {
                    Text(
                        text = displaySummary,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            // Subtle file metadata when store title replaced fileName
            if (parsed?.title?.isNotBlank() == true) {
                Text(
                    text = "${record.fileName} (${record.fileSizeKb} KB)",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            // Pending retry reason & 1-tap retry controls
            if (record.status == UploadStatus.PENDING_RETRY) {
                if (!record.errorMessage.isNullOrBlank()) {
                    Text(
                        text = "理由：${record.errorMessage}",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color(0xFFB45309)
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = onDiscardClick,
                        enabled = !isBusy,
                        modifier = Modifier.size(36.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = "破棄",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    FilledTonalButton(
                        onClick = onRetryClick,
                        enabled = !isBusy,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                        modifier = Modifier.height(36.dp)
                    ) {
                        Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("再送信", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
private fun AnimatedGeminiMascot(
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val hasGifAsset = remember(context) {
        runCatching {
            context.assets.open(MASCOT_GIF_ASSET_NAME).use { true }
        }.getOrDefault(false)
    }

    Box(
        modifier = modifier,
        contentAlignment = Alignment.Center
    ) {
        if (hasGifAsset) {
            val request = remember(context) {
                runCatching {
                    ImageRequest.Builder(context)
                        .data("file:///android_asset/$MASCOT_GIF_ASSET_NAME")
                        .repeatCount(MovieDrawable.REPEAT_INFINITE)
                        .crossfade(false)
                        .build()
                }.getOrNull()
            }

            if (request != null) {
                val fallbackPainter = painterResource(R.drawable.mascot_scanner_hero)
                AsyncImage(
                    model = request,
                    contentDescription = "カメラとレシートを持つジェミニくん（アニメーション）",
                    placeholder = fallbackPainter,
                    error = fallbackPainter,
                    fallback = fallbackPainter,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(RoundedCornerShape(16.dp))
                )
            } else {
                Image(
                    painter = painterResource(R.drawable.mascot_scanner_hero),
                    contentDescription = "カメラとレシートを持つジェミニくん",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.size(104.dp)
                )
            }
        } else {
            Image(
                painter = painterResource(R.drawable.mascot_scanner_hero),
                contentDescription = "カメラとレシートを持つジェミニくん",
                contentScale = ContentScale.Fit,
                modifier = Modifier.size(104.dp)
            )
        }
    }
}

@Composable
private fun SettingsScreenContent(
    modifier: Modifier,
    settings: ScannerSettings,
    stats: ReceiptStats,
    recordCount: Int,
    isBusy: Boolean,
    backupStatus: BackupStatusMessage?,
    onSaveSettings: (ScannerSettings) -> Unit,
    onExportBackupClick: () -> Unit,
    onImportBackupClick: () -> Unit
) {
    var gasUrl by remember(settings.gasWebAppUrl) { mutableStateOf(settings.gasWebAppUrl) }
    var ledgerGasUrl by remember(settings.ledgerGasWebAppUrl) { mutableStateOf(settings.ledgerGasWebAppUrl) }
    var folderId by remember(settings.driveFolderId) { mutableStateOf(settings.driveFolderId) }
    var filePrefix by remember(settings.filePrefix) { mutableStateOf(settings.filePrefix) }
    var showGasUrl by remember { mutableStateOf(false) }
    var showLedgerGasUrl by remember { mutableStateOf(false) }

    val previewTimestamp = remember {
        LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss"))
    }
    val previewPrefix = filePrefix.trim().replace(Regex("[^A-Za-z0-9_\\-]"), "")
        .ifBlank { ScannerSettings.DEFAULT_FILE_PREFIX }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Card(
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)
            )
        ) {
            Row(
                modifier = Modifier.padding(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Rounded.Lock,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = "GAS Webアプリ URL・スプレッドシート連携 URL・フォルダID・プレフィックスは EncryptedSharedPreferences (AES256-GCM) で端末内に暗号化保存されます。",
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }

        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "GAS 連携設定",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )

                OutlinedTextField(
                    value = gasUrl,
                    onValueChange = { gasUrl = it },
                    label = { Text("レシート送信用 GAS Webアプリ URL") },
                    placeholder = { Text("https://script.google.com/macros/s/.../exec") },
                    singleLine = true,
                    visualTransformation = if (showGasUrl) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { showGasUrl = !showGasUrl }) {
                            Icon(
                                imageVector = if (showGasUrl) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                contentDescription = "表示切替"
                            )
                        }
                    },
                    supportingText = { Text("撮影・選択したレシート画像を Drive 保存＆Notion 登録する GAS URL") },
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = ledgerGasUrl,
                    onValueChange = { ledgerGasUrl = it },
                    label = { Text("スプレッドシート連携用 GAS Webアプリ URL") },
                    placeholder = { Text("https://script.google.com/macros/s/.../exec") },
                    singleLine = true,
                    visualTransformation = if (showLedgerGasUrl) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { showLedgerGasUrl = !showLedgerGasUrl }) {
                            Icon(
                                imageVector = if (showLedgerGasUrl) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                contentDescription = "表示切替"
                            )
                        }
                    },
                    supportingText = { Text("履歴タブで「家計簿データ」シートの取得・編集・削除・手動追加を行う GAS URL") },
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = folderId,
                    onValueChange = { folderId = it },
                    label = { Text("保存先 Google ドライブ フォルダID（任意）") },
                    placeholder = { Text("空欄の場合は GAS 側のデフォルトフォルダを使用") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = filePrefix,
                    onValueChange = { filePrefix = it },
                    label = { Text("ファイル名プレフィックス") },
                    placeholder = { Text(ScannerSettings.DEFAULT_FILE_PREFIX) },
                    singleLine = true,
                    supportingText = { Text("出力例：${previewPrefix}${previewTimestamp}.jpg") },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        Button(
            onClick = {
                onSaveSettings(
                    ScannerSettings(
                        gasWebAppUrl = gasUrl.trim(),
                        ledgerGasWebAppUrl = ledgerGasUrl.trim(),
                        driveFolderId = folderId.trim(),
                        filePrefix = filePrefix.trim().ifBlank { ScannerSettings.DEFAULT_FILE_PREFIX }
                    )
                )
            },
            enabled = !isBusy,
            modifier = Modifier
                .fillMaxWidth()
                .height(50.dp)
        ) {
            Text("暗号化保存する", fontWeight = FontWeight.Bold)
        }

        // JSON Backup Export / Import Card
        Card(
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "データのバックアップ・復元（JSON）",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "現在の設定（GAS URL・フォルダID・プレフィックス）、レシート登録カウンター（今日 ${stats.todayCount}枚 / 今月 ${stats.thisMonthCount}枚 / 先月 ${stats.lastMonthCount}枚 / 累計 ${stats.totalCount}枚）、送信履歴（${recordCount}件）を1つのJSONファイルへ保存・復元できます。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                if (backupStatus != null) {
                    val bgColor = if (backupStatus.isError) Color(0xFFFEF2F2) else Color(0xFFECFDF5)
                    val borderColor = if (backupStatus.isError) Color(0xFFEF4444) else Color(0xFF10B981)
                    val textColor = if (backupStatus.isError) Color(0xFF991B1B) else Color(0xFF065F46)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(bgColor)
                            .border(1.dp, borderColor, RoundedCornerShape(12.dp))
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = if (backupStatus.isError) Icons.Rounded.ErrorOutline else Icons.Rounded.CheckCircle,
                            contentDescription = null,
                            tint = textColor,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = backupStatus.message,
                            style = MaterialTheme.typography.bodySmall,
                            color = textColor,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }

                FilledTonalButton(
                    onClick = onExportBackupClick,
                    enabled = !isBusy,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Download,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("データをJSONでエクスポート（保存）", fontWeight = FontWeight.Bold)
                }

                OutlinedButton(
                    onClick = onImportBackupClick,
                    enabled = !isBusy,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.UploadFile,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("JSONからインポート（復元）", fontWeight = FontWeight.Bold)
                }

                Text(
                    text = "※ エクスポートされたJSONファイルにはGAS Webアプリ URLが含まれるため、保管先（Googleドライブやダウンロードフォルダ等）の取り扱いにご注意ください。",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        Card(
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
            )
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = "GAS Webアプリ 連携仕様",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "• POST JSON: fileName, mimeType (\"image/jpeg\"), imageBase64 (長辺最大1600px / 品質80%), folderId\n" +
                        "• GAS側処理：Googleドライブ保存 → Gemini AI レシート読取 → Notion『いろいろノート』へ「レシート」タグ付き自動登録\n" +
                        "• レスポンス：status == \"success\" を受信した瞬間に cacheDir 内の一時画像を確実に削除し、parsed (title / total / category / summary) を履歴カードへ反映します。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))
    }
}
