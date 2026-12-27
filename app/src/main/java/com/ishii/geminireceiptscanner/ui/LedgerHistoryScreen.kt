package com.ishii.geminireceiptscanner.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.List
import androidx.compose.material.icons.automirrored.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.ishii.geminireceiptscanner.model.LedgerEntry
import com.ishii.geminireceiptscanner.model.LedgerEntryDraft
import com.ishii.geminireceiptscanner.model.LedgerQueryEngine
import com.ishii.geminireceiptscanner.model.LedgerReceiptGroup
import com.ishii.geminireceiptscanner.model.LedgerViewMode
import java.text.NumberFormat
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
fun LedgerHistoryScreenContent(
    modifier: Modifier,
    ledgerGasWebAppUrl: String,
    entries: List<LedgerEntry>,
    lastSyncedAtMillis: Long?,
    isSyncing: Boolean,
    isSaving: Boolean,
    errorMessage: String?,
    onRefreshClick: () -> Unit,
    onAutoSyncIfNeeded: () -> Unit,
    onAddEntry: (LedgerEntryDraft, () -> Unit) -> Unit,
    onUpdateEntry: (LedgerEntryDraft, () -> Unit) -> Unit,
    onDeleteEntry: (String, () -> Unit) -> Unit,
    onOpenSettingsClick: () -> Unit
) {
    var selectedMonth by remember { mutableStateOf(YearMonth.now()) }
    var isAllPeriods by remember { mutableStateOf(false) }
    var viewMode by remember { mutableStateOf(LedgerViewMode.RECEIPT_GROUPED) }
    var searchQuery by remember { mutableStateOf("") }
    var selectedTag by remember { mutableStateOf<String?>(null) }

    var editingEntry by remember { mutableStateOf<LedgerEntry?>(null) }
    var showAddDialog by remember { mutableStateOf(false) }

    LaunchedEffect(ledgerGasWebAppUrl) {
        if (ledgerGasWebAppUrl.isNotBlank() && lastSyncedAtMillis == null && entries.isEmpty()) {
            onAutoSyncIfNeeded()
        }
    }

    val availableTags = remember(entries) {
        LedgerQueryEngine.extractAvailableTags(entries)
    }

    val filteredEntries = remember(entries, selectedMonth, isAllPeriods, selectedTag, searchQuery) {
        LedgerQueryEngine.filterEntries(
            entries = entries,
            selectedMonth = selectedMonth,
            isAllPeriods = isAllPeriods,
            selectedTag = selectedTag,
            searchQuery = searchQuery
        )
    }

    val receiptGroups = remember(filteredEntries) {
        LedgerQueryEngine.groupByReceipt(filteredEntries)
    }

    val summary = remember(filteredEntries) {
        LedgerQueryEngine.computeSummary(filteredEntries)
    }

    val isConfigured = ledgerGasWebAppUrl.isNotBlank()

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 1. Prompt if Spreadsheet GAS URL is not configured
        if (!isConfigured) {
            item {
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.75f)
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
                                text = "スプレッドシート連携 URL が未設定です",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "設定タブで「スプレッドシート連携用 GAS Webアプリ URL」を登録すると、「家計簿データ」シートの閲覧・集計・編集・手動追加が使えます。",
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

        // 2. Period switcher + Summary + Manual sync + Add button
        item {
            LedgerSummaryHeaderCard(
                selectedMonth = selectedMonth,
                isAllPeriods = isAllPeriods,
                totalAmount = summary.totalAmount,
                itemCount = summary.itemCount,
                receiptCount = summary.receiptCount,
                lastSyncedAtMillis = lastSyncedAtMillis,
                isSyncing = isSyncing,
                isConfigured = isConfigured,
                onPrevMonth = {
                    isAllPeriods = false
                    selectedMonth = selectedMonth.minusMonths(1)
                },
                onNextMonth = {
                    isAllPeriods = false
                    selectedMonth = selectedMonth.plusMonths(1)
                },
                onToggleAllPeriods = { isAllPeriods = !isAllPeriods },
                onRefreshClick = onRefreshClick
            )
        }

        // 3. Error banner if sync/save failed
        if (!errorMessage.isNullOrBlank()) {
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color(0xFFFEF2F2))
                        .border(1.dp, Color(0xFFEF4444), RoundedCornerShape(14.dp))
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ErrorOutline,
                        contentDescription = null,
                        tint = Color(0xFF991B1B),
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = errorMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFF991B1B)
                    )
                }
            }
        }

        // 4. Quick Add + View Mode Switcher
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    onClick = { showAddDialog = true },
                    enabled = isConfigured && !isSaving,
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "手動で1件追加",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                LedgerViewModeToggle(
                    selectedMode = viewMode,
                    onModeSelected = { viewMode = it }
                )
            }
        }

        // 5. Keyword Search Bar
        item {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("店名・品目名・メモで検索") },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = null
                    )
                },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { searchQuery = "" }) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "検索クリア"
                            )
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            )
        }

        // 6. Tag Filter Chips ("すべて" + unique tags)
        item {
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                item(key = "__all__") {
                    FilterChip(
                        selected = selectedTag == null,
                        onClick = { selectedTag = null },
                        label = { Text("すべて") }
                    )
                }
                items(availableTags, key = { it }) { tag ->
                    FilterChip(
                        selected = selectedTag == tag,
                        onClick = {
                            selectedTag = if (selectedTag == tag) null else tag
                        },
                        label = { Text(tag) }
                    )
                }
            }
        }

        // 7. Data List (Receipt Grouped or Flat Item List)
        if (filteredEntries.isEmpty()) {
            item {
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                    )
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ReceiptLong,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(28.dp)
                        )
                        Text(
                            text = when {
                                !isConfigured -> "設定画面でスプレッドシート連携 URL を登録してください"
                                entries.isEmpty() -> "データがありません。「更新」ボタンでスプレッドシートから読み込むか、手動で追加できます。"
                                else -> "条件に一致する家計簿データがありません（期間・タグ・検索条件を変更してください）"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        } else {
            when (viewMode) {
                LedgerViewMode.RECEIPT_GROUPED -> {
                    items(receiptGroups, key = { it.groupKey }) { group ->
                        LedgerReceiptGroupCard(
                            group = group,
                            onItemClick = { editingEntry = it }
                        )
                    }
                }

                LedgerViewMode.ITEM_LIST -> {
                    items(filteredEntries, key = { it.entryId }) { entry ->
                        LedgerFlatItemCard(
                            entry = entry,
                            onClick = { editingEntry = entry }
                        )
                    }
                }
            }
        }

        item { Spacer(modifier = Modifier.height(12.dp)) }
    }

    // Add Modal
    if (showAddDialog) {
        LedgerEntryEditorDialog(
            initialEntry = null,
            suggestedTags = availableTags,
            isSaving = isSaving,
            onDismiss = { if (!isSaving) showAddDialog = false },
            onSave = { draft ->
                onAddEntry(draft) {
                    showAddDialog = false
                }
            },
            onDelete = null
        )
    }

    // Edit / Delete Modal
    editingEntry?.let { target ->
        LedgerEntryEditorDialog(
            initialEntry = target,
            suggestedTags = availableTags,
            isSaving = isSaving,
            onDismiss = { if (!isSaving) editingEntry = null },
            onSave = { draft ->
                onUpdateEntry(draft) {
                    editingEntry = null
                }
            },
            onDelete = {
                onDeleteEntry(target.entryId) {
                    editingEntry = null
                }
            }
        )
    }
}

