package com.ishii.geminireceiptscanner.model

import kotlinx.serialization.Serializable
import java.time.LocalDate
import java.time.YearMonth

/**
 * Single row from Google Sheets "家計簿データ":
 * 登録ID / レシートID / 購入日 / 店名 / 品目名 / 金額 / タグ / モード / メモ / 登録日時
 */
@Serializable
data class LedgerEntry(
    val entryId: String,
    val receiptId: String = "",
    val purchaseDate: String = "",
    val storeName: String = "",
    val itemName: String = "",
    val amount: Int = 0,
    val tag: String = "",
    val mode: String = "",
    val memo: String = "",
    val registeredAt: String = ""
) {
    /**
     * Normalized grouping key for "レシートまとめ表示".
     * Items sharing the same non-blank receiptId are grouped together;
     * otherwise each item forms its own group using entryId.
     */
    val groupKey: String
        get() = receiptId.trim().ifBlank { "entry:$entryId" }

    val parsedYearMonth: YearMonth?
        get() = parseYearMonthFromDate(purchaseDate)

    companion object {
        private val DATE_REGEX = Regex("""(\d{4})[-/](\d{1,2})(?:[-/](\d{1,2}))?""")

        fun normalizeDateString(raw: String): String {
            val trimmed = raw.trim()
            if (trimmed.isBlank()) return ""
            val match = DATE_REGEX.find(trimmed) ?: return trimmed
            val y = match.groupValues[1].toIntOrNull() ?: return trimmed
            val m = match.groupValues[2].toIntOrNull() ?: return trimmed
            val d = match.groupValues[3].toIntOrNull()
            return if (d != null && m in 1..12 && d in 1..31) {
                "%04d-%02d-%02d".format(y, m, d)
            } else if (m in 1..12) {
                "%04d-%02d".format(y, m)
            } else {
                trimmed
            }
        }

        fun parseYearMonthFromDate(raw: String): YearMonth? {
            val match = DATE_REGEX.find(raw.trim()) ?: return null
            val y = match.groupValues[1].toIntOrNull() ?: return null
            val m = match.groupValues[2].toIntOrNull() ?: return null
            if (m !in 1..12) return null
            return runCatching { YearMonth.of(y, m) }.getOrNull()
        }

        fun todayDateString(): String = LocalDate.now().toString()
    }
}

enum class LedgerViewMode(val labelJa: String) {
    RECEIPT_GROUPED("レシートまとめ"),
    ITEM_LIST("明細一覧")
}

data class LedgerReceiptGroup(
    val groupKey: String,
    val receiptId: String,
    val purchaseDate: String,
    val storeName: String,
    val mode: String,
    val totalAmount: Int,
    val tags: List<String>,
    val items: List<LedgerEntry>
)

data class LedgerPeriodSummary(
    val totalAmount: Int = 0,
    val itemCount: Int = 0,
    val receiptCount: Int = 0
)

@Serializable
data class LedgerCachePayload(
    val lastSyncedAtMillis: Long? = null,
    val entries: List<LedgerEntry> = emptyList()
)

data class LedgerEntryDraft(
    val entryId: String? = null,
    val receiptId: String = "",
    val purchaseDate: String,
    val storeName: String,
    val itemName: String,
    val amount: Int,
    val tag: String,
    val mode: String = DEFAULT_MANUAL_MODE,
    val memo: String = "",
    val registeredAt: String = ""
) {
    companion object {
        const val DEFAULT_MANUAL_MODE = "手動入力"
    }
}

/**
 * Pure filtering, tag extraction, summary computation, and receipt grouping logic for Ledger entries.
 */
object LedgerQueryEngine {

    fun extractAvailableTags(entries: List<LedgerEntry>): List<String> {
        val counts = linkedMapOf<String, Int>()
        for (entry in entries) {
            val tag = entry.tag.trim()
            if (tag.isNotBlank()) {
                counts[tag] = (counts[tag] ?: 0) + 1
            }
        }
        return counts.entries
            .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
            .map { it.key }
    }

    fun filterEntries(
        entries: List<LedgerEntry>,
        selectedMonth: YearMonth?,
        isAllPeriods: Boolean,
        selectedTag: String?,
        searchQuery: String
    ): List<LedgerEntry> {
        val tokens = searchQuery.trim()
            .lowercase()
            .split(Regex("""\s+"""))
            .filter { it.isNotBlank() }

        return entries
            .asSequence()
            .filter { entry ->
                if (isAllPeriods || selectedMonth == null) {
                    true
                } else {
                    entry.parsedYearMonth == selectedMonth
                }
            }
            .filter { entry ->
                if (selectedTag.isNullOrBlank()) {
                    true
                } else {
                    entry.tag.trim().equals(selectedTag.trim(), ignoreCase = true)
                }
            }
            .filter { entry ->
                if (tokens.isEmpty()) {
                    true
                } else {
                    val haystack = "${entry.storeName} ${entry.itemName} ${entry.memo}".lowercase()
                    tokens.all { token -> haystack.contains(token) }
                }
            }
            .sortedWith(
                compareByDescending<LedgerEntry> { LedgerEntry.normalizeDateString(it.purchaseDate) }
                    .thenByDescending { it.registeredAt }
                    .thenByDescending { it.entryId }
            )
            .toList()
    }

    fun groupByReceipt(filteredEntries: List<LedgerEntry>): List<LedgerReceiptGroup> {
        if (filteredEntries.isEmpty()) return emptyList()
        val grouped = linkedMapOf<String, MutableList<LedgerEntry>>()
        for (entry in filteredEntries) {
            grouped.getOrPut(entry.groupKey) { mutableListOf() }.add(entry)
        }
        return grouped.entries.map { (key, items) ->
            val first = items.first()
            val store = items.firstOrNull { it.storeName.isNotBlank() }?.storeName ?: "（店名なし）"
            val date = items.firstOrNull { it.purchaseDate.isNotBlank() }?.purchaseDate ?: ""
            val mode = items.firstOrNull { it.mode.isNotBlank() }?.mode ?: ""
            val tags = items.map { it.tag.trim() }.filter { it.isNotBlank() }.distinct()
            LedgerReceiptGroup(
                groupKey = key,
                receiptId = first.receiptId,
                purchaseDate = date,
                storeName = store,
                mode = mode,
                totalAmount = items.sumOf { it.amount },
                tags = tags,
                items = items
            )
        }.sortedWith(
            compareByDescending<LedgerReceiptGroup> { LedgerEntry.normalizeDateString(it.purchaseDate) }
                .thenByDescending { it.items.maxOfOrNull { item -> item.registeredAt }.orEmpty() }
        )
    }

    fun computeSummary(filteredEntries: List<LedgerEntry>): LedgerPeriodSummary {
        if (filteredEntries.isEmpty()) return LedgerPeriodSummary()
        val total = filteredEntries.sumOf { it.amount }
        val receiptCount = filteredEntries.map { it.groupKey }.distinct().size
        return LedgerPeriodSummary(
            totalAmount = total,
            itemCount = filteredEntries.size,
            receiptCount = receiptCount
        )
    }
}
