package com.example.cortex_camping.model

import com.google.firebase.firestore.Exclude
import java.time.LocalDate
import java.time.LocalDateTime

/** Decides the icon and colour of a notification row. */
enum class NotificationKind {
    BOOKING_OFFER,
    MESSAGE,
    LOTTERY_UPDATED,
    SUCCESS,
    CANCELLED,
    NEUTRAL,
    REVIEW,
    ALERT
}

/** Where tapping a notification's link takes the user. */
enum class NotificationTarget {
    CHOOSE_DATES,
    CHAT,
    CAMPSITE_LOTTERY,
    MY_RESERVATIONS,
    MY_LOTTERIES,
    BROWSE,
    OWNER_RESERVATIONS,
    OWNER_LOTTERIES,
    OWNER_CAMPSITES,
    NONE
}

/**
 * An in-app notification shown in a user's notification feed.
 *
 * @property id Firestore document ID
 * @property recipientId the user who receives the notification
 * @property senderId the user who sent it, empty when the app sends it (e.g. lottery results)
 * @property kind decides the icon and colour of the row
 * @property title the bold first line
 * @property body the notification text
 * @property link the call to action line, e.g. "View booking →"
 * @property campsiteId the campsite the notification is about, if any
 * @property target where tapping the link takes the user
 * @property sentAt when the notification was sent
 * @property read whether the user has seen it
 * @property forOwner true if it belongs in the owner feed; one device can be both an entrant and an owner
 */
data class AppNotification(
    val id: String = "",
    val recipientId: String = "",
    val senderId: String = "",
    val kind: NotificationKind = NotificationKind.NEUTRAL,
    val title: String = "",
    val body: String = "",
    val link: String = "",
    val campsiteId: String = "",
    val target: NotificationTarget = NotificationTarget.NONE,
    val sentAt: LocalDateTime = LocalDateTime.now(),
    val read: Boolean = false,
    val forOwner: Boolean = false
) {
    /** True if the notification was sent today. */
    @get:Exclude
    val isToday: Boolean
        get() = sentAt.toLocalDate() == LocalDate.now()
}
