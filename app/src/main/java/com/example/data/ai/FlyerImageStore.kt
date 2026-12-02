package com.example.data.ai

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Manages saving original event flyers into app private storage and creating
 * resized ~1,600px JPEG copies for reading.
 */
class FlyerImageStore(private val context: Context) {

    private val flyersDir: File
        get() = File(context.filesDir, "flyers").apply { if (!exists()) mkdirs() }

    private val capturesDir: File
        get() = File(context.cacheDir, "captures").apply { if (!exists()) mkdirs() }

    fun createCameraCaptureFile(): File {
        return File(capturesDir, "capture_${System.currentTimeMillis()}.jpg")
    }

    /**
     * Copies an incoming content URI (from Photo Picker, Share sheet, or Camera)
     * into Datewise's private flyers directory and returns the local file path.
     */
    suspend fun saveOriginalFromUri(uri: Uri): String? = withContext(Dispatchers.IO) {
        runCatching {
            val destFile = File(flyersDir, "flyer_${System.currentTimeMillis()}.jpg")
            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(destFile).use { output ->
                    input.copyTo(output)
                }
            } ?: return@withContext null
            destFile.absolutePath
        }.getOrNull()
    }

    /**
     * Loads, rotates upright per EXIF metadata, resizes the flyer so its longest side
     * is at most [maxSidePx] (~1,600 px), and compresses it as JPEG bytes ready for reading.
     */
    suspend fun prepareResizedJpeg(
        flyerPath: String,
        maxSidePx: Int = 1600,
        quality: Int = 85,
    ): ByteArray? = withContext(Dispatchers.IO) {
        runCatching {
            val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(flyerPath, boundsOpts)
            val srcW = boundsOpts.outWidth
            val srcH = boundsOpts.outHeight
            if (srcW <= 0 || srcH <= 0) return@withContext null

            var sampleSize = 1
            val longest = max(srcW, srcH)
            while (longest / (sampleSize * 2) >= maxSidePx) {
                sampleSize *= 2
            }

            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            val decoded = BitmapFactory.decodeFile(flyerPath, decodeOpts) ?: return@withContext null
            val upright = applyExifOrientation(flyerPath, decoded)

            val currentLongest = max(upright.width, upright.height)
            val scaled = if (currentLongest > maxSidePx) {
                val scale = maxSidePx.toFloat() / currentLongest.toFloat()
                val targetW = (upright.width * scale).roundToInt().coerceAtLeast(1)
                val targetH = (upright.height * scale).roundToInt().coerceAtLeast(1)
                Bitmap.createScaledBitmap(upright, targetW, targetH, true).also {
                    if (it !== upright) upright.recycle()
                }
            } else {
                upright
            }

            ByteArrayOutputStream().use { out ->
                scaled.compress(Bitmap.CompressFormat.JPEG, quality, out)
                scaled.recycle()
                out.toByteArray()
            }
        }.getOrNull()
    }

    private fun applyExifOrientation(flyerPath: String, bitmap: Bitmap): Bitmap {
        val orientation = runCatching {
            ExifInterface(flyerPath).getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL,
            )
        }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)

        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
            else -> return bitmap
        }

        return runCatching {
            Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true).also {
                if (it !== bitmap) bitmap.recycle()
            }
        }.getOrDefault(bitmap)
    }

    suspend fun deleteAllFlyers() = withContext(Dispatchers.IO) {
        flyersDir.listFiles()?.forEach { runCatching { it.delete() } }
        capturesDir.listFiles()?.forEach { runCatching { it.delete() } }
    }
}
