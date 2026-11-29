/*
 * MyClipsTest.kt
 *
 * Unit tests for the counts shown at the top of the My clips page.
 */

package com.example.cortex_camping

import com.example.cortex_camping.ui.components.countLabel
import org.junit.Assert.assertEquals
import org.junit.Test

class MyClipsTest {

    @Test
    fun oneClipIsSingular() {
        assertEquals("1 clip", countLabel(1, "clip"))
        assertEquals("1 like", countLabel(1, "like"))
    }

    @Test
    fun otherCountsArePlural() {
        assertEquals("0 clips", countLabel(0, "clip"))
        assertEquals("12 likes", countLabel(12, "like"))
    }
}