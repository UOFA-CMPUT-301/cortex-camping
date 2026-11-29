/*
 * MyClipsViewModelTest.kt
 *
 * Unit tests for MyClipsViewModel: your clip totals, and that you can only edit (#124)
 * or delete (#123) your own clips. Uses fake repositories so nothing touches Firebase.
 */

package com.example.cortex_camping

import android.net.Uri
import com.example.cortex_camping.model.trailside.TrailClip
import com.example.cortex_camping.repository.trailside.TrailClipRepository
import com.example.cortex_camping.repository.trailside.TrailMediaRepository
import com.example.cortex_camping.repository.trailside.UploadedMedia
import com.example.cortex_camping.viewmodel.MyClipsViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MyClipsViewModelTest {

    // remembers what the view model asked it to do instead of calling Firestore
    private class FakeClipRepository(private val all: List<TrailClip>) : TrailClipRepository {
        val deleted = mutableListOf<String>()
        val updates = mutableListOf<Triple<String, String, List<String>>>()
        var deleteError: String? = null

        override val clips: List<TrailClip> get() = all
        override fun fetch(clipId: String, onResult: (TrailClip?) -> Unit) = onResult(all.firstOrNull { it.id == clipId })
        override fun post(clip: TrailClip, onResult: (String?) -> Unit) = onResult(null)
        override fun recordShare(clipId: String) {}
        override fun close() {}
        override fun delete(clipId: String, onResult: (String?) -> Unit) {
            if (deleteError == null) deleted += clipId
            onResult(deleteError)
        }
        override fun update(clipId: String, caption: String, tags: List<String>, onResult: (String?) -> Unit) {
            updates += Triple(clipId, caption, tags)
            onResult(null)
        }
        override fun clipsBy(authorId: String): List<TrailClip> = all.filter { it.authorId == authorId }
    }

    // remembers which videos it was asked to delete instead of calling Firebase Storage
    private class FakeMediaRepository : TrailMediaRepository {
        val deleted = mutableListOf<UploadedMedia>()

        override suspend fun upload(
            authorId: String,
            video: Uri,
            mimeType: String,
            thumbnailJpeg: ByteArray?,
            onProgress: (Float) -> Unit,
        ): UploadedMedia = UploadedMedia("", null)

        override fun delete(media: UploadedMedia) {
            deleted += media
        }
    }

    private val mine = TrailClip(id = "mine", authorId = "me", videoUrl = "video-1", thumbnailUrl = "thumb-1", likeCount = 3)
    private val alsoMine = TrailClip(id = "also-mine", authorId = "me", videoUrl = "video-2", likeCount = 4)
    private val theirs = TrailClip(id = "theirs", authorId = "someone-else", videoUrl = "video-3", likeCount = 10)

    private val clipRepository = FakeClipRepository(listOf(mine, alsoMine, theirs))
    private val mediaRepository = FakeMediaRepository()
    private val vm = MyClipsViewModel("me", clipRepository, mediaRepository)

    @Test
    fun onlyYourClipsAreShown() {
        assertEquals(listOf(mine, alsoMine), vm.clips)
    }

    @Test
    fun totalLikesAddsUpYourClips() {
        // 3 + 4, the other person's 10 likes don't count
        assertEquals(7, vm.totalLikes)
    }

    @Test
    fun editingYourClipSavesTheCleanedUpTags() {
        var result: String? = "not called"
        vm.editClip(mine, "New caption", "#Lake, sunset") { result = it }
        assertNull(result)
        assertEquals(listOf(Triple("mine", "New caption", listOf("lake", "sunset"))), clipRepository.updates)
    }

    @Test
    fun cantEditSomeoneElsesClip() {
        var result: String? = null
        vm.editClip(theirs, "Hacked", "") { result = it }
        assertEquals("You can only edit your own clips.", result)
        assertTrue(clipRepository.updates.isEmpty())
    }

    @Test
    fun deletingYourClipAlsoDeletesItsVideoAndThumbnail() {
        var result: String? = "not called"
        vm.deleteClip(mine) { result = it }
        assertNull(result)
        assertEquals(listOf("mine"), clipRepository.deleted)
        assertEquals(listOf(UploadedMedia("video-1", "thumb-1")), mediaRepository.deleted)
    }

    @Test
    fun cantDeleteSomeoneElsesClip() {
        var result: String? = null
        vm.deleteClip(theirs) { result = it }
        assertEquals("You can only delete your own clips.", result)
        assertTrue(clipRepository.deleted.isEmpty())
        assertTrue(mediaRepository.deleted.isEmpty())
    }

    @Test
    fun failedDeleteKeepsTheVideo() {
        clipRepository.deleteError = "You're offline."
        var result: String? = null
        vm.deleteClip(mine) { result = it }
        assertEquals("You're offline.", result)
        assertTrue(mediaRepository.deleted.isEmpty())
    }
}