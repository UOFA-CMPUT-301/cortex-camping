/*
 * TrailCommentAuthorTest.kt
 *
 * Unit tests for who can delete a Trailside comment (#125): only the person who wrote it.
 */

package com.example.cortex_camping

import com.example.cortex_camping.model.trailside.TrailComment
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TrailCommentAuthorTest {

    private val comment = TrailComment(id = "comment-1", clipId = "clip-1", authorId = "device-2", text = "Nice spot")

    @Test
    fun writerCanDeleteTheirComment() {
        assertTrue(comment.isAuthor("device-2"))
    }

    @Test
    fun otherUsersCantDeleteTheComment() {
        // not even the person who posted the clip
        assertFalse(comment.isAuthor("device-1"))
    }

    @Test
    fun blankUserIsNeverTheWriter() {
        assertFalse(comment.copy(authorId = "").isAuthor(""))
    }
}