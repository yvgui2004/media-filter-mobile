package com.yvgui.mediafilter.data.hash

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import kotlin.math.abs

class PerceptualHashTest {

    private fun gray(values: (Int, Int) -> Int): IntArray = IntArray(32 * 32) { index ->
        values(index % 32, index / 32)
    }

    @Test
    fun uniformImageHashesToZeroRegardlessOfBrightness() {
        val dark = gray { _, _ -> 40 }
        val bright = gray { _, _ -> 200 }
        assertEquals(0L, PerceptualHash.compute(dark))
        assertEquals(0L, PerceptualHash.compute(bright))
    }

    @Test
    fun sameContentProducesSameHash() {
        val a = gray { x, _ -> x * 8 }
        val b = gray { x, _ -> x * 8 }
        assertEquals(PerceptualHash.compute(a), PerceptualHash.compute(b))
    }

    @Test
    fun structuralChangeChangesTheHash() {
        val vertical = gray { x, _ -> if (x < 16) 20 else 230 }
        val horizontal = gray { _, y -> if (y < 16) 20 else 230 }
        val first = PerceptualHash.compute(vertical)
        val second = PerceptualHash.compute(horizontal)
        assertNotEquals(first, second)
        val distance = java.lang.Long.bitCount(first xor second)
        assertNotEquals(0, distance)
        assert(abs(distance) in 1..64)
    }
}
