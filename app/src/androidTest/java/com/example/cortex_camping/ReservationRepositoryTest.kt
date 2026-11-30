/**
 * Tests ReservationRepository.rate against Firebase to confirm a stay's
 * written review is saved along with its stars (US 01.13.01).
 */

package com.example.cortex_camping

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.cortex_camping.model.Reservation
import com.example.cortex_camping.repository.ReservationRepository
import com.google.android.gms.tasks.Tasks
import com.google.firebase.Firebase
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.Source
import com.google.firebase.firestore.firestore
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
class ReservationRepositoryTest {
    private val TIMEOUT_SECONDS = 20L
    private val user = "test-user-reviewer"

    private val db get() = Firebase.firestore
    private val campsiteId = "test-campsite-${UUID.randomUUID()}"
    private val bookingId = "test-booking-${UUID.randomUUID()}"

    private lateinit var repo: ReservationRepository
    private lateinit var stay: Reservation

    @Before
    fun setUp() {
        repo = ReservationRepository()
        stay = Reservation(
            bookingId = bookingId,
            campsiteId = campsiteId,
            userId = user,
            checkIn = LocalDate.now().minusDays(3),
            checkOut = LocalDate.now().minusDays(1),
        )
        await(db.collection("campsite").document(campsiteId)
            .set(mapOf("name" to "TEST CAMPSITE (safe to delete)", "rating" to 0.0, "ratingCount" to 0)))
        await(db.collection("reservations").document(bookingId).set(ReservationRepository.toMap(stay)))
    }

    // make sure nothing is left after testing
    @After
    fun cleanUp() {
        await(db.collection("reservations").document(bookingId).delete())
        await(db.collection("campsite").document(campsiteId).delete())
    }

    @Test
    fun rate_savesReviewText() {
        assertNull(call { repo.rate(stay, user, 4, "Quiet, clean and close to the lake.", it) })

        val saved = reservation()
        assertEquals(4L, saved.getLong("rating"))
        assertEquals("Quiet, clean and close to the lake.", saved.getString("review"))
    }

    @Test
    fun rate_trimsReviewText() {
        assertNull(call { repo.rate(stay, user, 5, "  Great spot  ", it) })

        assertEquals("Great spot", reservation().getString("review"))
    }

    @Test
    fun rate_editingReplacesReviewText() {
        assertNull(call { repo.rate(stay, user, 3, "It was okay.", it) })
        assertNull(call { repo.rate(stay, user, 5, "Better on a second look.", it) })

        val saved = reservation()
        assertEquals(5L, saved.getLong("rating"))
        assertEquals("Better on a second look.", saved.getString("review"))
        // editing replaces the old rating instead of counting twice
        val campsite = await(db.collection("campsite").document(campsiteId).get(Source.SERVER))
        assertEquals(1L, campsite.getLong("ratingCount"))
    }

    @Test
    fun rate_starsOnlyLeavesBlankReview() {
        assertNull(call { repo.rate(stay, user, 2, "", it) })

        assertEquals("", reservation().getString("review"))
    }

    private fun reservation(): DocumentSnapshot =
        await(db.collection("reservations").document(bookingId).get(Source.SERVER))

    private fun <T> await(task: com.google.android.gms.tasks.Task<T>): T =
        Tasks.await(task, TIMEOUT_SECONDS, TimeUnit.SECONDS)

    private fun call(block: ((String?) -> Unit) -> Unit): String? {
        val latch = CountDownLatch(1)
        var error: String? = null
        block {
            error = it
            latch.countDown()
        }
        assertTrue("Timed out waiting for Firestore", latch.await(TIMEOUT_SECONDS, TimeUnit.SECONDS))
        return error
    }
}
