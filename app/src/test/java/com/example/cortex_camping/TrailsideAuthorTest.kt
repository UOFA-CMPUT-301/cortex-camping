/*
 * TrailsideAuthorTest.kt
 *
 * Unit tests for managing your own Trailside clips: only the author can edit (#124)
 * or delete (#123) a clip, and an edited caption must fit the limit.
 */

package com.example.cortex_camping

import com.example.cortex_camping.model.trailside.TrailClip
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TrailsideAuthorTest {

    private val clip = TrailClip(id = "clip-1", authorId = "device-1", videoUrl = "v")

    @Test
    fun authorCanManageTheirClip() {
        assertTrue(clip.isAuthor("device-1"))
    }

    @Test
    fun otherUsersCantManageTheClip() {
        assertFalse(clip.isAuthor("device-2"))
    }

    @Test
    fun blankUserIsNeverTheAuthor() {
        assertFalse(clip.copy(authorId = "").isAuthor(""))
    }

    @Test
    fun editedCaptionMustFitTheLimit() {
        assertNull(TrailClip.captionProblem("Sunset at the lake"))
        assertNotNull(TrailClip.captionProblem("x".repeat(TrailClip.MAX_CAPTION_LENGTH + 1)))
    }

    @Test
    fun spacesAroundTheCaptionDontCount() {
        assertNull(TrailClip.captionProblem("  " + "x".repeat(TrailClip.MAX_CAPTION_LENGTH) + "  "))
    }
}