package com.example.cortex_camping.repository.trailside

import androidx.compose.runtime.mutableStateListOf
import com.example.cortex_camping.model.trailside.InteractionType
import com.example.cortex_camping.model.trailside.TrailInteraction
import com.google.firebase.Firebase
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.firestore

/** Records what a user does with Trailside clips, for recommendations. */
interface TrailInteractionRepository {
    /** The user's interactions, newest first. */
    val interactions: List<TrailInteraction>

    /** Saves an interaction. Interactions for other users or without a clip are ignored. */
    fun record(interaction: TrailInteraction)

    /** Stops listening. */
    fun close()
}

/**
 * [TrailInteractionRepository] backed by the "trailInteractions" Firestore collection.
 *
 * @param userId the user whose interactions are loaded and recorded
 */
class FirestoreTrailInteractionRepository(private val userId: String) : TrailInteractionRepository {
    private val interactionsRef = Firebase.firestore.collection(COLLECTION)
    private val _interactions = mutableStateListOf<TrailInteraction>()
    private val registration: ListenerRegistration = interactionsRef
        .whereEqualTo("userId", userId)
        .addSnapshotListener { snapshot, error ->
            if (error != null || snapshot == null) return@addSnapshotListener
            _interactions.clear()
            _interactions += snapshot.documents.mapNotNull(::toInteraction).sortedByDescending { it.at }
        }

    override val interactions: List<TrailInteraction>
        get() = _interactions

    override fun record(interaction: TrailInteraction) {
        if (interaction.userId != userId || interaction.clipId.isBlank()) return
        interactionsRef.add(
            mapOf(
                "userId" to interaction.userId,
                "clipId" to interaction.clipId,
                "campsiteId" to interaction.campsiteId,
                "tags" to interaction.tags,
                "type" to interaction.type.name,
                "at" to FieldValue.serverTimestamp(),
            )
        )
    }

    override fun close() = registration.remove()

    companion object {
        /** The Firestore collection interactions are stored in. */
        const val COLLECTION = "trailInteractions"

        /** A single read of [userId]'s interactions; an empty list if it fails. */
        fun fetchOnce(userId: String, onResult: (List<TrailInteraction>) -> Unit) {
            Firebase.firestore.collection(COLLECTION)
                .whereEqualTo("userId", userId)
                .get()
                .addOnSuccessListener { snapshot -> onResult(snapshot.documents.mapNotNull(::toInteraction)) }
                .addOnFailureListener { onResult(emptyList()) }
        }

        private fun toInteraction(document: DocumentSnapshot): TrailInteraction? {
            val data = document.getData(DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) ?: return null
            val type = (data["type"] as? String)?.let { name -> InteractionType.entries.firstOrNull { it.name == name } }
                ?: return null
            return TrailInteraction(
                userId = data["userId"] as? String ?: return null,
                clipId = data["clipId"] as? String ?: return null,
                campsiteId = data["campsiteId"] as? String ?: "",
                tags = data["tags"].toStringList(),
                type = type,
                at = data["at"].toLocalDateTime() ?: return null,
            )
        }
    }
}
