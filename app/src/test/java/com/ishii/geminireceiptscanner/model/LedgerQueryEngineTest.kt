package com.ishii.geminireceiptscanner.model

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.YearMonth

class LedgerQueryEngineTest {

    private val sampleEntries = listOf(
        LedgerEntry(
            entryId = "E1",
            receiptId = "R1",
            purchaseDate = "2026-12-20",
            storeName = "セブン-イレブン 渋谷店",
            itemName = "おにぎり 鮭",
            amount = 180,
            tag = "食費",
            mode = "Notion転記",
            memo = "ランチ",
            registeredAt = "2026-12-20 12:30:00"
        ),
        LedgerEntry(
            entryId = "E2",
            receiptId = "R1",
            purchaseDate = "2026-12-20",
            storeName = "セブン-イレブン 渋谷店",
            itemName = "緑茶 500ml",
            amount = 150,
            tag = "食費",
            mode = "Notion転記",
            memo = "ランチ",
            registeredAt = "2026-12-20 12:30:00"
        ),
        LedgerEntry(
            entryId = "E3",
            receiptId = "",
            purchaseDate = "2026-12-22",
            storeName = "駅前自販機",
            itemName = "缶コーヒー",
            amount = 140,
            tag = "カフェ",
            mode = "手動入力",
            memo = "現金購入",
            registeredAt = "2026-12-22 08:15:00"
        ),
        LedgerEntry(
            entryId = "E4",
            receiptId = "R2",
            purchaseDate = "2026-11-15",
            storeName = "ドラッグストア",
            itemName = "洗剤",
            amount = 680,
            tag = "日用品",
            mode = "Notion転記",
            memo = "詰め替え用",
            registeredAt = "2026-11-15 18:00:00"
        )
    )

    @Test
    fun filterEntries_filtersByMonthAndComputesSummary() {
        val dec = LedgerQueryEngine.filterEntries(
            entries = sampleEntries,
            selectedMonth = YearMonth.of(2026, 12),
            isAllPeriods = false,
            selectedTag = null,
            searchQuery = ""
        )
        assertEquals(3, dec.size)
        val summary = LedgerQueryEngine.computeSummary(dec)
        assertEquals(470, summary.totalAmount)
        assertEquals(3, summary.itemCount)
        assertEquals(2, summary.receiptCount)
    }

    @Test
    fun filterEntries_supportsAllPeriodsTagAndKeywordAcrossStoreItemMemo() {
        val byMemo = LedgerQueryEngine.filterEntries(
            entries = sampleEntries,
            selectedMonth = YearMonth.of(2026, 12),
            isAllPeriods = true,
            selectedTag = null,
            searchQuery = "詰め替え"
        )
        assertEquals(1, byMemo.size)
        assertEquals("E4", byMemo.first().entryId)

        val byTag = LedgerQueryEngine.filterEntries(
            entries = sampleEntries,
            selectedMonth = YearMonth.of(2026, 12),
            isAllPeriods = false,
            selectedTag = "食費",
            searchQuery = "セブン"
        )
        assertEquals(2, byTag.size)
    }

    @Test
    fun groupByReceipt_groupsSameReceiptIdAndKeepsManualEntrySeparate() {
        val dec = LedgerQueryEngine.filterEntries(
            entries = sampleEntries,
            selectedMonth = YearMonth.of(2026, 12),
            isAllPeriods = false,
            selectedTag = null,
            searchQuery = ""
        )
        val groups = LedgerQueryEngine.groupByReceipt(dec)
        assertEquals(2, groups.size)
        // Sorted by purchase date descending: 2026-12-22 first, then 2026-12-20
        assertEquals("駅前自販機", groups[0].storeName)
        assertEquals(140, groups[0].totalAmount)
        assertEquals(1, groups[0].items.size)

        assertEquals("セブン-イレブン 渋谷店", groups[1].storeName)
        assertEquals(330, groups[1].totalAmount)
        assertEquals(2, groups[1].items.size)
    }

    @Test
    fun extractAvailableTags_ordersByFrequency() {
        val tags = LedgerQueryEngine.extractAvailableTags(sampleEntries)
        assertEquals("食費", tags.first())
        assertEquals(3, tags.size)
    }
}
