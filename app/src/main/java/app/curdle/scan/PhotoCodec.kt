package app.curdle.scan

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File

/** Shrinks and rotates camera JPEGs for storage, and decodes them back at the size a view needs. */
object PhotoCodec {
    /** Longest side of a stored bag photo, in px. Plenty to read the label back. */
    const val MAX_SIDE = 1600
    private const val QUALITY = 85

    /** JPEG/HEIF bytes that need turning [rotationDegrees] clockwise -> upright, downscaled JPEG. Null if it can't be decoded. */
    fun encode(jpeg: ByteArray, rotationDegrees: Int): ByteArray? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size, bounds)
        val longest = maxOf(bounds.outWidth, bounds.outHeight)
        if (longest <= 0) return null
        val decoded = BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size,
            BitmapFactory.Options().apply { inSampleSize = sampleSize(longest, MAX_SIDE) }) ?: return null
        val scale = minOf(1f, MAX_SIDE.toFloat() / maxOf(decoded.width, decoded.height))
        val m = Matrix().apply { postScale(scale, scale); postRotate(rotationDegrees.toFloat()) }
        val out = Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, m, true)
        if (out !== decoded) decoded.recycle()
        return ByteArrayOutputStream().use { s -> out.compress(Bitmap.CompressFormat.JPEG, QUALITY, s); out.recycle(); s.toByteArray() }
    }

    /** Gallery image (any orientation, EXIF-tagged) -> upright, downscaled JPEG. Null if it can't be read. */
    fun encode(resolver: ContentResolver, uri: Uri): ByteArray? {
        val bytes = resolver.openInputStream(uri)?.use { it.readBytes() } ?: return null
        val degrees = runCatching {
            when (ExifInterface(ByteArrayInputStream(bytes)).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                ExifInterface.ORIENTATION_ROTATE_90, ExifInterface.ORIENTATION_TRANSPOSE -> 90
                ExifInterface.ORIENTATION_ROTATE_180, ExifInterface.ORIENTATION_FLIP_VERTICAL -> 180
                ExifInterface.ORIENTATION_ROTATE_270, ExifInterface.ORIENTATION_TRANSVERSE -> 270
                else -> 0
            }
        }.getOrDefault(0)
        return encode(bytes, degrees)
    }

    /** Decodes [file] subsampled so its longest side is at least [maxSide] px (power-of-two steps). */
    fun decode(file: File, maxSide: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        val longest = maxOf(bounds.outWidth, bounds.outHeight)
        if (longest <= 0) return null
        return BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = sampleSize(longest, maxSide) })
    }

    /** Largest power of two that keeps [longest] / n >= [target]. */
    internal fun sampleSize(longest: Int, target: Int): Int {
        var n = 1
        while (longest / (n * 2) >= target) n *= 2
        return n
    }
}
