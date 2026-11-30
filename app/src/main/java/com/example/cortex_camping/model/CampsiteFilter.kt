package com.example.cortex_camping.model
import java.time.LocalDate
/**
 * Search text and filters the user has chosen on the Browse screen.
 *
 * @property query text matched against a campsite's name, location or tags
 * @property minGuests the group size a campsite must be able to hold
 * @property location only campsites at this exact location match; blank matches any location
 * @property checkIn the first night of the stay, or null if no dates were picked
 * @property checkOut the day the user leaves, or null if no dates were picked
 */
data class CampsiteFilter (
    val query: String = "",
    val minGuests: Int = 0,
    val location: String = "",
    val checkIn: LocalDate? = null,
    val checkOut: LocalDate? = null,
) {

    /**
     * Checks if the campsite matches the search and all the filters.
     *
     * @param campsite the campsite that gets checked
     * @return true if there is a match
     */
    fun matches(campsite: Campsite): Boolean {
        val q = query.trim()
        val queryMatch = q.isBlank() || campsite.name.contains(q, true) ||
                campsite.location.contains(q, true) || campsite.tag.any { it.contains(q, true) }
        val locationMatch = location.isBlank() || campsite.location == location
        return queryMatch && locationMatch && campsite.maxOccupancy >= minGuests && isCampsiteFree(campsite)
    }

    /**
     * Gives back only the campsites that match, in the same order.
     *
     * @param campsites list of all the campsites
     * @return the campsites that match
     */
    fun filterCampsites(campsites: List<Campsite>): List<Campsite> = campsites.filter(::matches)

    /**
     * Checks if the campsite is available for each night of the stay. [checkOut] itself
     * is not checked since the user leaves that day.
     *
     * @param campsite the campsite that gets checked
     * @return true if no dates were picked or if every night is available, false otherwise
     */
    private fun isCampsiteFree(campsite: Campsite): Boolean {
        if (checkIn == null || checkOut == null) return true
        var date: LocalDate = checkIn
        while (date < checkOut) {
            if (!campsite.availability.isAvailable(date)) return false
            date = date.plusDays(1)
        }
        return true
    }
}
