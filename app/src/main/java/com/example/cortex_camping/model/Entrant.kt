package com.example.cortex_camping.model

import com.google.firebase.firestore.Exclude
import java.time.LocalDate

/**
 * A camper's profile, keyed by the device it was created on.
 *
 * @property id the device ID of the entrant
 * @property name the entrant's display name
 * @property email the entrant's contact email
 * @property phoneNumber the entrant's phone number, may be blank
 * @property profileImageUrl download URL of the entrant's profile photo, if they have one
 * @property reservations the entrant's reservations
 * @property notificationsEnabled master switch for notifications
 * @property lotteryNotifications whether to send lottery notifications
 * @property reservationNotifications whether to send reservation notifications
 */
data class Entrant(
    val id: String = "",
    val name: String = "",
    val email: String = "",
    val phoneNumber: String = "",
    val profileImageUrl: String? = null,
    val reservations: List<Reservation> = emptyList(),
    val notificationsEnabled: Boolean = true,
    val lotteryNotifications: Boolean = true,
    val reservationNotifications: Boolean = false
) {
    /** The first letter of the first two names, e.g. "Casey Clarke" -> "CC". */
    @get:Exclude
    val initials: String
        get() = name.split(" ").filter { it.isNotBlank() }.take(2)
            .joinToString("") { it.first().uppercase() }

    /** Reservations that check out today or later. */
    val activeReservations: List<Reservation>
        get() {
            val today = LocalDate.now()
            return reservations.filter { !it.checkOut.isBefore(today)}
        }

    /** Reservations that checked out before today. */
    val pastReservations: List<Reservation>
        get() {
            val today = LocalDate.now()
            return reservations.filter { it.checkOut.isBefore(today)}
        }
}
