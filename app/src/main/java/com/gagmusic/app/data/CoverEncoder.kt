package com.gagmusic.app.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import java.io.ByteArrayOutputStream

/**
 * Shrinks the cover of the song being played into a small JPEG that can travel to the guests.
 *
 * The relay refuses anything over about 90 KB once encoded as text, so the quality is lowered step by
 * step until the picture fits; a cover that never fits is simply not sent (guests see a placeholder).
 */
object CoverEncoder {
    const val MAX_BYTES = 85_000
    private const val MAX_SIDE = 400

    /** Blocking: call it off the main thread. */
    fun encode(context: Context, uri: String?): ByteArray? {
        if (uri.isNullOrBlank()) return null
        return try {
            val parsed = Uri.parse(uri)
            if (parsed.scheme != "content" && parsed.scheme != "file") return null
            val resolver = context.contentResolver
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            resolver.openInputStream(parsed)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
            var sample = 1
            while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= MAX_SIDE) sample *= 2
            val decoded = resolver.openInputStream(parsed)?.use {
                BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
            } ?: return null
            val longest = maxOf(decoded.width, decoded.height)
            val bitmap = if (longest > MAX_SIDE) {
                val ratio = MAX_SIDE.toFloat() / longest
                Bitmap.createScaledBitmap(decoded, (decoded.width * ratio).toInt().coerceAtLeast(1), (decoded.height * ratio).toInt().coerceAtLeast(1), true)
            } else decoded
            for (quality in intArrayOf(80, 60, 40)) {
                val out = ByteArrayOutputStream()
                bitmap.compress(Bitmap.CompressFormat.JPEG, quality, out)
                if (out.size() <= MAX_BYTES) return out.toByteArray()
            }
            null
        } catch (_: Exception) {
            null
        }
    }
}
