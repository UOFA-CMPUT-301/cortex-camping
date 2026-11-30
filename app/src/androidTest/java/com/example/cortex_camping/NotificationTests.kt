package com.example.cortex_camping

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.cortex_camping.model.AppNotification
import com.example.cortex_camping.model.Campsite
import com.example.cortex_camping.model.CampsiteOwner
import com.example.cortex_camping.model.Entrant
import com.example.cortex_camping.repository.NotificationRepository
import com.google.android.gms.tasks.Tasks
import com.google.firebase.Firebase
import com.google.firebase.firestore.Source
import com.google.firebase.firestore.firestore
import junit.framework.TestCase.assertEquals
import junit.framework.TestCase.assertNull
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
class NotificationTests {
    // Initialization
    private val TEST_OWNER = CampsiteOwner()
    private val TEST_CAMPSITE = Campsite()
    private val TIMEOUT_SECONDS = 20L
    private val created = mutableListOf<String>()
    private lateinit var repo: NotificationRepository
    // names of users for testing (taken from Lottery Repository Test, mainly for consistency's sake)
    private val alice = Entrant()
    private val bob = Entrant()
    private val notifsRef
        get() = Firebase.firestore.collection("notifications")


    @Before
    fun setUp() {
        repo = NotificationRepository()
    }

    @After
    fun deleteTestLotteries() {
        created.forEach { id ->
            Tasks.await(
                notifsRef.document(id).delete(),
                TIMEOUT_SECONDS,
                TimeUnit.SECONDS
            )

            val snapshot = Tasks.await(
                notifsRef.document(id).get(Source.SERVER),
                TIMEOUT_SECONDS,
                TimeUnit.SECONDS
            )

            assertFalse("Notification $id was not deleted", snapshot.exists())
        }
        created.clear()
    }

    // send tests
    @Test
    fun send_Entrant_to_Entrant() {
        assertNull(repo.send(AppNotification(
            recipientId = bob.id,
            senderId = alice.id,
            title="Test",
            body="Test"
        )))
        // assertEquals()
    }

    @Test
    fun send_Entrant_to_Owner() {
        assertNull(repo.send(AppNotification(
            recipientId = TEST_OWNER.id,
            senderId = alice.id,
            title="Test",
            body="Test"
        )))
        // assertEquals()
    }

    @Test
    fun send_Owner_to_entrant() {
        assertNull(repo.send(AppNotification(
            recipientId = alice.id,
            senderId = TEST_OWNER.id,
            title="Test",
            body="Test"
        )))
        // assertEquals()
    }
}