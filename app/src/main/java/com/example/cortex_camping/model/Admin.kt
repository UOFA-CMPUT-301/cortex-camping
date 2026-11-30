package com.example.cortex_camping.model

/**
 * An administrator account, keyed by the device it was created on.
 *
 * @property id the device ID of the admin
 * @property name the admin's display name
 */
data class Admin(
    val id: String = "",
    val name: String = "",
)
