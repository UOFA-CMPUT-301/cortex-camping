package com.example.cortex_camping.model

/**
 * A campsite listed by an owner.
 *
 * @property ownerId the owner who listed the campsite
 * @property campsiteId unique ID of the campsite
 * @property name name of the campsite
 * @property description the owner's description of the campsite
 * @property tag tags describing the campsite; a campsite can have several
 * @property maxOccupancy the most people the campsite can hold
 * @property price price per night, in Canadian dollars
 * @property imageUrl Firebase Storage download URL of the campsite's photo, if it has one
 * @property availability the dates the campsite can be booked
 * @property rating average star rating, 0.0 if it has no ratings
 * @property ratingCount how many ratings [rating] is averaged from
 * @property location address shown on cards, e.g. "Big Bear Lake, CA"
 * @property rules the owner's rules and policies, as plain text
 */
data class Campsite (
    val ownerId: String = "",
    val campsiteId: String = "",
    val name: String = "",
    val description: String = "",
    val tag: List<String> = emptyList(),
    val maxOccupancy: Int = 1,
    val price: Double = 0.0,
    val imageUrl: String? = null,
    val availability: AvailabilitySchedule = AvailabilitySchedule(),
    val rating: Double = 0.0,
    val ratingCount: Int = 0,
    val location: String = "",
    val rules: String = ""
)