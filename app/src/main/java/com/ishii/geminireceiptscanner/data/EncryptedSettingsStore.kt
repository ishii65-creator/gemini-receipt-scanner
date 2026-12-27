package com.ishii.geminireceiptscanner.data

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.ishii.geminireceiptscanner.model.ScannerSettings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Encrypts and stores GAS Web App URL, optional Drive Folder ID, and filename prefix
 * using EncryptedSharedPreferences (AES256-GCM).
 */
class EncryptedSettingsStore(context: Context) {

    private val appContext = context.applicationContext
    private val prefs: SharedPreferences = createEncryptedPrefs(appContext)

    private val _settings = MutableStateFlow(loadSettings())
    val settings: StateFlow<ScannerSettings> = _settings.asStateFlow()

    fun current(): ScannerSettings = _settings.value

    fun save(updated: ScannerSettings): ScannerSettings {
        val normalized = ScannerSettings(
            gasWebAppUrl = updated.gasWebAppUrl.trim(),
            ledgerGasWebAppUrl = updated.ledgerGasWebAppUrl.trim(),
            driveFolderId = updated.driveFolderId.trim(),
            filePrefix = sanitizePrefix(updated.filePrefix)
        )
        prefs.edit()
            .putString(KEY_GAS_URL, normalized.gasWebAppUrl)
            .putString(KEY_LEDGER_GAS_URL, normalized.ledgerGasWebAppUrl)
            .putString(KEY_FOLDER_ID, normalized.driveFolderId)
            .putString(KEY_FILE_PREFIX, normalized.filePrefix)
            .apply()
        _settings.value = normalized
        return normalized
    }

    private fun loadSettings(): ScannerSettings {
        return ScannerSettings(
            gasWebAppUrl = prefs.getString(KEY_GAS_URL, "").orEmpty(),
            ledgerGasWebAppUrl = prefs.getString(KEY_LEDGER_GAS_URL, "").orEmpty(),
            driveFolderId = prefs.getString(KEY_FOLDER_ID, "").orEmpty(),
            filePrefix = sanitizePrefix(
                prefs.getString(KEY_FILE_PREFIX, ScannerSettings.DEFAULT_FILE_PREFIX).orEmpty()
            )
        )
    }

    private fun sanitizePrefix(raw: String): String {
        val cleaned = raw.trim().replace(Regex("[^A-Za-z0-9_\\-]"), "")
        return cleaned.ifBlank { ScannerSettings.DEFAULT_FILE_PREFIX }
    }

    private fun createEncryptedPrefs(context: Context): SharedPreferences {
        return try {
            buildEncryptedPrefs(context)
        } catch (e: Exception) {
            Log.w(TAG, "EncryptedSharedPreferences init failed, recreating keyset", e)
            runCatching { context.deleteSharedPreferences(PREFS_NAME) }
            try {
                buildEncryptedPrefs(context)
            } catch (fallbackEx: Exception) {
                Log.e(TAG, "Falling back to private SharedPreferences", fallbackEx)
                context.getSharedPreferences("${PREFS_NAME}_fallback", Context.MODE_PRIVATE)
            }
        }
    }

    private fun buildEncryptedPrefs(context: Context): SharedPreferences {
        val masterKey = MasterKey.Builder(context)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        return EncryptedSharedPreferences.create(
            context,
            PREFS_NAME,
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )
    }

    companion object {
        private const val TAG = "EncryptedSettingsStore"
        private const val PREFS_NAME = "gemini_receipt_scanner_secure_prefs"
        private const val KEY_GAS_URL = "gas_web_app_url"
        private const val KEY_LEDGER_GAS_URL = "ledger_gas_web_app_url"
        private const val KEY_FOLDER_ID = "drive_folder_id"
        private const val KEY_FILE_PREFIX = "file_prefix"
    }
}
