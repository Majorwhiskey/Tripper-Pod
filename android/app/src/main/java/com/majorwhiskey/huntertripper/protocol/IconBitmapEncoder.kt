package com.majorwhiskey.huntertripper.protocol

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.drawable.Drawable
import android.graphics.drawable.Icon

/**
 * Scales notification icons to 64x64 and packs them into row-major, MSB-first
 * 1-bpp bitmaps (512 bytes, bit 1 = foreground, bit 0 = background).
 */
object IconBitmapEncoder {
    private const val SIZE = TripperProtocol.ICON_WIDTH
    private const val PIXEL_COUNT = SIZE * TripperProtocol.ICON_HEIGHT
    private const val ALPHA_CUTOFF = 96
    private const val LUMA_TRANSPARENT_CUTOFF = 96
    private const val LUMA_OPAQUE_CUTOFF = 128

    fun encodeTo1Bpp(icon: Icon, context: Context): ByteArray? = encodeIcon(icon, context)

    fun encodeTo1Bpp(bitmap: Bitmap): ByteArray = encodeBitmap(bitmap)

    fun encodeIcon(icon: Icon, context: Context): ByteArray? {
        val drawable = icon.loadDrawable(context) ?: return null
        return encodeDrawable(drawable)
    }

    fun encodeDrawable(drawable: Drawable): ByteArray {
        val width = drawable.intrinsicWidth.takeIf { it > 0 } ?: SIZE
        val height = drawable.intrinsicHeight.takeIf { it > 0 } ?: SIZE
        val scaled = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(scaled)
        drawable.setBounds(0, 0, SIZE, SIZE)
        // Preserve aspect ratio only if square; Maps turn glyphs are square, so fill 64x64 cleanly.
        if (width == height) {
            drawable.draw(canvas)
        } else {
            val scale = minOf(SIZE.toFloat() / width, SIZE.toFloat() / height)
            val drawW = (width * scale).toInt().coerceAtLeast(1)
            val drawH = (height * scale).toInt().coerceAtLeast(1)
            val left = (SIZE - drawW) / 2
            val top = (SIZE - drawH) / 2
            drawable.setBounds(left, top, left + drawW, top + drawH)
            drawable.draw(canvas)
        }
        return encodeBitmap(scaled)
    }

    fun encodeBitmap(bitmap: Bitmap): ByteArray {
        val scaled = scaleTo64(bitmap)
        val pixels = IntArray(PIXEL_COUNT)
        scaled.getPixels(pixels, 0, SIZE, 0, 0, SIZE, SIZE)
        return packPixels(pixels)
    }

    fun decodeToPreviewBitmap(
        bitmap512: ByteArray,
        foregroundColor: Int = Color.WHITE,
        backgroundColor: Int = Color.BLACK
    ): Bitmap {
        require(bitmap512.size == TripperProtocol.ICON_BITMAP_BYTES) {
            "Expected ${TripperProtocol.ICON_BITMAP_BYTES} bytes, got ${bitmap512.size}"
        }
        val pixels = IntArray(PIXEL_COUNT)
        for (y in 0 until SIZE) {
            val rowOffset = y * 8
            for (x in 0 until SIZE) {
                val byteVal = bitmap512[rowOffset + (x ushr 3)].toInt() and 0xFF
                val bit = (byteVal ushr (7 - (x and 7))) and 1
                pixels[y * SIZE + x] = if (bit == 1) foregroundColor else backgroundColor
            }
        }
        return Bitmap.createBitmap(pixels, SIZE, SIZE, Bitmap.Config.ARGB_8888)
    }

    private fun scaleTo64(source: Bitmap): Bitmap {
        val software = if (source.config == Bitmap.Config.HARDWARE) {
            source.copy(Bitmap.Config.ARGB_8888, false) ?: source
        } else {
            source
        }
        if (software.width == SIZE && software.height == SIZE &&
            software.config == Bitmap.Config.ARGB_8888
        ) {
            return software
        }
        val out = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        canvas.drawBitmap(software, null, Rect(0, 0, SIZE, SIZE), paint)
        return out
    }

    private fun packPixels(pixels: IntArray): ByteArray {
        var transparentCount = 0
        var brightOpaqueCount = 0
        for (argb in pixels) {
            val a = (argb ushr 24) and 0xFF
            if (a < ALPHA_CUTOFF) {
                transparentCount++
            } else if (luma(argb) >= LUMA_TRANSPARENT_CUTOFF) {
                brightOpaqueCount++
            }
        }

        // Transparent-backed icons may carry dark glyphs instead of white arrows; fall back to alpha-only then.
        val isTransparentBacked = transparentCount > PIXEL_COUNT / 4
        val alphaOnlyFallback = isTransparentBacked && brightOpaqueCount < PIXEL_COUNT / 50
        val lumaThreshold = if (isTransparentBacked) LUMA_TRANSPARENT_CUTOFF else LUMA_OPAQUE_CUTOFF

        val packed = ByteArray(TripperProtocol.ICON_BITMAP_BYTES)
        for (y in 0 until SIZE) {
            val rowByteOffset = y * 8
            val rowPixelOffset = y * SIZE
            for (x in 0 until SIZE) {
                val argb = pixels[rowPixelOffset + x]
                val a = (argb ushr 24) and 0xFF
                val isForeground = if (alphaOnlyFallback) {
                    a >= ALPHA_CUTOFF
                } else {
                    a >= ALPHA_CUTOFF && luma(argb) >= lumaThreshold
                }
                if (isForeground) {
                    val idx = rowByteOffset + (x ushr 3)
                    val mask = 1 shl (7 - (x and 7))
                    packed[idx] = (packed[idx].toInt() or mask).toByte()
                }
            }
        }
        return packed
    }

    private fun luma(argb: Int): Int {
        val r = (argb ushr 16) and 0xFF
        val g = (argb ushr 8) and 0xFF
        val b = argb and 0xFF
        return (77 * r + 150 * g + 29 * b) shr 8
    }
}
