package com.example.cortex_camping.model

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.google.firebase.Firebase
import com.google.firebase.firestore.firestore

/**
 * Keeps a live list of every admin stored in Firestore and lets an admin profile be saved.
 */
class AdminRepository {
    private val db = Firebase.firestore
    private val adminsRef = db.collection("admins")
    private val _admins = mutableStateListOf<Admin>()

    /** Every admin currently stored in Firestore. */
    val admins: List<Admin>
        get() = _admins

    /** True once Firestore has answered the first time, so the app knows who this device is. */
    var loaded by mutableStateOf(false)
        private set

    /**
     * Creates or overwrites the admin document for [deviceId].
     *
     * @param deviceId the device ID used as the document ID
     * @param admin the admin details to save
     */
    fun saveOrUpdateAdmin(deviceId: String, admin: Admin) {
        val adminWithId = admin.copy(id = deviceId)
        adminsRef.document(deviceId).set(adminWithId)
    }

    init {
        adminsRef.addSnapshotListener {snapshot, error ->
            loaded = true
            if (error != null) {
                android.util.Log.e("AdminRepository", "Couldn't load admins", error)
                return@addSnapshotListener
            }
            _admins.clear()
            snapshot?.documents?.forEach { document ->
                val admin = document.toObject(Admin::class.java)
                if (admin != null) {
                    _admins.add(admin)
                }
            }
        }
    }
}