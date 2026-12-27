package com.ishii.geminireceiptscanner.network

import android.util.Log
import com.ishii.geminireceiptscanner.model.LedgerEntry
import com.ishii.geminireceiptscanner.model.LedgerEntryDraft
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

sealed class GasLedgerListResult {
    data class Success(val entries: List<LedgerEntry>) : GasLedgerListResult()
    data class Failure(val reason: String) : GasLedgerListResult()
}

sealed class GasLedgerMutationResult {
    data class Success(
        val entry: LedgerEntry? = null,
        val deletedEntryId: String? = null,
        val message: String = "更新しました"
    ) : GasLedgerMutationResult()

    data class Failure(val reason: String) : GasLedgerMutationResult()
}

/**
 * Communicates with the Google Sheets "家計簿データ" GAS Web App (doGet / doPost).
 * Supports listing all entries, adding a manual entry, updating by 登録ID, and deleting by 登録ID.
 */
class GasLedgerClient {

    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    suspend fun fetchEntries(ledgerGasUrl: String): GasLedgerListResult = withContext(Dispatchers.IO) {
        val cleanUrl = validateUrl(ledgerGasUrl)
            ?: return@withContext GasLedgerListResult.Failure("設定画面でスプレッドシート連携用 GAS Webアプリ URL を登録してください")

        val separator = if (cleanUrl.contains("?")) "&" else "?"
        val requestUrl = "${cleanUrl}${separator}action=list&_ts=${System.currentTimeMillis()}"

        val request = Request.Builder()
            .url(requestUrl)
            .get()
            .addHeader("Accept", "application/json, text/plain, */*")
            .build()

        try {
            client.newCall(request).execute().use { response ->
                val rawBody = response.body?.string().orEmpty().trim()
                if (!response.isSuccessful) {
                    Log.w(TAG, "Ledger GET HTTP ${response.code}: ${rawBody.take(120)}")
                    return@withContext GasLedgerListResult.Failure("サーバーエラー (HTTP ${response.code})")
                }
                if (isHtmlResponse(rawBody)) {
                    return@withContext GasLedgerListResult.Failure("GASの公開設定（全員アクセス可）を確認してください")
                }
                parseListResponse(rawBody)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Ledger GET exception", e)
            GasLedgerListResult.Failure("通信エラー: ${e.localizedMessage?.take(60) ?: "接続できませんでした"}")
        }
    }

    suspend fun addEntry(
        ledgerGasUrl: String,
        draft: LedgerEntryDraft
    ): GasLedgerMutationResult = postAction(
        ledgerGasUrl = ledgerGasUrl,
        payload = JSONObject().apply {
            put("action", "add")
            put("purchaseDate", LedgerEntry.normalizeDateString(draft.purchaseDate))
            put("storeName", draft.storeName.trim())
            put("itemName", draft.itemName.trim())
            put("amount", draft.amount)
            put("tag", draft.tag.trim())
            put("mode", draft.mode.trim().ifBlank { LedgerEntryDraft.DEFAULT_MANUAL_MODE })
            put("memo", draft.memo.trim())
        }
    )

    suspend fun updateEntry(
        ledgerGasUrl: String,
        draft: LedgerEntryDraft
    ): GasLedgerMutationResult {
        val id = draft.entryId?.trim().orEmpty()
        if (id.isBlank()) {
            return GasLedgerMutationResult.Failure("登録IDが不明なため更新できません")
        }
        return postAction(
            ledgerGasUrl = ledgerGasUrl,
            payload = JSONObject().apply {
                put("action", "update")
                put("entryId", id)
                put("receiptId", draft.receiptId.trim())
                put("purchaseDate", LedgerEntry.normalizeDateString(draft.purchaseDate))
                put("storeName", draft.storeName.trim())
                put("itemName", draft.itemName.trim())
                put("amount", draft.amount)
                put("tag", draft.tag.trim())
                put("mode", draft.mode.trim())
                put("memo", draft.memo.trim())
            }
        )
    }

    suspend fun deleteEntry(
        ledgerGasUrl: String,
        entryId: String
    ): GasLedgerMutationResult {
        val cleanId = entryId.trim()
        if (cleanId.isBlank()) {
            return GasLedgerMutationResult.Failure("登録IDが不明なため削除できません")
        }
        return postAction(
            ledgerGasUrl = ledgerGasUrl,
            payload = JSONObject().apply {
                put("action", "delete")
                put("entryId", cleanId)
            }
        )
    }

    private suspend fun postAction(
        ledgerGasUrl: String,
        payload: JSONObject
    ): GasLedgerMutationResult = withContext(Dispatchers.IO) {
        val cleanUrl = validateUrl(ledgerGasUrl)
            ?: return@withContext GasLedgerMutationResult.Failure("設定画面でスプレッドシート連携用 GAS Webアプリ URL を登録してください")

        val request = Request.Builder()
            .url(cleanUrl)
            .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
            .addHeader("Accept", "application/json, text/plain, */*")
            .build()

        try {
            client.newCall(request).execute().use { response ->
                val rawBody = response.body?.string().orEmpty().trim()
                if (!response.isSuccessful) {
                    Log.w(TAG, "Ledger POST HTTP ${response.code}: ${rawBody.take(120)}")
                    return@withContext GasLedgerMutationResult.Failure("サーバーエラー (HTTP ${response.code})")
                }
                if (isHtmlResponse(rawBody)) {
                    return@withContext GasLedgerMutationResult.Failure("GASの公開設定（全員アクセス可）を確認してください")
                }
                parseMutationResponse(rawBody)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Ledger POST exception", e)
            GasLedgerMutationResult.Failure("通信エラー: ${e.localizedMessage?.take(60) ?: "接続できませんでした"}")
        }
    }

    internal fun parseListResponse(rawBody: String): GasLedgerListResult {
        val trimmed = rawBody.trim()
        // Support bare JSON array responses as well as standard { status, entries } objects
        if (trimmed.startsWith("[")) {
            val arr = runCatching { JSONArray(trimmed) }.getOrNull()
                ?: return GasLedgerListResult.Failure("スプレッドシート応答配列を解析できませんでした")
            return GasLedgerListResult.Success(parseEntryArray(arr))
        }

        val root = extractJsonObject(trimmed)
            ?: return GasLedgerListResult.Failure("スプレッドシートからの応答JSONを解析できませんでした")

        val status = optCleanString(root, "status")
        if (status.isNotBlank() && !status.equals("success", ignoreCase = true) && !status.equals("ok", ignoreCase = true)) {
            val err = optCleanString(root, "message")
                .ifBlank { optCleanString(root, "error") }
                .ifBlank { "データ取得に失敗しました (status=$status)" }
            return GasLedgerListResult.Failure(err)
        }

        val arr = root.optJSONArray("entries")
            ?: root.optJSONArray("data")
            ?: root.optJSONArray("rows")
            ?: root.optJSONArray("items")
            ?: return if (status.equals("success", ignoreCase = true)) {
                GasLedgerListResult.Success(emptyList())
            } else {
                GasLedgerListResult.Failure("家計簿データ配列（entries）が見つかりませんでした")
            }

        return GasLedgerListResult.Success(parseEntryArray(arr))
    }

    internal fun parseMutationResponse(rawBody: String): GasLedgerMutationResult {
        val root = extractJsonObject(rawBody)
            ?: return GasLedgerMutationResult.Failure("GASからの応答JSONを解析できませんでした")

        val status = optCleanString(root, "status")
        return if (status.equals("success", ignoreCase = true) || status.equals("ok", ignoreCase = true)) {
            val entryObj = root.optJSONObject("entry") ?: root.optJSONObject("data")
            val entry = entryObj?.let { parseEntryObject(it) }
            val deletedId = optCleanString(root, "deletedEntryId")
                .ifBlank { optCleanString(root, "entryId") }
                .ifBlank { null }
            val msg = optCleanString(root, "message").ifBlank { "スプレッドシートへ反映しました" }
            GasLedgerMutationResult.Success(
                entry = entry,
                deletedEntryId = deletedId,
                message = msg
            )
        } else {
            val err = optCleanString(root, "message")
                .ifBlank { optCleanString(root, "error") }
                .ifBlank { "スプレッドシート更新に失敗しました (status=${status.ifBlank { "unknown" }})" }
            GasLedgerMutationResult.Failure(err)
        }
    }

    private fun parseEntryArray(array: JSONArray): List<LedgerEntry> {
        val list = mutableListOf<LedgerEntry>()
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            val parsed = parseEntryObject(obj) ?: continue
            list.add(parsed)
        }
        return list
    }

    private fun parseEntryObject(obj: JSONObject): LedgerEntry? {
        val entryId = optFirstString(obj, "entryId", "id", "登録ID", "entry_id")
        val receiptId = optFirstString(obj, "receiptId", "レシートID", "receipt_id")
        val rawDate = optFirstString(obj, "purchaseDate", "date", "購入日", "purchase_date")
        val storeName = optFirstString(obj, "storeName", "store", "店名", "store_name")
        val itemName = optFirstString(obj, "itemName", "item", "品目名", "品目", "item_name")
        val amount = optAmountInt(obj, "amount", "金額", "price")
        val tag = optFirstString(obj, "tag", "category", "タグ", "カテゴリ")
        val mode = optFirstString(obj, "mode", "モード")
        val memo = optFirstString(obj, "memo", "note", "メモ")
        val registeredAt = optFirstString(obj, "registeredAt", "createdAt", "登録日時", "registered_at")

        // Skip completely empty rows
        if (entryId.isBlank() && storeName.isBlank() && itemName.isBlank() && amount == 0) {
            return null
        }

        val effectiveId = entryId.ifBlank {
            "row_${rawDate}_${storeName}_${itemName}_${amount}_${registeredAt}".hashCode().toString()
        }

        return LedgerEntry(
            entryId = effectiveId,
            receiptId = receiptId,
            purchaseDate = LedgerEntry.normalizeDateString(rawDate),
            storeName = storeName,
            itemName = itemName,
            amount = amount,
            tag = tag,
            mode = mode,
            memo = memo,
            registeredAt = registeredAt
        )
    }

    private fun validateUrl(raw: String): String? {
        val clean = raw.trim()
        if (clean.isBlank()) return null
        if (!clean.startsWith("https://") && !clean.startsWith("http://")) return null
        return clean
    }

    private fun isHtmlResponse(rawBody: String): Boolean {
        return rawBody.startsWith("<!DOCTYPE", ignoreCase = true) ||
            rawBody.startsWith("<html", ignoreCase = true)
    }

    private fun extractJsonObject(rawBody: String): JSONObject? {
        return runCatching {
            val start = rawBody.indexOf('{')
            val end = rawBody.lastIndexOf('}')
            if (start >= 0 && end > start) {
                JSONObject(rawBody.substring(start, end + 1))
            } else {
                null
            }
        }.getOrNull()
    }

    private fun optFirstString(obj: JSONObject, vararg keys: String): String {
        for (key in keys) {
            val value = optCleanString(obj, key)
            if (value.isNotBlank()) return value
        }
        return ""
    }

    private fun optCleanString(obj: JSONObject, key: String): String {
        if (!obj.has(key) || obj.isNull(key)) return ""
        val value = obj.optString(key, "").trim()
        return if (value.equals("null", ignoreCase = true)) "" else value
    }

    private fun optAmountInt(obj: JSONObject, vararg keys: String): Int {
        for (key in keys) {
            if (!obj.has(key) || obj.isNull(key)) continue
            val raw = obj.opt(key) ?: continue
            when (raw) {
                is Number -> return raw.toInt()
                else -> {
                    val cleaned = raw.toString()
                        .replace("¥", "")
                        .replace("￥", "")
                        .replace("円", "")
                        .replace(",", "")
                        .trim()
                    cleaned.toDoubleOrNull()?.let { return it.toInt() }
                }
            }
        }
        return 0
    }

    companion object {
        private const val TAG = "GasLedgerClient"
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
    }
}
