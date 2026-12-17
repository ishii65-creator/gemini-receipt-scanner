package com.ishii.geminireceiptscanner.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import android.util.Base64
import androidx.exifinterface.media.ExifInterface
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.max
import kotlin.math.roundToInt

data class CompressedReceiptFile(
    val file: File,
    val fileName: String,
    val sizeKb: Int
)

/**
 * Handles all receipt temporary files strictly inside app-private cacheDir.
 * Never writes to DCIM, Pictures, or MediaStore.
 */
class ReceiptImageProcessor(context: Context) {

    private val appContext = context.applicationContext

    private val captureDir: File
        get() = File(appContext.cacheDir, "receipt_capture").apply { mkdirs() }

    private val queueDir: File
        get() = File(appContext.cacheDir, "receipt_queue").apply { mkdirs() }

    fun createTempCaptureFile(): File {
        val stamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss_SSS"))
        return File(captureDir, "raw_$stamp.jpg")
    }

    fun deleteFileQuietly(file: File?) {
        if (file == null) return
        runCatching {
            if (file.exists()) {
                file.delete()
            }
        }
    }

    fun cleanupOrphanedCaptures() {
        runCatching {
            captureDir.listFiles()?.forEach { it.delete() }
        }
    }

    suspend fun compressCapturedFile(
        rawCaptureFile: File,
        prefix: String
    ): CompressedReceiptFile = withContext(Dispatchers.IO) {
        val fileName = buildReceiptFileName(prefix)
        val outFile = File(queueDir, fileName)
        try {
            val orientation = readExifOrientation(rawCaptureFile)
            val bitmap = decodeSampledBitmapFromFile(rawCaptureFile, MAX_LONG_EDGE_PX)
                ?: throw IllegalStateException("撮影した画像の読み込みに失敗しました")
            writeCompressedJpeg(bitmap, orientation, outFile)
            val kb = max(1, (outFile.length() / 1024L).toInt())
            CompressedReceiptFile(file = outFile, fileName = fileName, sizeKb = kb)
        } finally {
            // Always delete raw high-res capture immediately once compressed
            deleteFileQuietly(rawCaptureFile)
        }
    }

    suspend fun compressGalleryUri(
        uri: Uri,
        prefix: String,
        sequenceIndex: Int? = null
    ): CompressedReceiptFile = withContext(Dispatchers.IO) {
        val fileName = buildReceiptFileName(prefix, sequenceIndex)
        val tempCopy = createTempCaptureFile()
        val outFile = File(queueDir, fileName)
        try {
            appContext.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(tempCopy).use { output ->
                    input.copyTo(output)
                }
            } ?: throw IllegalStateException("選択した画像を開けませんでした")

            val orientation = readExifOrientation(tempCopy)
            val bitmap = decodeSampledBitmapFromFile(tempCopy, MAX_LONG_EDGE_PX)
                ?: throw IllegalStateException("画像のデコードに失敗しました")
            writeCompressedJpeg(bitmap, orientation, outFile)
            val kb = max(1, (outFile.length() / 1024L).toInt())
            CompressedReceiptFile(file = outFile, fileName = fileName, sizeKb = kb)
        } finally {
            deleteFileQuietly(tempCopy)
        }
    }

    suspend fun encodeToBase64(file: File): String = withContext(Dispatchers.IO) {
        val bytes = file.readBytes()
        Base64.encodeToString(bytes, Base64.NO_WRAP)
    }

    suspend fun decodePreviewBitmap(file: File, maxEdge: Int = 1280): Bitmap? =
        withContext(Dispatchers.IO) {
            if (!file.exists()) return@withContext null
            val orientation = readExifOrientation(file)
            val decoded = decodeSampledBitmapFromFile(file, maxEdge) ?: return@withContext null
            applyOrientationAndScale(decoded, orientation, maxEdge)
        }

    private fun buildReceiptFileName(prefix: String, sequenceIndex: Int? = null): String {
        val stamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss"))
        return buildUniqueReceiptFileName(
            prefix = prefix,
            timestamp = stamp,
            sequenceIndex = sequenceIndex,
            exists = { candidate -> File(queueDir, candidate).exists() }
        )
    }

    private fun readExifOrientation(file: File): Int {
        return runCatching {
            ExifInterface(file.absolutePath).getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL
            )
        }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)
    }

    private fun decodeSampledBitmapFromFile(file: File, maxEdge: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        val rawW = bounds.outWidth
        val rawH = bounds.outHeight
        if (rawW <= 0 || rawH <= 0) return null

        var inSampleSize = 1
        val longEdge = max(rawW, rawH)
        while ((longEdge / inSampleSize) > maxEdge * 2) {
            inSampleSize *= 2
        }

        val decodeOpts = BitmapFactory.Options().apply {
            this.inSampleSize = inSampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        return BitmapFactory.decodeFile(file.absolutePath, decodeOpts)
    }

    private fun writeCompressedJpeg(source: Bitmap, orientation: Int, target: File) {
        val processed = applyOrientationAndScale(source, orientation, MAX_LONG_EDGE_PX)
        try {
            FileOutputStream(target).use { out ->
                processed.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out)
                out.flush()
            }
        } finally {
            if (processed !== source) {
                source.recycle()
            }
            processed.recycle()
        }
    }

    private fun applyOrientationAndScale(source: Bitmap, orientation: Int, maxEdge: Int): Bitmap {
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.postRotate(90f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.postRotate(270f)
                matrix.postScale(-1f, 1f)
            }
        }

        val longEdge = max(source.width, source.height)
        if (longEdge > maxEdge) {
            val scale = maxEdge.toFloat() / longEdge.toFloat()
            matrix.postScale(scale, scale)
        }

        return if (!matrix.isIdentity) {
            val transformed = Bitmap.createBitmap(
                source,
                0,
                0,
                source.width,
                source.height,
                matrix,
                true
            )
            // Ensure dimensions stay <= maxEdge after rotation
            val tLong = max(transformed.width, transformed.height)
            if (tLong > maxEdge) {
                val ratio = maxEdge.toFloat() / tLong.toFloat()
                val nw = max(1, (transformed.width * ratio).roundToInt())
                val nh = max(1, (transformed.height * ratio).roundToInt())
                val resized = Bitmap.createScaledBitmap(transformed, nw, nh, true)
                if (resized !== transformed) transformed.recycle()
                resized
            } else {
                transformed
            }
        } else {
            source
        }
    }

    companion object {
        const val MAX_LONG_EDGE_PX = 1600
        const val JPEG_QUALITY = 80

        internal fun buildUniqueReceiptFileName(
            prefix: String,
            timestamp: String,
            sequenceIndex: Int? = null,
            exists: (String) -> Boolean = { false }
        ): String {
            val safePrefix = prefix.trim().replace(Regex("[^A-Za-z0-9_\\-]"), "").ifBlank { "receipt_" }
            val initial = if (sequenceIndex != null && sequenceIndex > 0) {
                "${safePrefix}${timestamp}_${String.format(Locale.US, "%02d", sequenceIndex)}.jpg"
            } else {
                "${safePrefix}${timestamp}.jpg"
            }
            if (!exists(initial)) return initial

            var suffix = (sequenceIndex ?: 0) + 1
            while (suffix < 1000) {
                val candidate = "${safePrefix}${timestamp}_${String.format(Locale.US, "%02d", suffix)}.jpg"
                if (!exists(candidate)) return candidate
                suffix++
            }
            return "${safePrefix}${timestamp}_${System.nanoTime()}.jpg"
        }
    }
}
