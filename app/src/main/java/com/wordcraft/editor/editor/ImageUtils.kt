package com.wordcraft.editor.editor

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import java.io.ByteArrayOutputStream

object ImageUtils {

    data class DecodedPhoto(
        val bytes: ByteArray,
        val widthPx: Int,
        val heightPx: Int
    )

    /**
     * Safely decodes and downscales an image from a ContentResolver Uri
     * so high-megapixel phone photos never trigger OutOfMemoryError.
     */
    fun decodeAndCompress(
        contentResolver: ContentResolver,
        uri: Uri,
        maxDimensionPx: Int = 960
    ): DecodedPhoto? {
        return try {
            val rawBitmap: Bitmap? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val source = ImageDecoder.createSource(contentResolver, uri)
                ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    val w = info.size.width
                    val h = info.size.height
                    val longest = maxOf(w, h)
                    if (longest > maxDimensionPx && longest > 0) {
                        val scale = maxDimensionPx.toFloat() / longest.toFloat()
                        decoder.setTargetSize(
                            (w * scale).toInt().coerceAtLeast(1),
                            (h * scale).toInt().coerceAtLeast(1)
                        )
                    }
                }
            } else {
                val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                contentResolver.openInputStream(uri)?.use { stream ->
                    BitmapFactory.decodeStream(stream, null, boundsOpts)
                }
                val longest = maxOf(boundsOpts.outWidth, boundsOpts.outHeight)
                var sampleSize = 1
                while (longest / sampleSize > maxDimensionPx) {
                    sampleSize *= 2
                }
                val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
                val sampled = contentResolver.openInputStream(uri)?.use { stream ->
                    BitmapFactory.decodeStream(stream, null, decodeOpts)
                } ?: return null

                val w = sampled.width
                val h = sampled.height
                val curLongest = maxOf(w, h)
                if (curLongest > maxDimensionPx && curLongest > 0) {
                    val scale = maxDimensionPx.toFloat() / curLongest.toFloat()
                    Bitmap.createScaledBitmap(
                        sampled,
                        (w * scale).toInt().coerceAtLeast(1),
                        (h * scale).toInt().coerceAtLeast(1),
                        true
                    )
                } else {
                    sampled
                }
            }

            val bmp = rawBitmap ?: return null
            val out = ByteArrayOutputStream()
            bmp.compress(Bitmap.CompressFormat.PNG, 95, out)
            DecodedPhoto(
                bytes = out.toByteArray(),
                widthPx = bmp.width,
                heightPx = bmp.height
            )
        } catch (_: Exception) {
            null
        }
    }
}
