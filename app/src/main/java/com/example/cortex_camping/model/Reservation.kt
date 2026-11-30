package com.example.cortex_camping.model

import com.google.firebase.firestore.Exclude
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** Where a reservation stands. */
enum class ReservationStatus(val label: String) {
    CONFIRMED("Confirmed"),
    PENDING("Pending"),
    CANCELLED("Cancelled"), // the camper cancelled it
    REJECTED("Rejected") // the campsite owner rejected it
}

/**
 * A booked stay at a campsite.
 *
 * @property bookingId unique ID of the booking
 * @property campsiteId the campsite booked
 * @property userId the entrant who booked
 * @property checkIn the first night of the stay
 * @property checkOut the day the entrant leaves
 * @property guests how many people are staying
 * @property status where the reservation stands
 * @property rating the entrant's star rating, 0 if they haven't rated the stay yet
 * @property review the optional written review, blank if the user only left stars
 * @property lotteryId the lottery this stay was won in, blank if it wasn't from a lottery
 * @property rejectionReason the owner's optional reason, only set when the reservation was rejected
 * @property campsiteName the campsite's name at the time of booking
 */
data class Reservation(
    val bookingId: String = "",
    val campsiteId: String = "",
    val userId: String = "",
    val checkIn: LocalDate = LocalDate.now(),
    val checkOut: LocalDate = LocalDate.now(),
    val guests: Int = 1,
    val status: ReservationStatus = ReservationStatus.CONFIRMED,
    val rating: Int = 0,
    val review: String = "",
    val lotteryId: String = "",
    val rejectionReason: String = "",
    val campsiteName: String = ""

) {
    /** True if cancelled by the camper or rejected by the owner, so the nights are free again. */
    @get:Exclude
    val isWithdrawn: Boolean
        get() = status == ReservationStatus.CANCELLED || status == ReservationStatus.REJECTED

    /** Number of nights in the stay. */
    @get:Exclude
    val nights: Int
        get() = ChronoUnit.DAYS.between(checkIn, checkOut).toInt()

    /**
     * Checks whether two stays share at least one night.
     *
     * @param other the reservation to compare against
     * @return true if the two reservations overlap
     */
    fun overlapsWith(other: Reservation): Boolean {
        return checkIn.isBefore(other.checkOut) && checkOut.isAfter(other.checkIn)
    }

    /**
     * Checks whether the reservation is confirmed or pending and hasn't checked out yet.
     *
     * @param today today's date
     */
    fun isActive(today: LocalDate = LocalDate.now()): Boolean =
        (status == ReservationStatus.CONFIRMED || status == ReservationStatus.PENDING) &&
                !checkOut.isBefore(today)

    /**
     * Checks whether the reservation belongs in the history list: finished, cancelled or rejected.
     *
     * @param today today's date
     */
    fun isPast(today: LocalDate = LocalDate.now()): Boolean =
        isWithdrawn || checkOut.isBefore(today)
}

    /** The active reservations in this list, soonest first. */
    fun List<Reservation>.upcoming(today: LocalDate = LocalDate.now()) =
        filter { it.isActive(today) }.sortedBy { it.checkIn }

    /** The finished, cancelled or rejected reservations in this list, most recent first. */
    fun List<Reservation>.past(today: LocalDate = LocalDate.now()) =
        filter { it.isPast(today) }.sortedByDescending { it.checkOut }
