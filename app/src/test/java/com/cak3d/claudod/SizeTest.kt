package com.cak3d.claudod

import org.junit.Assert.*
import org.junit.Test

class SizeTest {
    @Test fun `in the corner he fits at every size on every screen`() {
        for (size in Corner.entries) for (density in listOf(1f, 1.5f, 2f, 2.625f, 3f, 3.5f, 4f)) {
            val w = (WIDE * size.pixel * density).toInt(); val h = (HIGH * size.pixel * density).toInt()
            val u = pixelFor(w, h, density, size.pixel)
            // His head, legs, a tall hat and most of a jump; his body and both arms.
            assertTrue("$size at $density", 34 * u <= h && 42 * u <= w)
            assertTrue("$size at $density is far too small", u >= size.pixel * density * 0.7f)
        }
    }
    @Test fun `on the lock screen he is as large as fits`() = assertEquals(25f, pixelFor(1080, 2520, 2.625f, null))
}
