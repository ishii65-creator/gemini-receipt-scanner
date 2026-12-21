package com.ishii.geminireceiptscanner.data

import com.ishii.geminireceiptscanner.model.ParsedReceiptInfo
import com.ishii.geminireceiptscanner.model.ReceiptRecord
import com.ishii.geminireceiptscanner.model.ReceiptStats
import com.ishii.geminireceiptscanner.model.ReceiptStorePayload
import com.ishii.geminireceiptscanner.model.ScannerSettings
import com.ishii.geminireceiptscanner.model.UploadStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ScannerBackupSerializerTest {

    @Test
    fun encodeAndDecode_roundTripsSettingsTimestampsAndRecords() {
        val settings = ScannerSettings(
            gasWebAppUrl = "https://script.google.com/macros/s/AKfycb123/exec",
            driveFolderId = "folder_abc",
            filePrefix = "my_receipt_"
        )
        val timestamps = listOf(1734400000000L, 1734486400000L)
        val records = listOf(
            ReceiptRecord(
                id = "rec-1",
                fileName = "my_receipt_20261221_100000.jpg",
                createdAtMillis = 1734400000000L,
                uploadedAtMillis = 1734400005000L,
                status = UploadStatus.SUCCESS,
                fileSizeKb = 180,
                parsed = ParsedReceiptInfo(
                    title = "ローソン 新宿店",
                    total = "¥850",
                    category = "食費",
                    summary = "コーヒーとパン"
                )
            ),
            ReceiptRecord(
                id = "rec-orphan-pending",
                fileName = "my_receipt_pending.jpg",
                createdAtMillis = 1734486400000L,
                status = UploadStatus.PENDING_RETRY,
                cachedFilePath = "/nonexistent/cache/file.jpg",
                fileSizeKb = 95,
                errorMessage = "HTTP 503"
            )
        )
        val stats = ReceiptStats(todayCount = 1, thisMonthCount = 2, lastMonthCount = 0, totalCount = 2)

        val encoded = ScannerBackupSerializer.encode(
            settings = settings,
            payload = ReceiptStorePayload(successTimestamps = timestamps, records = records),
            stats = stats,
            exportedAtMillis = 1734500000000L
        )

        val decoded = ScannerBackupSerializer.decodeAndValidate(
            rawJson = encoded,
            cacheFileExists = { false }
        ).getOrThrow()

        assertEquals(settings, decoded.settings)
        assertEquals(timestamps, decoded.successTimestamps)
        // Orphaned pending record whose local cache file doesn't exist should be safely dropped
        assertEquals(1, decoded.records.size)
        assertEquals("ローソン 新宿店", decoded.records.first().parsed?.title)
        assertEquals("¥850", decoded.records.first().parsed?.total)
        assertNull(decoded.records.first().cachedFilePath)
    }

    @Test
    fun decodeAndValidate_rejectsCorruptedJsonSafely() {
        val result = ScannerBackupSerializer.decodeAndValidate("{invalid json...")
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()?.message.orEmpty().contains("JSON"))
    }

    @Test
    fun decodeAndValidate_rejectsEmptyFile() {
        val result = ScannerBackupSerializer.decodeAndValidate("   \n  ")
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()?.message.orEmpty().contains("空"))
    }

    @Test
    fun decodeAndValidate_rejectsUnrelatedJsonObject() {
        val result = ScannerBackupSerializer.decodeAndValidate("""{"hello": "world"}""")
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()?.message.orEmpty().contains("バックアップデータ"))
    }

    @Test
    fun decodeAndValidate_rejectsForeignAppId() {
        val foreign = """
            {
              "schemaVersion": 1,
              "appId": "com.example.otherapp",
              "settings": { "gasWebAppUrl": "https://example.com" }
            }
        """.trimIndent()
        val result = ScannerBackupSerializer.decodeAndValidate(foreign)
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()?.message.orEmpty().contains("別アプリ"))
    }
}