@Composable
private fun LedgerSummaryHeaderCard(
    selectedMonth: YearMonth,
    isAllPeriods: Boolean,
    totalAmount: Int,
    itemCount: Int,
    receiptCount: Int,
    lastSyncedAtMillis: Long?,
    isSyncing: Boolean,
    isConfigured: Boolean,
    onPrevMonth: () -> Unit,
    onNextMonth: () -> Unit,
    onToggleAllPeriods: () -> Unit,
    onRefreshClick: () -> Unit
) {
    val periodLabel = if (isAllPeriods) {
        "全期間"
    } else {
        "${selectedMonth.year}年${selectedMonth.monthValue}月"
    }

    val lastSyncLabel = remember(lastSyncedAtMillis) {
        if (lastSyncedAtMillis == null) {
            "最終同期: 未同期"
        } else {
            val formatted = Instant.ofEpochMilli(lastSyncedAtMillis)
                .atZone(ZoneId.systemDefault())
                .toLocalDateTime()
                .format(DateTimeFormatter.ofPattern("MM/dd HH:mm"))
            "最終同期: $formatted"
        }
    }

    Card(
        shape = RoundedCornerShape(24.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.linearGradient(
                        colors = listOf(Color(0xFFFFC145), Color(0xFFE8871E))
                    )
                )
                .padding(16.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                // Month navigation row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = onPrevMonth,
                            modifier = Modifier
                                .size(34.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color(0x38FFFFFF))
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ChevronLeft,
                                contentDescription = "前月",
                                tint = Color(0xFF451A03)
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = periodLabel,
                            color = Color(0xFF451A03),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.ExtraBold
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        IconButton(
                            onClick = onNextMonth,
                            modifier = Modifier
                                .size(34.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color(0x38FFFFFF))
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ChevronRight,
                                contentDescription = "次月",
                                tint = Color(0xFF451A03)
                            )
                        }
                    }

                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (isAllPeriods) Color(0xFF451A03) else Color(0xB3FFFFFF))
                            .clickable(onClick = onToggleAllPeriods)
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = if (isAllPeriods) "月別に戻す" else "全期間",
                            color = if (isAllPeriods) Color.White else Color(0xFF451A03),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                // Total spending & item count card
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(Color(0xEBFFFFFF))
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column {
                        Text(
                            text = if (isAllPeriods) "全期間の合計支出" else "${selectedMonth.monthValue}月の合計支出",
                            color = Color(0xFF78350F),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = formatYen(totalAmount),
                            color = Color(0xFF1C1917),
                            fontSize = 28.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }

                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            text = "${itemCount}品目",
                            color = Color(0xFF1C1917),
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "${receiptCount}レシート",
                            color = Color(0xFF78716C),
                            fontSize = 12.sp
                        )
                    }
                }

                // Sync timestamp & Manual Refresh button
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = lastSyncLabel,
                        color = Color(0xFF451A03),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium
                    )

                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0xEBFFFFFF))
                            .clickable(enabled = isConfigured && !isSyncing, onClick = onRefreshClick)
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (isSyncing) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(14.dp),
                                strokeWidth = 2.dp,
                                color = Color(0xFFD97706)
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = "更新",
                                tint = Color(0xFF451A03),
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = if (isSyncing) "同期中..." else "更新",
                            color = Color(0xFF451A03),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LedgerViewModeToggle(
    selectedMode: LedgerViewMode,
    onModeSelected: (LedgerViewMode) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        LedgerViewMode.entries.forEach { mode ->
            val selected = mode == selectedMode
            Row(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (selected) MaterialTheme.colorScheme.surface else Color.Transparent)
                    .clickable { onModeSelected(mode) }
                    .padding(vertical = 9.dp, horizontal = 8.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = if (mode == LedgerViewMode.RECEIPT_GROUPED) {
                        Icons.AutoMirrored.Rounded.ReceiptLong
                    } else {
                        Icons.AutoMirrored.Rounded.List
                    },
                    contentDescription = null,
                    tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(17.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = mode.labelJa,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                    color = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun LedgerReceiptGroupCard(
    group: LedgerReceiptGroup,
    onItemClick: (LedgerEntry) -> Unit
) {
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
            // Receipt Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = group.purchaseDate.ifBlank { "日付未設定" },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (group.mode.isNotBlank()) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(MaterialTheme.colorScheme.surfaceVariant)
                                    .padding(horizontal = 6.dp, vertical = 1.dp)
                            ) {
                                Text(
                                    text = group.mode,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontSize = 10.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                    Text(
                        text = group.storeName,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Spacer(modifier = Modifier.width(8.dp))

                Column(horizontalAlignment = Alignment.End) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(MaterialTheme.colorScheme.primaryContainer)
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = formatYen(group.totalAmount),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.ExtraBold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                    Text(
                        text = "${group.items.size}品目",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (group.tags.isNotEmpty()) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    group.tags.take(4).forEach { tag ->
                        LedgerTagChip(tag = tag)
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f))

            // Individual items inside receipt (each tappable for edit/delete)
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                group.items.forEach { item ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { onItemClick(item) }
                            .padding(horizontal = 6.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = item.itemName.ifBlank { "（品目名なし）" },
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                                if (item.tag.isNotBlank() && group.tags.size > 1) {
                                    LedgerTagChip(tag = item.tag)
                                }
                            }
                            if (item.memo.isNotBlank()) {
                                Text(
                                    text = item.memo,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        Spacer(modifier = Modifier.width(8.dp))

                        Text(
                            text = formatYen(item.amount),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Icon(
                            imageVector = Icons.Rounded.Edit,
                            contentDescription = "編集",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LedgerFlatItemCard(
    entry: LedgerEntry,
    onClick: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        modifier = Modifier.clickable(onClick = onClick)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = entry.itemName.ifBlank { "（品目名なし）" },
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = listOfNotNull(
                            entry.purchaseDate.takeIf { it.isNotBlank() },
                            entry.storeName.takeIf { it.isNotBlank() }
                        ).joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Spacer(modifier = Modifier.width(8.dp))

                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.colorScheme.primaryContainer)
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = formatYen(entry.amount),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.ExtraBold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (entry.tag.isNotBlank()) {
                    LedgerTagChip(tag = entry.tag)
                }
                if (entry.mode.isNotBlank()) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant)
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = entry.mode,
                            style = MaterialTheme.typography.labelSmall,
                            fontSize = 10.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                if (entry.memo.isNotBlank()) {
                    Text(
                        text = entry.memo,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

@Composable
private fun LedgerTagChip(tag: String) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(MaterialTheme.colorScheme.secondaryContainer)
            .padding(horizontal = 8.dp, vertical = 2.dp)
    ) {
        Text(
            text = tag,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSecondaryContainer,
            maxLines = 1
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LedgerEntryEditorDialog(
    initialEntry: LedgerEntry?,
    suggestedTags: List<String>,
    isSaving: Boolean,
    onDismiss: () -> Unit,
    onSave: (LedgerEntryDraft) -> Unit,
    onDelete: (() -> Unit)?
) {
    val isEditMode = initialEntry != null
    var purchaseDate by remember(initialEntry) {
        mutableStateOf(initialEntry?.purchaseDate?.ifBlank { LedgerEntry.todayDateString() } ?: LedgerEntry.todayDateString())
    }
    var storeName by remember(initialEntry) { mutableStateOf(initialEntry?.storeName.orEmpty()) }
    var itemName by remember(initialEntry) { mutableStateOf(initialEntry?.itemName.orEmpty()) }
    var amountText by remember(initialEntry) {
        mutableStateOf(if (initialEntry != null) initialEntry.amount.toString() else "")
    }
    var tag by remember(initialEntry) { mutableStateOf(initialEntry?.tag.orEmpty()) }
    var memo by remember(initialEntry) { mutableStateOf(initialEntry?.memo.orEmpty()) }
    var validationError by remember { mutableStateOf<String?>(null) }

    var showDeleteConfirm by remember { mutableStateOf(false) }
    var showDatePicker by remember { mutableStateOf(false) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 24.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = if (isEditMode) "明細を編集" else "手動で1件追加",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        if (initialEntry != null) {
                            Text(
                                text = "登録ID: ${initialEntry.entryId}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    IconButton(onClick = onDismiss, enabled = !isSaving) {
                        Icon(Icons.Rounded.Close, contentDescription = "閉じる")
                    }
                }

                // Purchase Date with DatePicker button
                OutlinedTextField(
                    value = purchaseDate,
                    onValueChange = {
                        purchaseDate = it
                        validationError = null
                    },
                    label = { Text("購入日 (YYYY-MM-DD)") },
                    placeholder = { Text("2026-12-27") },
                    singleLine = true,
                    trailingIcon = {
                        IconButton(onClick = { showDatePicker = true }) {
                            Icon(Icons.Rounded.CalendarMonth, contentDescription = "カレンダーから選択")
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = storeName,
                    onValueChange = { storeName = it },
                    label = { Text("店名") },
                    placeholder = { Text("例: 自販機 / セブン-イレブン") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = itemName,
                    onValueChange = {
                        itemName = it
                        validationError = null
                    },
                    label = { Text("品目名（必須）") },
                    placeholder = { Text("例: 缶コーヒー / おにぎり") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = amountText,
                    onValueChange = { input ->
                        // Allow digits and optional leading minus for refunds
                        val filtered = input.filterIndexed { idx, ch ->
                            ch.isDigit() || (idx == 0 && ch == '-')
                        }
                        amountText = filtered
                        validationError = null
                    },
                    label = { Text("金額（円・必須）") },
                    placeholder = { Text("例: 150") },
                    prefix = { Text("¥") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = tag,
                    onValueChange = { tag = it },
                    label = { Text("タグ") },
                    placeholder = { Text("例: 食費 / 日用品 / カフェ") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                if (suggestedTags.isNotEmpty()) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(suggestedTags.take(10), key = { it }) { candidate ->
                            FilterChip(
                                selected = tag.trim() == candidate,
                                onClick = { tag = candidate },
                                label = { Text(candidate, fontSize = 12.sp) }
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = memo,
                    onValueChange = { memo = it },
                    label = { Text("メモ") },
                    placeholder = { Text("任意のメモを入力") },
                    minLines = 2,
                    maxLines = 4,
                    modifier = Modifier.fillMaxWidth()
                )

                if (validationError != null) {
                    Text(
                        text = validationError.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFFB91C1C),
                        fontWeight = FontWeight.Medium
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (isEditMode && onDelete != null) {
                        OutlinedButton(
                            onClick = { showDeleteConfirm = true },
                            enabled = !isSaving,
                            colors = ButtonDefaults.outlinedButtonColors(
                                contentColor = Color(0xFFB91C1C)
                            ),
                            modifier = Modifier.height(48.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.DeleteOutline,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("削除", fontWeight = FontWeight.Bold)
                        }
                    }

                    Button(
                        onClick = {
                            val normalizedDate = LedgerEntry.normalizeDateString(purchaseDate)
                            val parsedAmount = amountText.trim().toIntOrNull()
                            when {
                                normalizedDate.isBlank() || LedgerEntry.parseYearMonthFromDate(normalizedDate) == null -> {
                                    validationError = "購入日は YYYY-MM-DD 形式で入力してください"
                                }
                                itemName.trim().isBlank() -> {
                                    validationError = "品目名を入力してください"
                                }
                                parsedAmount == null -> {
                                    validationError = "金額を数値で入力してください"
                                }
                                else -> {
                                    onSave(
                                        LedgerEntryDraft(
                                            entryId = initialEntry?.entryId,
                                            receiptId = initialEntry?.receiptId.orEmpty(),
                                            purchaseDate = normalizedDate,
                                            storeName = storeName.trim(),
                                            itemName = itemName.trim(),
                                            amount = parsedAmount,
                                            tag = tag.trim(),
                                            mode = initialEntry?.mode?.ifBlank { LedgerEntryDraft.DEFAULT_MANUAL_MODE }
                                                ?: LedgerEntryDraft.DEFAULT_MANUAL_MODE,
                                            memo = memo.trim(),
                                            registeredAt = initialEntry?.registeredAt.orEmpty()
                                        )
                                    )
                                }
                            }
                        },
                        enabled = !isSaving,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                    ) {
                        if (isSaving) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("反映中...", fontWeight = FontWeight.Bold)
                        } else {
                            Text(
                                text = if (isEditMode) "変更を保存" else "スプレッドシートへ追加",
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }
    }

    if (showDeleteConfirm && onDelete != null) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text("明細を削除しますか？", fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "「${initialEntry?.itemName.orEmpty()} (${formatYen(initialEntry?.amount ?: 0)})」をスプレッドシート「家計簿データ」から削除します。この操作は元に戻せません。"
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showDeleteConfirm = false
                        onDelete()
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color(0xFFB91C1C),
                        contentColor = Color.White
                    )
                ) {
                    Text("削除する", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) {
                    Text("キャンセル")
                }
            }
        )
    }

    if (showDatePicker) {
        val initialMillis = remember(purchaseDate) {
            runCatching {
                LocalDate.parse(LedgerEntry.normalizeDateString(purchaseDate))
                    .atStartOfDay(ZoneOffset.UTC)
                    .toInstant()
                    .toEpochMilli()
            }.getOrNull()
        }
        val datePickerState = rememberDatePickerState(initialSelectedDateMillis = initialMillis)
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        datePickerState.selectedDateMillis?.let { millis ->
                            val picked = Instant.ofEpochMilli(millis)
                                .atZone(ZoneOffset.UTC)
                                .toLocalDate()
                            purchaseDate = picked.toString()
                        }
                        showDatePicker = false
                    }
                ) {
                    Text("決定")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) {
                    Text("キャンセル")
                }
            }
        ) {
            DatePicker(state = datePickerState)
        }
    }
}

private fun formatYen(amount: Int): String {
    val nf = NumberFormat.getNumberInstance(Locale.JAPAN)
    return if (amount < 0) "-¥${nf.format(-amount)}" else "¥${nf.format(amount)}"
}
