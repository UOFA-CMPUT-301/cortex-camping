package com.example.cortex_camping.repository

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.example.cortex_camping.model.CampsiteOwner
import com.google.firebase.Firebase
import com.google.firebase.firestore.firestore

/**
 * Keeps a live list of every campsite owner stored in Firestore and saves owner profiles.
 */
class CampsiteOwnerRepository {
    private val db = Firebase.firestore
    private val ownersRef = db.collection("owners")
    private val _owners = mutableStateListOf<CampsiteOwner>()

    /** Every owner currently stored in Firestore. */
    val owners: List<CampsiteOwner>
        get() = _owners

    /** True once Firestore has answered the first time, so the app knows who this device is. */
    var loaded by mutableStateOf(false)
        private set

    /**
     * Creates or overwrites the owner document for [deviceId].
     *
     * @param deviceId the device ID used as the document ID
     * @param owner the owner details to save
     */
    fun saveOrUpdateOwner(deviceId: String, owner: CampsiteOwner) {
        val ownerWithId = owner.copy(id = deviceId)
        ownersRef.document(deviceId).set(ownerWithId)
    }

    /**
     * Updates the name stored on an owner's document.
     *
     * @param owner the owner with the new name
     */
    fun editOwnerName(owner: CampsiteOwner) {
        ownersRef.document(owner.name).update("name", owner.name)
    }

    init {
        ownersRef.addSnapshotListener { snapshot, error ->
            loaded = true
            if (error != null) {
                android.util.Log.e("CampsiteOwnerRepository", "Couldn't load owners", error)
                return@addSnapshotListener
            }

            _owners.clear()

            snapshot?.documents?.forEach { document ->
                val owner = document.toObject(CampsiteOwner::class.java)
                if (owner != null) {
                    _owners.add(owner.copy(id = document.id))
                }
            }
        }
    }
}