package com.ishii.geminireceiptscanner.network

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GasLedgerClientTest {

    private val client = GasLedgerClient()

    @Test
    fun parseListResponse_parsesCanonicalCamelCaseEntries() {
        val raw = """
            {
              "status": "success",
              "sheetName": "家計簿データ",
              "entries": [
                {
                  "entryId": "N_001",
                  "receiptId": "REC_100",
                  "purchaseDate": "2026/12/25",
                  "storeName": "イオン",
                  "itemName": "牛乳",
                  "amount": 238,
                  "tag": "食費",
                  "mode": "Notion転記",
                  "memo": "特売",
                  "registeredAt": "2026-12-25 19:00:00"
                }
              ]
            }
        """.trimIndent()

        val result = client.parseListResponse(raw)
        assertTrue(result is GasLedgerListResult.Success)
        val entries = (result as GasLedgerListResult.Success).entries
        assertEquals(1, entries.size)
        assertEquals("N_001", entries[0].entryId)
        assertEquals("REC_100", entries[0].receiptId)
        assertEquals("2026-12-25", entries[0].purchaseDate)
        assertEquals("イオン", entries[0].storeName)
        assertEquals("牛乳", entries[0].itemName)
        assertEquals(238, entries[0].amount)
        assertEquals("食費", entries[0].tag)
    }

    @Test
    fun parseListResponse_parsesJapaneseHeaderKeysAndCurrencyStrings() {
        val raw = """
            {
              "status": "success",
              "data": [
                {
                  "登録ID": "M_002",
                  "レシートID": "MR_002",
                  "購入日": "2026-12-26",
                  "店名": "自販機",
                  "品目名": "水",
                  "金額": "¥130",
                  "タグ": "飲料",
                  "モード": "手動入力",
                  "メモ": "現金",
                  "登録日時": "2026-12-26 10:00:00"
                }
              ]
            }
        """.trimIndent()

        val result = client.parseListResponse(raw) as GasLedgerListResult.Success
        assertEquals(1, result.entries.size)
        assertEquals("M_002", result.entries[0].entryId)
        assertEquals(130, result.entries[0].amount)
        assertEquals("飲料", result.entries[0].tag)
    }

    @Test
    fun parseMutationResponse_handlesUpdateAndDeleteResponses() {
        val updateRaw = """
            {
              "status": "success",
              "message": "更新しました",
              "entry": {
                "entryId": "M_002",
                "receiptId": "MR_002",
                "purchaseDate": "2026-12-26",
                "storeName": "自販機",
                "itemName": "お茶",
                "amount": 150,
                "tag": "飲料",
                "mode": "手動入力",
                "memo": "修正済",
                "registeredAt": "2026-12-26 10:00:00"
              }
            }
        """.trimIndent()
        val updateResult = client.parseMutationResponse(updateRaw) as GasLedgerMutationResult.Success
        assertEquals("お茶", updateResult.entry?.itemName)
        assertEquals(150, updateResult.entry?.amount)

        val deleteRaw = """{"status": "success", "deletedEntryId": "M_002"}"""
        val deleteResult = client.parseMutationResponse(deleteRaw) as GasLedgerMutationResult.Success
        assertEquals("M_002", deleteResult.deletedEntryId)
    }

    @Test
    fun parseMutationResponse_returnsFailureOnErrorStatus() {
        val raw = """{"status": "error", "message": "指定された登録IDが見つかりませんでした"}"""
        val result = client.parseMutationResponse(raw)
        assertTrue(result is GasLedgerMutationResult.Failure)
        assertTrue((result as GasLedgerMutationResult.Failure).reason.contains("登録ID"))
    }
}
