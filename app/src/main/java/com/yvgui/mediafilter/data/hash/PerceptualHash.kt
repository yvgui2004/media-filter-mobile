package com.yvgui.mediafilter.data.hash

import android.graphics.Bitmap
import kotlin.math.PI
import kotlin.math.cos

/**
 * 64-bit perceptual hash (pHash): 32x32 grayscale -> 2D DCT -> top-left 8x8
 * coefficients -> compare against the median (DC excluded). Two hashes within
 * a small Hamming distance describe visually similar images even after resize
 * or re-compression.
 */
object PerceptualHash {

    const val SIDE = 32
    const val HASH_BITS = 64

    private val cosTable: Array<DoubleArray> = Array(8) { u ->
        DoubleArray(SIDE) { x -> cos((2.0 * x + 1.0) * u * PI / (2.0 * SIDE)) }
    }

    fun compute(bitmap: Bitmap): Long {
        val scaled = if (bitmap.width == SIDE && bitmap.height == SIDE) {
            bitmap
        } else {
            Bitmap.createScaledBitmap(bitmap, SIDE, SIDE, true)
        }
        return try {
            val pixels = IntArray(SIDE * SIDE)
            scaled.getPixels(pixels, 0, SIDE, 0, 0, SIDE, SIDE)
            compute(grayFromArgb(pixels))
        } finally {
            if (scaled !== bitmap) scaled.recycle()
        }
    }

    /** [gray] must hold [SIDE] * [SIDE] luminance values (0..255). */
    fun compute(gray: IntArray): Long {
        require(gray.size == SIDE * SIDE) { "Expected ${SIDE * SIDE} pixels" }

        // Separable DCT: rows first, then columns, keeping only the low 8 frequencies.
        val rows = DoubleArray(SIDE * 8)
        for (y in 0 until SIDE) {
            for (u in 0 until 8) {
                var sum = 0.0
                val rowOffset = y * SIDE
                for (x in 0 until SIDE) {
                    sum += gray[rowOffset + x] * cosTable[u][x]
                }
                rows[y * 8 + u] = sum
            }
        }

        val coefficients = DoubleArray(64)
        val ac = DoubleArray(63)
        var acIndex = 0
        for (u in 0 until 8) {
            for (v in 0 until 8) {
                var sum = 0.0
                for (y in 0 until SIDE) {
                    sum += rows[y * 8 + u] * cosTable[v][y]
                }
                coefficients[u * 8 + v] = sum
                if (u != 0 || v != 0) ac[acIndex++] = sum
            }
        }

        ac.sort()
        val median = ac[ac.size / 2]

        var hash = 0L
        for (u in 0 until 8) {
            for (v in 0 until 8) {
                if (u == 0 && v == 0) continue
                // A tiny epsilon keeps a flat image at zero despite DCT noise.
                if (coefficients[u * 8 + v] - median > 1e-3) {
                    hash = hash or (1L shl (u * 8 + v))
                }
            }
        }
        return hash
    }

    private fun grayFromArgb(pixels: IntArray): IntArray = IntArray(pixels.size) { i ->
        val color = pixels[i]
        val r = (color shr 16) and 0xFF
        val g = (color shr 8) and 0xFF
        val b = color and 0xFF
        (r * 299 + g * 587 + b * 114) / 1000
    }
}
