package com.example.cortex_camping.repository

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.example.cortex_camping.model.Entrant
import com.google.firebase.Firebase
import com.google.firebase.firestore.firestore

/**
 * Keeps a live list of every entrant profile in Firestore and saves, edits and deletes them.
 */
class EntrantRepository {
    private val db = Firebase.firestore
    private val entrantsRef = db.collection("entrants")
    private val _entrants = mutableStateListOf<Entrant>()

    /** Every entrant currently stored in Firestore. */
    val entrants: List<Entrant>
        get() = _entrants

    /** True once Firestore has answered the first time, so the app knows who this device is. */
    var loaded by mutableStateOf(false)
        private set

    /**
     * Creates or overwrites the entrant document for [deviceId].
     *
     * @param deviceId the device ID used as the document ID
     * @param entrant the profile to save
     * @param onComplete gets null on success, or the error
     */
    fun saveOrUpdateEntrant(deviceId: String, entrant: Entrant, onComplete: (Exception?) -> Unit = {}) {
        val entrantWithId = entrant.copy(id = deviceId)
        entrantsRef.document(deviceId).set(entrantWithId)
            .addOnCompleteListener { onComplete(it.exception) }
    }

    /** Deletes an entrant's profile. Blank IDs are ignored. */
    fun deleteEntrant(entrantId: String) {
        if (entrantId.isNotBlank()) {
            entrantsRef.document(entrantId).delete()
        }
    }

    /**
     * Removes a reservation from the list stored on an entrant's profile.
     *
     * @param entrantId the entrant who made the booking
     * @param bookingId the reservation to remove
     */
    fun cancelReservation(entrantId: String, bookingId: String) {
        if (entrantId.isNotBlank()) {
            val docRef = entrantsRef.document(entrantId)
            docRef.get().addOnSuccessListener { document ->
                val entrant = document.toObject(Entrant::class.java)
                if (entrant != null) {
                    val updatedReservations = entrant.reservations.filter { it.bookingId != bookingId }
                    docRef.update("reservations", updatedReservations)
                }
            }
        }
    }

    init {
        entrantsRef.addSnapshotListener { snapshot, error ->
            loaded = true
            if (error != null) {
                android.util.Log.e("EntrantRepository", "Couldn't load entrants", error)
                return@addSnapshotListener
            }
            _entrants.clear()
            snapshot?.documents?.forEach { document ->
                try {
                    val entrant = document.toObject(Entrant::class.java)
                    if (entrant != null) {
                        _entrants.add(entrant)
                    }
                } catch (e: Exception) {
                    android.util.Log.e("EntrantRepository", "Error parsing entrant $document.id}", e)
                }
            }
        }
    }
}