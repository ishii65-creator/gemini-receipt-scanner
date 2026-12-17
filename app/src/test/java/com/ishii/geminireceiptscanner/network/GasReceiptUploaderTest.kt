package com.ishii.geminireceiptscanner.network

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GasReceiptUploaderTest {

    private val uploader = GasReceiptUploader()

    @Test
    fun parseGasResponse_extractsParsedFieldsWithNumericTotal() {
        val raw = """
            {
              "status": "success",
              "fileId": "1abcDEF",
              "parsed": {
                "title": "セブン-イレブン 渋谷店",
                "total": 1280,
                "category": "食費",
                "summary": "おにぎり2個、緑茶、サンドイッチを購入"
              }
            }
        """.trimIndent()

        val result = uploader.parseGasResponse(raw)
        assertTrue(result is GasUploadResult.Success)
        val success = result as GasUploadResult.Success
        assertNotNull(success.parsed)
        assertEquals("セブン-イレブン 渋谷店", success.parsed?.title)
        assertEquals("¥1,280", success.parsed?.total)
        assertEquals("食費", success.parsed?.category)
        assertEquals("おにぎり2個、緑茶、サンドイッチを購入", success.parsed?.summary)
    }

    @Test
    fun parseGasResponse_preservesFormattedCurrencyString() {
        val raw = """
            {
              "status": "success",
              "parsed": {
                "title": "スターバックス",
                "total": "¥650",
                "category": "カフェ",
                "summary": "ラテ トール"
              }
            }
        """.trimIndent()

        val result = uploader.parseGasResponse(raw) as GasUploadResult.Success
        assertEquals("スターバックス", result.parsed?.title)
        assertEquals("¥650", result.parsed?.total)
        assertEquals("カフェ", result.parsed?.category)
    }

    @Test
    fun parseGasResponse_handlesMissingParsedGracefully() {
        val raw = """{"status": "success", "fileId": "abc"}"""
        val result = uploader.parseGasResponse(raw)
        assertTrue(result is GasUploadResult.Success)
        assertNull((result as GasUploadResult.Success).parsed)
    }

    @Test
    fun parseGasResponse_handlesErrorStatus() {
        val raw = """{"status": "error", "message": "Drive folder not found"}"""
        val result = uploader.parseGasResponse(raw)
        assertTrue(result is GasUploadResult.Failure)
        assertEquals("Drive folder not found", (result as GasUploadResult.Failure).reason)
    }
}
