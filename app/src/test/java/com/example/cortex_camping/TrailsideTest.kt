package com.example.cortex_camping

import com.example.cortex_camping.model.trailside.InteractionType
import com.example.cortex_camping.model.trailside.InterestProfile
import com.example.cortex_camping.model.trailside.InterestRecommender
import com.example.cortex_camping.model.trailside.TrailClip
import com.example.cortex_camping.model.trailside.TrailComment
import com.example.cortex_camping.model.trailside.TrailInteraction
import com.example.cortex_camping.model.trailside.TrailShareLink
import com.example.cortex_camping.playback.TrailFeedWarmup
import com.example.cortex_camping.playback.TrailVideoPreloader
import com.example.cortex_camping.ui.screens.trailside.fillsScreen
import com.example.cortex_camping.ui.screens.trailside.videoFrameSize
import com.example.cortex_camping.util.VideoInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime

class TrailsideTest {
    private val now = LocalDateTime.of(2026, 11, 29, 12, 0)
    private val recommender = InterestRecommender(now = { now })

    private fun clip(id: String, campsite: String = "", tags: List<String> = emptyList(), hoursOld: Long = 1, likes: Int = 0) =
        TrailClip(id = id, campsiteId = campsite, videoUrl = "v", tags = tags, postedAt = now.minusHours(hoursOld), likeCount = likes)

    private fun profileOf(vararg pairs: Pair<TrailClip, InteractionType>) =
        InterestProfile.from(pairs.map { (c, type) -> TrailInteraction.of("me", c, type) })

    @Test
    fun campsiteClicksPushThatCampsiteToTheTop() {
        val lake = clip("lake", campsite = "lake-site")
        val forest = clip("forest", campsite = "forest-site", likes = 50)
        val clicked = clip("seen", campsite = "lake-site")
        val profile = profileOf(clicked to InteractionType.CAMPSITE_CLICK)

        assertEquals(listOf("lake", "forest", "seen"), recommender.rank(listOf(forest, clicked, lake), profile).map { it.id })
    }

    @Test
    fun sharedTagsCountTowardInterest() {
        val seen = clip("seen", tags = listOf("Lakeside"))
        val match = clip("match", tags = listOf("lakeside"))
        val other = clip("other", tags = listOf("desert"))
        val profile = profileOf(seen to InteractionType.LIKE)

        assertEquals("match", recommender.rank(listOf(other, match), profile).first().id)
    }

    @Test
    fun withNoHistoryNewerClipsComeFirst() {
        val old = clip("old", hoursOld = 200)
        val new = clip("new", hoursOld = 1)

        assertEquals(listOf("new", "old"), recommender.rank(listOf(old, new), InterestProfile()).map { it.id })
    }

    @Test
    fun profileTracksTopCampsitesByWeight() {
        val a = clip("a", campsite = "A")
        val b = clip("b", campsite = "B")
        val profile = profileOf(a to InteractionType.VIEW, b to InteractionType.CAMPSITE_CLICK)

        assertEquals(listOf("B", "A"), profile.topCampsites(2))
        assertTrue(profile.seen.containsAll(listOf("a", "b")))
    }

    @Test
    fun shareLinksRoundTrip() {
        val link = TrailShareLink.forClip(clip("abc123"))

        assertEquals("cortexcamping://trailside/abc123", link)
        assertEquals("abc123", TrailShareLink.clipIdFrom(link))
        assertEquals("abc123", TrailShareLink.clipIdFrom("$link/?ref=copy"))
    }

    @Test
    fun otherLinksAreNotClips() {
        assertNull(TrailShareLink.clipIdFrom("cortexcamping://campsite/abc"))
        assertNull(TrailShareLink.clipIdFrom("cortexcamping://trailside/"))
        assertNull(TrailShareLink.clipIdFrom("cortexcamping://trailside/a/b"))
    }

    @Test
    fun commentsMustHaveTextAndFitTheLimit() {
        assertNotNull(TrailComment.problem("   "))
        assertNotNull(TrailComment.problem("x".repeat(TrailComment.MAX_LENGTH + 1)))
        assertNull(TrailComment.problem("Great spot!"))
    }

