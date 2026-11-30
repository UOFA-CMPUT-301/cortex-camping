package com.example.cortex_camping.model

/**
 * A campsite owner account, keyed by the device it was created on.
 *
 * @property id the device ID of the owner
 * @property name the owner's display name
 * @property email the owner's contact email
 */
data class CampsiteOwner(
    val id: String = "",
    val name: String = "",
    val email: String = ""
)