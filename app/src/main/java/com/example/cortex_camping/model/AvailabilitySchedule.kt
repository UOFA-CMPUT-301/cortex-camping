package com.example.cortex_camping.model

import java.time.LocalDate

/**
 * The dates a campsite can be booked.
 *
 * @property availableFrom the first date the campsite can be booked
 * @property availableUntil the last date the campsite can be booked
 * @property unavailableDates individual dates inside the window that are blocked off
 * @throws IllegalArgumentException if [availableUntil] is before [availableFrom]
 */
data class AvailabilitySchedule(
    val availableFrom: LocalDate = LocalDate.now(),
    val availableUntil: LocalDate = LocalDate.now().plusYears(1),
    val unavailableDates: Set<LocalDate> = emptySet()
) {
    init {
        require(!availableUntil.isBefore(availableFrom)) {
            "The end date must be on or after the start date."
        }
    }

    /**
     * Checks whether a single date can be booked.
     *
     * @param date the date to check
     * @return true if [date] is inside the window and not blocked off
     */
    fun isAvailable(date: LocalDate): Boolean {
        return !date.isBefore(availableFrom) &&
                !date.isAfter(availableUntil) &&
                date !in unavailableDates
    }

    /**
     * Checks whether every night of a reservation can be booked. The check-out date
     * itself is not a night of the stay, so it is not checked.
     *
     * @param reservation the reservation to check
     * @return true if every night from check-in up to check-out is available
     */
    fun isReservationAvailable(
        reservation: Reservation
    ): Boolean {
        var date = reservation.checkIn
        while (date.isBefore(reservation.checkOut)) {
            if(!isAvailable(date)) {
                return false
            }
            date = date.plusDays(1)
        }
        return true
    }
}