    @Test
    fun deepLinkPatternMatchesShareLinks() {
        assertEquals("cortexcamping://trailside/{clip}", TrailShareLink.URI_PATTERN)
    }

    @Test
    fun videosMustBeReadableShortAndSmall() {
        assertNotNull(TrailClip.videoProblem(0, 1))
        assertNotNull(TrailClip.videoProblem(TrailClip.MAX_DURATION_SECONDS * 1000L + 1, 1))
        assertNotNull(TrailClip.videoProblem(1000, TrailClip.MAX_SIZE_BYTES + 1))
        assertNull(TrailClip.videoProblem(15_000, 10L * 1024 * 1024))
    }

    @Test
    fun tagsAreCleanedDedupedAndCapped() {
        assertEquals(listOf("lake", "sunset"), TrailClip.parseTags(" #Lake, sunset  #lake "))
        assertEquals(TrailClip.MAX_TAGS, TrailClip.parseTags("a b c d e f g").size)
    }

    @Test
    fun portraitVideosFillAndOthersFit() {
        val phone = 9f / 19.5f
        assertTrue(fillsScreen(9f / 16f, phone))
        assertFalse(fillsScreen(16f / 9f, phone))
        assertFalse(fillsScreen(1f, phone))
        assertFalse(fillsScreen(0f, phone))
    }

    @Test
    fun videoInfoAccountsForShapeAndBitrate() {
        val info = VideoInfo(durationMs = 10_000, sizeBytes = 5_000_000, mimeType = "video/mp4", width = 1080, height = 1920, thumbnailJpeg = null)
        assertEquals(1080, info.shortSide)
        assertEquals(4_000_000L, info.bitrate)
        assertEquals(0.5625f, info.aspectRatio, 0.0001f)
    }

    @Test
    fun preloadsTheNextClipsAfterTheCurrentOne() {
        val feed = listOf("a", "b", "c", "d").map { clip(it) }

        assertEquals(listOf("b", "c", "d"), TrailVideoPreloader.upcoming(feed, 0).map { it.id })
        assertEquals(listOf("d"), TrailVideoPreloader.upcoming(feed, 2).map { it.id })
        assertTrue(TrailVideoPreloader.upcoming(feed, 3).isEmpty())
        assertTrue(TrailVideoPreloader.upcoming(feed, -1).isEmpty())
    }

    @Test
    fun launchWarmupPreloadsTheClipsTheFeedOpensOn() {
        val lake = clip("lake", campsite = "lake-site")
        val forest = clip("forest", campsite = "forest-site", likes = 50)
        val river = clip("river", hoursOld = 5)
        val desert = clip("desert", hoursOld = 9)
        val clicked = clip("seen", campsite = "lake-site")
        val clips = listOf(forest, clicked, lake, river, desert)
        val profile = profileOf(clicked to InteractionType.CAMPSITE_CLICK)

        val warmed = TrailFeedWarmup.firstClips(clips, profile, recommender)

        assertEquals(TrailFeedWarmup.CLIPS_AT_LAUNCH, warmed.size)
        assertEquals(recommender.rank(clips, profile).take(TrailFeedWarmup.CLIPS_AT_LAUNCH), warmed)
        assertEquals("lake", warmed.first().id)
    }

    @Test
    fun landscapeVideoIsLetterboxedToItsOwnShape() {
        assertEquals(1080f to 607.5f, videoFrameSize(16f / 9, 1080f, 2067f, fill = false))
    }

    @Test
    fun nearlyMatchingVideoCoversTheScreenAndCropsTheOverflow() {
        val (w, h) = videoFrameSize(9f / 16, 1080f, 2067f, fill = true)!!
        assertEquals(2067f, h, 0.01f)
        assertEquals(1162.69f, w, 0.01f)
    }

    @Test
    fun unknownShapeHasNoFrameSize() {
        assertNull(videoFrameSize(0f, 1080f, 2067f, fill = false))
    }
}
