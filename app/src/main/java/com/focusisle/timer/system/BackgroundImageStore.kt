package com.focusisle.timer.system

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Copies a user-picked local image into app-private storage, downscaled and JPEG-compressed.
 * Storing a private copy avoids runtime photo permissions and keeps the background available
 * after the picker's temporary URI grant expires.
 */
object BackgroundImageStore {
    private const val FILE_NAME = "background_image.jpg"
    private const val MAX_DIMENSION = 2400
    private const val JPEG_QUALITY = 88

    fun imageFile(context: Context): File =
        File(context.applicationContext.filesDir, FILE_NAME)

    fun exists(context: Context): Boolean =
        imageFile(context).let { it.isFile && it.length() > 0L }

    fun clear(context: Context) {
        runCatching { imageFile(context).delete() }
    }

    suspend fun importImage(context: Context, uri: Uri): Boolean = withContext(Dispatchers.IO) {
        val appContext = context.applicationContext
        val bitmap = runCatching { decodeScaled(appContext, uri) }
            .onFailure { Log.w(TAG, "Unable to decode picked image", it) }
            .getOrNull()
        if (bitmap == null) {
            Log.w(TAG, "Picked image could not be decoded")
            return@withContext false
        }
        val target = imageFile(appContext)
        val temp = File(appContext.filesDir, "$FILE_NAME.tmp")
        try {
            var compressed = false
            FileOutputStream(temp).use { output ->
                compressed = bitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, output)
            }
            if (!compressed || temp.length() <= 0L) {
                false
            } else {
                if (target.exists()) target.delete()
                if (!temp.renameTo(target)) {
                    temp.copyTo(target, overwrite = true)
                    temp.delete()
                }
                true
            }
        } catch (failure: Exception) {
            Log.w(TAG, "Unable to store background image", failure)
            false
        } finally {
            bitmap.recycle()
            if (temp.exists()) temp.delete()
        }
    }

    suspend fun loadBitmap(context: Context): Bitmap? = withContext(Dispatchers.IO) {
        val file = imageFile(context)
        if (!file.isFile || file.length() <= 0L) return@withContext null
        runCatching { BitmapFactory.decodeFile(file.absolutePath) }.getOrNull()
    }

    private fun decodeScaled(context: Context, uri: Uri): Bitmap? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val source = ImageDecoder.createSource(context.contentResolver, uri)
            val decoded = runCatching {
                ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    val width = info.size.width
                    val height = info.size.height
                    if (width > 0 && height > 0) {
                        val maxSide = max(width, height)
                        if (maxSide > MAX_DIMENSION) {
                            var sample = 1
                            while (maxSide / (sample * 2) >= MAX_DIMENSION) sample *= 2
                            decoder.setTargetSampleSize(sample)
                            val scale = MAX_DIMENSION.toFloat() / maxSide.toFloat()
                            decoder.setTargetSize(
                                max(1, (width * scale).roundToInt()),
                                max(1, (height * scale).roundToInt()),
                            )
                        }
                    }
                }
            }.onFailure {
                Log.w(TAG, "ImageDecoder failed, falling back to BitmapFactory", it)
            }
            if (decoded.isSuccess && decoded.getOrNull() != null) return decoded.getOrNull()
        }
        return decodeLegacy(context, uri)
    }

    private fun decodeLegacy(context: Context, uri: Uri): Bitmap? {
        val resolver = context.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        val width = bounds.outWidth
        val height = bounds.outHeight
        if (width <= 0 || height <= 0) return null
        var sample = 1
        val maxSide = max(width, height)
        if (maxSide > MAX_DIMENSION) {
            while (maxSide / (sample * 2) >= MAX_DIMENSION) sample *= 2
        }
        val options = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val decoded = resolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, options)
        } ?: return null
        val orientation = runCatching {
            resolver.openInputStream(uri)?.use {
                ExifInterface(it).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL,
                )
            }
        }.getOrNull()
        return rotateForExif(decoded, orientation)
    }

    private fun rotateForExif(bitmap: Bitmap, orientation: Int?): Bitmap {
        val degrees = when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90f
            ExifInterface.ORIENTATION_ROTATE_180 -> 180f
            ExifInterface.ORIENTATION_ROTATE_270 -> 270f
            else -> 0f
        }
        if (degrees == 0f) return bitmap
        val rotated = Bitmap.createBitmap(
            bitmap,
            0,
            0,
            bitmap.width,
            bitmap.height,
            Matrix().apply { postRotate(degrees) },
            true,
        )
        if (rotated !== bitmap) bitmap.recycle()
        return rotated
    }

    private const val TAG = "FocusIsleBackground"
}
