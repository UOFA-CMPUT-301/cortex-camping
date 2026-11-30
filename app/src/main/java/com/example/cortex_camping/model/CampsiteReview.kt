package com.example.cortex_camping.model

import java.time.LocalDate

/**
 * One camper's review of a stay, as shown on a campsite's reviews page.
 *
 * @property bookingId the reviewed stay's booking ID, unique per stay
 * @property author the camper's name
 * @property stars the star rating, 1 to 5
 * @property text the written review, blank if they only left stars
 * @property stayEnd the stay's check-out date
 */
data class CampsiteReview(
    val bookingId: String,
    val author: String,
    val stars: Int,
    val text: String,
    val stayEnd: LocalDate
)