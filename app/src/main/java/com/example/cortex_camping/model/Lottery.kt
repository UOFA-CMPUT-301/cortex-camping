package com.example.cortex_camping.model

import com.google.firebase.firestore.Exclude
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/** Lottery times are Edmonton times, matching TIME_ZONE in functions/lib/draw.js. */
val LOTTERY_TIME_ZONE: ZoneId = ZoneId.of("America/Edmonton")

/**
 * Checks whether a winner can still book at least one night before [stayUntil].
 *
 * @param stayUntil the last day of the lottery's stay window
 * @param today today's date in [LOTTERY_TIME_ZONE]
 * @return true while at least one night before [stayUntil] is still ahead
 */
fun hasStayDatesLeft(stayUntil: LocalDate, today: LocalDate = LocalDate.now(LOTTERY_TIME_ZONE)): Boolean =
    !today.plusDays(1).isAfter(stayUntil)

/** [Lottery.waitlistCapacity] value for a waitlist that anyone can join. */
const val NO_WAITLIST_LIMIT = -1

/** Where a lottery is in its lifecycle. */
enum class LotteryStatus(val label: String) {
    ONGOING("Ongoing"),
    FINALIZED("Finalized"), // the draw has happened
    CANCELLED("Cancelled") // the creator pulled out before the draw
}

/** How a lottery turned out for one entrant. */
enum class LotteryOutcome(val label: String) {
    ENTERED("Entered"), // still waiting for the draw
    WON("Won"),
    LOST("Lost"),
    CANCELLED("Cancelled") // the lottery was cancelled before the draw
}

/**
 * One entrant's spot in a lottery or its waitlist.
 *
 * @property userId the entrant
 * @property campsiteId the lottery's featured campsite they entered through; a winner can
 * still book any campsite in the lottery
 */
data class LotteryEntry(
    val userId: String = "",
    val campsiteId: String = ""
)

/**
 * A lottery that gives winners the chance to book a stay at one of its campsites.
 *
 * @property id Firestore document ID
 * @property ownerId the owner who created the lottery and controls its settings
 * @property ownerIds every owner listing campsites in it, the creator included
 * @property invitedOwnerIds owners who were invited and haven't answered yet
 * @property name the lottery's name
 * @property campsiteIds every campsite in the lottery; these can come from several owners
 * @property featuredCampsiteId the creator's campsite campers enter through
 * @property status where the lottery is in its lifecycle
 * @property capacity max number of entries in the draw
 * @property winners how many entries get picked
 * @property waitlistCapacity 0 means the waitlist is off, [NO_WAITLIST_LIMIT] means it has no cap
 * @property entries entries in the draw
 * @property waitlist waitlisted entries, first in line first
 * @property winnerIds users picked in the draw
 * @property opensAt when entry opens
 * @property closesAt when entry closes
 * @property drawAt when the draw runs
 * @property stayFrom start of the window winners pick their dates in
 * @property stayUntil end of the window winners pick their dates in
 * @property nights length of the stay a winner gets
 * @property claimedIds winners who picked a campsite and dates
 * @property declinedIds winners who declined after winning
 */
