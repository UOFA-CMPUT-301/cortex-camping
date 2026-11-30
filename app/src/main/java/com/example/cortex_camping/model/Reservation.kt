package com.example.cortex_camping.model

import com.google.firebase.firestore.Exclude
import java.time.LocalDate
import java.time.temporal.ChronoUnit

enum class ReservationStatus(val label: String) {
    CONFIRMED("Confirmed"),
    PENDING("Pending"),
    CANCELLED("Cancelled"), // the camper cancelled it
    REJECTED("Rejected") // the campsite owner rejected it
}

data class Reservation(
    val bookingId: String = "",
    val campsiteId: String = "",
    val userId: String = "",
    val checkIn: LocalDate = LocalDate.now(),
    val checkOut: LocalDate = LocalDate.now(),
    val guests: Int = 1,
    val status: ReservationStatus = ReservationStatus.CONFIRMED,
    val rating: Int = 0, // 0 means the entrant hasn't rated the stay yet
    val review: String = "", // optional written review, will be blank if the user only leaves stars
    val lotteryId: String = "", // the lottery this stay was won in, blank if it wasn't from a lottery
    val rejectionReason: String = "", // the owner's optional reason, only set when the reservation was rejected
    val campsiteName: String = ""

) {
    // cancelled by the camper or rejected by the owner: the nights are free again
    @get:Exclude
    val isWithdrawn: Boolean
        get() = status == ReservationStatus.CANCELLED || status == ReservationStatus.REJECTED

    @get:Exclude
    val nights: Int
        get() = ChronoUnit.DAYS.between(checkIn, checkOut).toInt()

    fun overlapsWith(other: Reservation): Boolean {
        // this function returns true if two reservations overlap, otherwise false
        return checkIn.isBefore(other.checkOut) && checkOut.isAfter(other.checkIn)
    }

    fun isActive(today: LocalDate = LocalDate.now()): Boolean =
        (status == ReservationStatus.CONFIRMED || status == ReservationStatus.PENDING) &&
                !checkOut.isBefore(today)

    // finished, cancelled or rejected reservations, displayed in the history list
    fun isPast(today: LocalDate = LocalDate.now()): Boolean =
        isWithdrawn || checkOut.isBefore(today)
}

    // list of active reservations, soonest first
    fun List<Reservation>.upcoming(today: LocalDate = LocalDate.now()) =
        filter { it.isActive(today) }.sortedBy { it.checkIn }

    // finished, cancelled or rejected reservations, most recent first
    fun List<Reservation>.past(today: LocalDate = LocalDate.now()) =
        filter { it.isPast(today) }.sortedByDescending { it.checkOut }
