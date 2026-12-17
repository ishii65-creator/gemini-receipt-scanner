package com.ishii.geminireceiptscanner.network

import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.TimeUnit

sealed class GasUploadResult {
    data class Success(val message: String = "アップロード完了") : GasUploadResult()
    data class Failure(val reason: String) : GasUploadResult()
}

/**
 * Uploads compressed Base64 receipt images to a Google Apps Script (GAS) Web App via HTTP POST.
 * Explicitly enables followRedirects(true) and followSslRedirects(true) for GAS 302 responses.
 */
class GasReceiptUploader {

    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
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

    private fun parseGasResponse(rawBody: String): GasUploadResult {
        val parsed = runCatching {
            val start = rawBody.indexOf('{')
            val end = rawBody.lastIndexOf('}')
            if (start >= 0 && end > start) {
                JSONObject(rawBody.substring(start, end + 1))
            } else {
                null
            }
        }.getOrNull()

        if (parsed == null) {
            return GasUploadResult.Failure("GASからの応答JSONを解析できませんでした")
        }

        val status = parsed.optString("status").trim()
        return if (status.equals("success", ignoreCase = true)) {
            val msg = parsed.optString("message").trim().ifBlank { "Googleドライブへ保存しました" }
            GasUploadResult.Success(msg)
        } else {
            val err = parsed.optString("message").trim()
                .ifBlank { parsed.optString("error").trim() }
                .ifBlank { "アップロード失敗 (status=${status.ifBlank { "unknown" }})" }
            GasUploadResult.Failure(err)
        }
    }

    companion object {
        private const val TAG = "GasReceiptUploader"
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
    }
}