data class Lottery(
    val id: String = "",
    val ownerId: String = "",
    val ownerIds: List<String> = emptyList(),
    val invitedOwnerIds: List<String> = emptyList(),
    val name: String = "",
    val campsiteIds: List<String> = emptyList(),
    val featuredCampsiteId: String = "",
    val status: LotteryStatus = LotteryStatus.ONGOING,
    val capacity: Int = 50,
    val winners: Int = 3,
    val waitlistCapacity: Int = 0,
    val entries: List<LotteryEntry> = emptyList(),
    val waitlist: List<LotteryEntry> = emptyList(),
    val winnerIds: List<String> = emptyList(),
    val opensAt: LocalDateTime = LocalDateTime.now(),
    val closesAt: LocalDateTime = LocalDateTime.now().plusDays(1),
    val drawAt: LocalDateTime = LocalDateTime.now().plusDays(2),
    val stayFrom: LocalDate = LocalDate.now().plusMonths(1),
    val stayUntil: LocalDate = LocalDate.now().plusMonths(2),
    val nights: Int = 2,
    val claimedIds: List<String> = emptyList(),
    val declinedIds: List<String> = emptyList()
) {
    /** Every owner in the lottery; lotteries saved before [ownerIds] existed only have [ownerId]. */
    @get:Exclude
    val allOwnerIds: List<String>
        get() = (listOf(ownerId) + ownerIds).filter { it.isNotBlank() }.distinct()

    /**
     * The only campsite campers can enter through. Lotteries saved before featured campsites
     * existed use their first campsite.
     */
    @get:Exclude
    val entryCampsiteId: String
        get() = featuredCampsiteId.ifBlank { campsiteIds.firstOrNull().orEmpty() }

    /** True when the draw has no room for more entries. */
    @get:Exclude
    val isFull: Boolean
        get() = entries.size >= capacity

    /** True if the lottery has a waitlist. */
    @get:Exclude
    val hasWaitlist: Boolean
        get() = waitlistCapacity != 0

    /** True if the waitlist has a cap. */
    @get:Exclude
    val hasWaitlistLimit: Boolean
        get() = waitlistCapacity != NO_WAITLIST_LIMIT

    /** The most people the waitlist can hold. */
    @get:Exclude
    val waitlistLimit: Int
        get() = if (hasWaitlistLimit) waitlistCapacity else Int.MAX_VALUE

    /** Waitlist size for display, e.g. "3/20", or just "3" when there's no cap. */
    @get:Exclude
    val waitlistSummary: String
        get() = if (hasWaitlistLimit) "${waitlist.size}/$waitlistCapacity" else "${waitlist.size}"

    /** What's stopping the owner from saving these settings, null if they're fine. */
    @get:Exclude
    val settingsError: String?
        get() = when {
            entryCampsiteId !in campsiteIds -> "Choose a featured campsite."
            capacity < 1 -> "Lottery capacity must be at least 1."
            winners < 1 -> "A lottery needs at least 1 winner."
            winners > capacity -> "There can't be more winners than lottery entries."
            nights < 1 -> "Stays must be at least 1 night."
            !closesAt.isAfter(opensAt) -> "Entry has to close after it opens."
            drawAt.isBefore(closesAt) -> "The draw can't be before entry closes."
            !stayUntil.isAfter(stayFrom) -> "Stays need to end after they start."
            stayFrom.isBefore(drawAt.toLocalDate()) -> "Stays can't start before the draw."
            ChronoUnit.DAYS.between(stayFrom, stayUntil) < nights -> "The stay period is too short for $nights nights."
            else -> null
        }

    /**
     * Checks whether entrants can join right now.
     *
     * @param now the current time
     * @return true if the lottery is ongoing and [now] is between [opensAt] and [closesAt]
     */
    fun isRegistrationOpen(now: LocalDateTime = LocalDateTime.now()): Boolean =
        status == LotteryStatus.ONGOING && !now.isBefore(opensAt) && !now.isAfter(closesAt)

    /** True if [ownerId] created this lottery. */
    fun isCreator(ownerId: String): Boolean = ownerId == this.ownerId

    /** True if [ownerId] lists campsites in this lottery. */
    fun isOwner(ownerId: String): Boolean = ownerId in allOwnerIds

    /** True if [ownerId] has an invite they haven't answered yet. */
    fun isInvited(ownerId: String): Boolean = ownerId in invitedOwnerIds

    /**
     * Swaps one owner's campsites for [chosen] and leaves every other owner's campsites alone.
     *
     * @param owned every campsite that owner has; anything in [chosen] outside it is ignored
     * @param chosen the campsites the owner wants in the lottery
     * @return a copy of this lottery with the owner's campsites replaced
     */
    fun withOwnerCampsites(owned: Set<String>, chosen: Collection<String>): Lottery = copy(
        campsiteIds = campsiteIds.filter { it !in owned || it in chosen } +
            chosen.filter { it in owned && it !in campsiteIds }.distinct()
    )

    /**
     * Puts the creator's edits on top of the live lottery, so anyone who joined while the form
     * was open stays in, and so do the other owners and their campsites. If the capacity went
     * up, the waitlist moves into the new slots. If the featured campsite changed, everyone's
     * entry moves to the new one.
     *
     * @param edited the lottery as the creator saved it in the form
     * @param editorCampsites every campsite the creator owns
     * @return the merged lottery
     */
    fun withSettingsFrom(
        edited: Lottery,
        editorCampsites: Set<String> = campsiteIds.toSet() + edited.campsiteIds
    ): Lottery {
        val freeSlots = (edited.capacity - entries.size).coerceAtLeast(0)
        val entryCampsite = edited.entryCampsiteId
        fun List<LotteryEntry>.movedToEntry() = map { it.copy(campsiteId = entryCampsite) }
        return edited.copy(
            id = id,
            ownerId = ownerId,
            ownerIds = ownerIds,
            invitedOwnerIds = invitedOwnerIds,
            campsiteIds = withOwnerCampsites(editorCampsites, edited.campsiteIds).campsiteIds,
            featuredCampsiteId = entryCampsite,
            status = status,
            entries = (entries + waitlist.take(freeSlots)).movedToEntry(),
            waitlist = waitlist.drop(freeSlots).movedToEntry(),
            winnerIds = winnerIds
        )
    }

    /**
     * Checks whether the draw can run.
     *
     * @param now the current time in [LOTTERY_TIME_ZONE]
     * @return true if the lottery is ongoing and entry has closed
     */
    fun canRunDraw(now: LocalDateTime = LocalDateTime.now(LOTTERY_TIME_ZONE)): Boolean =
        status == LotteryStatus.ONGOING && now.isAfter(closesAt)

    /** The entry [userId] has in the draw, or null if they aren't in it. */
    fun entryFor(userId: String): LotteryEntry? = entries.firstOrNull { it.userId == userId }

    /** True if [userId] is on the waitlist. */
    fun isWaitlisted(userId: String): Boolean = waitlist.any { it.userId == userId }

    /** [userId]'s place on the waitlist: 1 for the first person, 0 if they're not on it. */
    fun waitlistPosition(userId: String): Int = waitlist.indexOfFirst { it.userId == userId } + 1

    /** True if [userId] was picked in the draw. */
    fun hasWon(userId: String): Boolean = userId in winnerIds

    /** True while a winner still has to either book dates or decline. */
    fun hasOpenOffer(userId: String): Boolean = hasWon(userId) && userId !in claimedIds && userId !in declinedIds

    /**
     * Finds every check-in date where a full stay fits inside the stay window and none of its
     * nights are taken.
     *
     * @param taken booked nights; a stay from the 5th to the 7th uses the nights of the 5th and 6th
     * @param openFrom start of the campsite's own availability window, which can be narrower than the stay window
     * @param openUntil end of the campsite's own availability window
     * @return the possible check-in dates, earliest first
     */
    fun availableCheckIns(
        taken: Set<LocalDate>,
        openFrom: LocalDate = LocalDate.MIN,
        openUntil: LocalDate = LocalDate.MAX
    ): List<LocalDate> {
        val first = if (openFrom.isAfter(stayFrom)) openFrom else stayFrom
        val last = if (openUntil.isBefore(stayUntil)) openUntil else stayUntil
        return generateSequence(first) { it.plusDays(1) }
            .takeWhile { !it.plusDays(nights.toLong()).isAfter(last) }
            .filter { start -> (0 until nights).none { start.plusDays(it.toLong()) in taken } }
            .toList()
    }

    /** How the lottery turned out for [userId]. */
    fun outcomeFor(userId: String): LotteryOutcome = when {
        status == LotteryStatus.CANCELLED -> LotteryOutcome.CANCELLED
        hasWon(userId) -> LotteryOutcome.WON
        status == LotteryStatus.FINALIZED -> LotteryOutcome.LOST
        else -> LotteryOutcome.ENTERED
    }
}
