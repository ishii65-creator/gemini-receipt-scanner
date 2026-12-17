package com.ishii.geminireceiptscanner.network

import android.util.Log
import com.ishii.geminireceiptscanner.model.ParsedReceiptInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.text.NumberFormat
import java.util.Locale
import java.util.concurrent.TimeUnit

sealed class GasUploadResult {
    data class Success(
        val message: String = "アップロード完了",
        val parsed: ParsedReceiptInfo? = null
    ) : GasUploadResult()

    data class Failure(val reason: String) : GasUploadResult()
}

/**
 * Uploads compressed Base64 receipt images to a Google Apps Script (GAS) Web App via HTTP POST.
 * Explicitly enables followRedirects(true) and followSslRedirects(true) for GAS 302 responses.
 * Parses optional `parsed` metadata (title / total / category / summary) returned by GAS
 * after Drive upload, Gemini AI receipt reading, and Notion registration.
 */
class GasReceiptUploader {

    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .writeTimeout(45, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    suspend fun upload(
        gasWebAppUrl: String,
        fileName: String,
        mimeType: String,
        imageBase64: String,
        folderId: String
    ): GasUploadResult = withContext(Dispatchers.IO) {
        val cleanUrl = gasWebAppUrl.trim()
        if (cleanUrl.isBlank()) {
            return@withContext GasUploadResult.Failure("設定画面で GAS Webアプリ URL を登録してください")
        }
        if (!cleanUrl.startsWith("https://") && !cleanUrl.startsWith("http://")) {
            return@withContext GasUploadResult.Failure("GAS URL は https:// から入力してください")
        }

        val payload = JSONObject().apply {
            put("fileName", fileName)
            put("mimeType", mimeType)
            put("imageBase64", imageBase64)
            put("folderId", folderId.trim())
        }

        val request = Request.Builder()
            .url(cleanUrl)
            .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
            .addHeader("Accept", "application/json, text/plain, */*")
            .build()

        try {
            client.newCall(request).execute().use { response ->
                val rawBody = response.body?.string().orEmpty().trim()
                if (!response.isSuccessful) {
                    Log.w(TAG, "GAS upload HTTP ${response.code}: ${rawBody.take(120)}")
                    return@withContext GasUploadResult.Failure("サーバーエラー (HTTP ${response.code})")
                }
                if (rawBody.startsWith("<!DOCTYPE", ignoreCase = true) ||
                    rawBody.startsWith("<html", ignoreCase = true)
                ) {
                    Log.w(TAG, "GAS returned HTML page instead of JSON")
                    return@withContext GasUploadResult.Failure("GASの公開設定（全員アクセス可）を確認してください")
                }

                parseGasResponse(rawBody)
            }
        } catch (e: Exception) {
            Log.w(TAG, "GAS upload exception", e)
            GasUploadResult.Failure("通信エラー: ${e.localizedMessage?.take(60) ?: "接続できませんでした"}")
        }
    }

    internal fun parseGasResponse(rawBody: String): GasUploadResult {
        val root = runCatching {
            val start = rawBody.indexOf('{')
            val end = rawBody.lastIndexOf('}')
            if (start >= 0 && end > start) {
                JSONObject(rawBody.substring(start, end + 1))
            } else {
                null
            }
        }.getOrNull()

        if (root == null) {
            return GasUploadResult.Failure("GASからの応答JSONを解析できませんでした")
        }

        val status = optCleanString(root, "status")
        return if (status.equals("success", ignoreCase = true)) {
            val msg = optCleanString(root, "message").ifBlank { "Googleドライブへ保存＆Notion登録しました" }
            val parsedInfo = extractParsedInfo(root.optJSONObject("parsed"))
            GasUploadResult.Success(message = msg, parsed = parsedInfo)
        } else {
            val err = optCleanString(root, "message")
                .ifBlank { optCleanString(root, "error") }
                .ifBlank { "アップロード失敗 (status=${status.ifBlank { "unknown" }})" }
            GasUploadResult.Failure(err)
        }
    }

    private fun extractParsedInfo(parsedObj: JSONObject?): ParsedReceiptInfo? {
        if (parsedObj == null) return null

        val title = optCleanString(parsedObj, "title")
            .ifBlank { optCleanString(parsedObj, "store") }
            .ifBlank { optCleanString(parsedObj, "storeName") }
        val total = extractFormattedTotal(parsedObj, "total")
            .ifBlank { extractFormattedTotal(parsedObj, "amount") }
        val category = optCleanString(parsedObj, "category")
        val summary = optCleanString(parsedObj, "summary")
            .ifBlank { optCleanString(parsedObj, "memo") }

        val info = ParsedReceiptInfo(
            title = title,
            total = total,
            category = category,
            summary = summary
        )
        return if (info.hasDisplayData) info else null
    }

    private fun extractFormattedTotal(obj: JSONObject, key: String): String {
        if (obj.isNull(key)) return ""
        val raw = obj.opt(key) ?: return ""
        return when (raw) {
            is Number -> formatYenNumber(raw.toDouble())
            else -> {
                val text = raw.toString().trim()
                if (text.isBlank() || text.equals("null", ignoreCase = true)) {
                    ""
                } else {
                    val digitsOnly = text.replace(",", "").replace(" ", "")
                    val numeric = digitsOnly.toDoubleOrNull()
                    if (numeric != null && !text.contains("¥") && !text.contains("円") && !text.contains("$")) {
                        formatYenNumber(numeric)
                    } else {
                        text
                    }
                }
            }
        }
    }

    private fun formatYenNumber(value: Double): String {
        val nf = NumberFormat.getNumberInstance(Locale.JAPAN)
        return if (value % 1.0 == 0.0) {
            "¥${nf.format(value.toLong())}"
        } else {
            "¥${nf.format(value)}"
        }
    }

    private fun optCleanString(obj: JSONObject, key: String): String {
        if (obj.isNull(key)) return ""
        val value = obj.optString(key, "").trim()
        return if (value.equals("null", ignoreCase = true)) "" else value
    }

    companion object {
        private const val TAG = "GasReceiptUploader"
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
    }
}
