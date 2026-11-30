package com.example.cortex_camping.repository

import androidx.compose.runtime.mutableStateListOf
import com.example.cortex_camping.model.LOTTERY_TIME_ZONE
import com.example.cortex_camping.model.Lottery
import com.example.cortex_camping.model.LotteryEntry
import com.example.cortex_camping.model.LotteryStatus
import com.example.cortex_camping.model.Reservation
import com.google.firebase.Firebase
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.Transaction
import com.google.firebase.firestore.firestore
import java.time.LocalDate
import java.time.LocalDateTime

/**
 * Manages lottery data in Firestore: creating and updating lotteries, entering and leaving
 * them, managing waitlists, and converting lotteries to and from Firestore documents.
 */
class LotteryRepository {

    private val db = Firebase.firestore
    private val lotteriesRef = db.collection("lotteries")

    private val campsitesRef = db.collection("campsite")

    private val reservationsRef = db.collection("reservations")

    private val nightsRef = db.collection("bookedNights")

    private val _lotteries = mutableStateListOf<Lottery>()

    /** All lotteries, kept up to date from Firestore. */
    val lotteries: List<Lottery>
        get() = _lotteries

    init {
        lotteriesRef.addSnapshotListener { snapshot, error ->
            if (error != null) return@addSnapshotListener
            _lotteries.clear()
            snapshot?.documents?.forEach { document ->
                val lottery = document.data?.let {
                    documentToLottery(document.id, it)
                }
                if (lottery != null) {
                    _lotteries.add(lottery)
                }
            }
        }
    }

    /**
     * Creates a lottery, or updates it if it already has an id.
     *
     * @param lottery the lottery to save
     * @param editorCampsites every campsite the creator owns, so other owners' campsites are kept
     * @param onResult called when done
     */
    fun saveLottery(
        lottery: Lottery,
        editorCampsites: Set<String>,
        onResult: (String?) -> Unit = {}
    ) {
        if (lottery.id.isBlank()) {
            createLottery(lottery.copy(id = lotteriesRef.document().id), onResult)
            return
        }

        // a lottery can come with its own id, so only edit if it's already saved
        lotteriesRef.document(lottery.id).get()
            .addOnSuccessListener { document ->
                if (document.exists()) {
                    editLottery(lottery, editorCampsites, onResult)
                } else {
                    createLottery(lottery, onResult)
                }
            }
            .addOnFailureListener {
                onResult(it.message ?: "Could not save lottery.")
            }
    }

    /**
     * Saves a new lottery to Firestore.
     *
     * @param lottery the lottery to create
     * @param onResult called when done
     */
    private fun createLottery(lottery: Lottery, onResult: (String?) -> Unit) {
        lotteriesRef.document(lottery.id).set(lotteryToMap(lottery))
            .addOnSuccessListener {
                onResult(null)
            }
            .addOnFailureListener {
                onResult(it.message ?: "Could not save lottery.")
            }
    }

    /**
     * Applies the owner's edits to a running lottery.
     *
     * @param edited the lottery with the new settings
     * @param editorCampsites every campsite the creator owns
     * @param onResult called when done
     */
    private fun editLottery(
        edited: Lottery,
        editorCampsites: Set<String>,
        onResult: (String?) -> Unit
    ) {
        updateLottery(edited.id, onResult) { lottery ->
            check(lottery.status == LotteryStatus.ONGOING) {
                "This lottery is already over."
            }
            check(lottery.isCreator(edited.ownerId)) {
                "Only the owner who created this lottery can change its settings."
            }
            check(edited.capacity >= lottery.entries.size) {
                "${lottery.entries.size} people have entered, so the capacity can't be lower than that."
            }
            val updated = lottery.withSettingsFrom(edited, editorCampsites)
            check(updated.waitlist.size <= updated.waitlistLimit) {
                "${updated.waitlist.size} people are on the waitlist, so it can't be smaller than that."
            }
            check(updated.entryCampsiteId in editorCampsites && updated.entryCampsiteId in updated.campsiteIds) {
                "Choose another of your campsites to feature before taking this one out."
            }
            check(updated.campsiteIds.isNotEmpty()) {
                "A lottery needs at least one campsite."
            }
            updated
        }
    }

    /**
     * The creator pulls out before the draw, which cancels the whole lottery for every owner
     * and entrant. A cancelled lottery is never drawn.
     *
     * @param lotteryId the lottery to cancel
     * @param creatorId the owner cancelling, who has to be the lottery's creator
     * @param onResult called when done
     */
    fun cancelLottery(
        lotteryId: String,
        creatorId: String,
        onResult: (String?) -> Unit = {}
    ) {
        updateLottery(lotteryId, onResult) { lottery ->
            check(lottery.isCreator(creatorId)) {
                "Only the owner who created this lottery can cancel it."
            }
            check(lottery.status == LotteryStatus.ONGOING) {
                if (lottery.status == LotteryStatus.CANCELLED) "This lottery is already cancelled."
                else "The draw has already happened, so this lottery can't be cancelled."
            }
            lottery.copy(status = LotteryStatus.CANCELLED)
        }
    }

    /**
     * The creator invites another owner to list their campsites in the lottery.
     *
     * @param lotteryId the lottery to share
     * @param creatorId the owner sending the invite, who has to be the lottery's creator
     * @param inviteeId the owner being invited
     * @param onResult called when done
     */
    fun inviteOwner(
        lotteryId: String,
        creatorId: String,
        inviteeId: String,
        onResult: (String?) -> Unit = {}
    ) {
        updateLottery(lotteryId, onResult) { lottery ->
            check(lottery.isCreator(creatorId)) {
                "Only the owner who created this lottery can invite other owners."
            }
            check(lottery.status != LotteryStatus.CANCELLED) {
                "This lottery was cancelled."
            }
            check(inviteeId != creatorId) {
                "You can't invite yourself."
            }
            check(!lottery.isOwner(inviteeId)) {
                "That owner is already part of this lottery."
            }
            check(!lottery.isInvited(inviteeId)) {
                "That owner has already been invited."
            }
            lottery.copy(invitedOwnerIds = lottery.invitedOwnerIds + inviteeId)
        }
    }

    /**
     * An invited owner accepts or declines. Accepting lets them add their campsites.
     *
     * @param lotteryId the lottery they were invited to
     * @param ownerId the invited owner
     * @param accept true to join, false to decline
     * @param onResult called when done
     */
    fun respondToInvite(
        lotteryId: String,
        ownerId: String,
        accept: Boolean,
        onResult: (String?) -> Unit = {}
    ) {
        updateLottery(lotteryId, onResult) { lottery ->
            check(lottery.isInvited(ownerId) && lottery.status != LotteryStatus.CANCELLED) {
                "This invite is no longer open."
            }
            lottery.copy(
                ownerIds = if (accept) lottery.allOwnerIds + ownerId else lottery.allOwnerIds,
                invitedOwnerIds = lottery.invitedOwnerIds - ownerId
            )
        }
    }

    /**
     * Sets which of one owner's campsites are listed in the lottery. Other owners' campsites stay.
     *
     * @param lotteryId the lottery to change
     * @param ownerId the owner whose campsites these are
     * @param owned every campsite that owner has
     * @param chosen the campsites they want listed
     * @param onResult called when done
     */
    fun setOwnerCampsites(
        lotteryId: String,
        ownerId: String,
        owned: Set<String>,
        chosen: Set<String>,
        onResult: (String?) -> Unit = {}
    ) {
        updateLottery(lotteryId, onResult) { lottery ->
            check(lottery.isOwner(ownerId)) {
                "You're not part of this lottery."
            }
            check(lottery.status != LotteryStatus.CANCELLED) {
                "This lottery was cancelled."
            }
            check(chosen.all { it in owned }) {
                "You can only list your own campsites."
            }
            val updated = lottery.withOwnerCampsites(owned, chosen)
            check(lottery.entryCampsiteId in updated.campsiteIds) {
                "That's the lottery's featured campsite, so only its creator can replace it."
            }
            updated
        }
    }

    /**
     * Takes an owner out of the lottery along with their campsites, or cancels their invite.
     * The creator can remove anyone else, and any other owner can remove themselves.
     *
     * @param lotteryId the lottery to change
     * @param requesterId the owner asking
     * @param ownerId the owner being removed
     * @param owned every campsite the removed owner has
     * @param onResult called when done
     */
    fun removeOwner(
        lotteryId: String,
        requesterId: String,
        ownerId: String,
        owned: Set<String>,
        onResult: (String?) -> Unit = {}
    ) {
        updateLottery(lotteryId, onResult) { lottery ->
            check(!lottery.isCreator(ownerId)) {
                "The owner who created the lottery can't be removed from it."
            }
            check(lottery.isCreator(requesterId) || requesterId == ownerId) {
                "Only the owner who created this lottery can remove other owners."
            }
            check(lottery.isOwner(ownerId) || lottery.isInvited(ownerId)) {
                "That owner isn't part of this lottery."
            }
            val updated = lottery.withOwnerCampsites(owned, emptySet())
            check(lottery.entryCampsiteId in updated.campsiteIds) {
                "That's the lottery's featured campsite, so only its creator can replace it."
            }
            updated.copy(
                ownerIds = lottery.allOwnerIds - ownerId,
                invitedOwnerIds = lottery.invitedOwnerIds - ownerId
            )
        }
    }

    /**
     * Enters someone into a lottery.
     *
     * @param lotteryId the lottery to enter
     * @param entry the person and their campsite
     * @param onResult called when done
     */
    fun enterLottery(
        lotteryId: String,
        entry: LotteryEntry,
        onResult: (String?) -> Unit = {}
    ) {
        updateLottery(lotteryId, onResult) { lottery ->
            check(lottery.status == LotteryStatus.ONGOING) {
                "This lottery is already over."
            }
            check(lottery.isRegistrationOpen()) {
                "This lottery is currently not accepting entries."
            }
            check(lottery.entryFor(entry.userId) == null &&
                    !lottery.isWaitlisted(entry.userId)) {
                "You have already in this lottery."
            }
            check(!lottery.isFull) {
                "This lottery is full. Join the waitlist instead."
            }
            lottery.copy(entries = lottery.entries + entry.copy(campsiteId = lottery.entryCampsiteId))
        }
    }

    /**
     * Removes someone from a lottery. The first person on the waitlist takes their spot.
     *
     * @param lotteryId the lottery to leave
     * @param userId the person leaving
     * @param onResult called when done
     */
    fun leaveLottery(
        lotteryId: String,
        userId: String,
        onResult: (String?) -> Unit = {}
    ) {
        updateLottery(lotteryId, onResult) { lottery ->
            check(lottery.status == LotteryStatus.ONGOING) {
                "This lottery is already over"
            }
            val remainingEntries =
                lottery.entries.filterNot { it.userId == userId }
            check(remainingEntries.size < lottery.entries.size) {
                "You are yet to be entered into this lottery."
            }
            val firstWaiting = lottery.waitlist.firstOrNull()

            lottery.copy(
                entries = if (firstWaiting != null) {
                    remainingEntries + firstWaiting
                } else {
                    remainingEntries
                },
                waitlist = if (firstWaiting != null) {
                    lottery.waitlist.drop(1)
                } else {
                    lottery.waitlist
                }
            )
        }
    }


    /**
     * Adds someone to a full lottery's waitlist.
     *
     * @param lotteryId the lottery to wait for
     * @param entry the person and their campsite
     * @param onResult called when done
     */
    fun joinWaitlist(
        lotteryId: String,
        entry: LotteryEntry,
        onResult: (String?) -> Unit = {}
    ) {
        updateLottery(lotteryId, onResult) { lottery ->
            check(lottery.status == LotteryStatus.ONGOING) {
                "This lottery is already over."
            }

            check(lottery.isRegistrationOpen()) {
                "This lottery is not currently accepting entries."
            }

            check(lottery.isFull) {
                "There is still room in this lottery. Enter it directly."
            }

            check(lottery.hasWaitlist) {
                "The waitlist is not available."
            }

            check(lottery.entryFor(entry.userId) == null &&
                    !lottery.isWaitlisted(entry.userId)) {
                "You have already joined this waitlist."
            }

            check(lottery.waitlist.size < lottery.waitlistLimit) {
                "The waitlist is full."
            }

            lottery.copy(waitlist = lottery.waitlist + entry.copy(campsiteId = lottery.entryCampsiteId))
        }
    }

    /**
     * Removes someone from a lottery's waitlist.
     *
     * @param lotteryId the lottery they're waiting for
     * @param userId the person leaving
     * @param onResult called when done
     */
    fun leaveWaitlist(
        lotteryId: String,
        userId: String,
        onResult: (String?) -> Unit = {}
    ) {
        updateLottery(lotteryId, onResult) { lottery ->
            val remaining =
                lottery.waitlist.filterNot { it.userId == userId }
            check(remaining.size < lottery.waitlist.size) {
                "You are not on this waitlist."
            }
            lottery.copy(waitlist = remaining)
        }
    }

    /**
     * A winner books their stay: picks one of the lottery's campsites and their dates.
     * Everything happens in one transaction, so if any night was just taken by someone else
     * nothing is saved and the win stays open.
     *
     * @param lotteryId the lottery that was won
     * @param reservation the stay the winner picked
     * @param onResult called when done, with an error message or null
     */
    fun claimWin(
        lotteryId: String,
        reservation: Reservation,
        onResult: (String?) -> Unit = {}
    ) {
        if (lotteryId.isBlank()) {
            onResult("Invalid lottery ID.")
            return
        }
        val lotteryDoc = lotteriesRef.document(lotteryId)
        val reservationDoc = reservationsRef.document(reservation.bookingId)

        db.runTransaction { transaction ->
            val lottery = transaction.readLottery(lotteryDoc)

            check(lottery.hasOpenOffer(reservation.userId)) {
                "You don't have an open offer for this lottery."
            }
            check(reservation.campsiteId in lottery.campsiteIds) {
                "That campsite isn't part of this lottery."
            }
            check(reservation.nights in 1..lottery.nights) {
                "Pick a stay of up to ${lottery.nights} nights."
            }
            check(!reservation.checkIn.isBefore(lottery.stayFrom) &&
                    !reservation.checkOut.isAfter(lottery.stayUntil)) {
                "Those dates are outside this lottery's stay window."
            }
            check(!reservation.checkIn.isBefore(LocalDate.now(LOTTERY_TIME_ZONE))) {
                "That check-in date has already passed."
            }

            // the campsite's own availability: its open window and the nights the owner blocked off
            val campsiteData = transaction.get(campsitesRef.document(reservation.campsiteId)).data
                ?: throw IllegalStateException("That campsite no longer exists.")
            val availability = campsiteData["availability"] as? Map<*, *>
            fun dateOf(key: String) = (availability?.get(key) as? String)
                ?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
            val availableFrom = dateOf("availableFrom")
            val availableUntil = dateOf("availableUntil")
            val blocked = (availability?.get("unavailableDates") as? List<*>)
                ?.filterIsInstance<String>()?.toSet() ?: emptySet()

            check((availableFrom == null || !reservation.checkIn.isBefore(availableFrom)) &&
                    (availableUntil == null || !reservation.checkOut.isAfter(availableUntil))) {
                "The campsite isn't open for those dates."
            }
            val nights = (0 until reservation.nights).map { i ->
                reservation.checkIn.plusDays(i.toLong())
            }
            check(nights.none { it.toString() in blocked }) {
                "The owner has blocked some of those nights."
            }

            // other reservations: every booked night has a lock document, so if one exists
            // someone else already has that night. All reads must happen before the first write.
            val lockDocs = nights.map { night ->
                night to nightsRef.document(
                    ReservationRepository.nightId(reservation.campsiteId, night)
                )
            }
            lockDocs.forEach { (_, doc) ->
                check(!transaction.get(doc).exists()) {
                    "Some of those nights were just booked. Please pick different dates."
                }
            }

            lockDocs.forEach { (night, doc) ->
                transaction.set(
                    doc,
                    mapOf(
                        "campsiteId" to reservation.campsiteId,
                        "date" to night.toString(),
                        "bookingId" to reservation.bookingId
                    )
                )
            }
            transaction.set(reservationDoc, ReservationRepository.toMap(reservation))
            transaction.update(
                lotteryDoc,
                mapOf("claimedIds" to FieldValue.arrayUnion(reservation.userId))
            )
            null
        }
            .addOnSuccessListener { onResult(null) }
            .addOnFailureListener { onResult(it.message ?: "Something went wrong.") }
    }

    /**
     * Moves the draw time to now. The drawLottery Cloud Function then draws the lottery and
     * notifies everyone within a few seconds.
     *
     * @param lotteryId the lottery to draw
     * @param onResult called when done, with an error message or null
     */
    fun drawNow(lotteryId: String, onResult: (String?) -> Unit = {}) {
        if (lotteryId.isBlank()) {
            onResult("Invalid lottery ID.")
            return
        }
        val lotteryDoc = lotteriesRef.document(lotteryId)

        db.runTransaction { transaction ->
            val now = LocalDateTime.now(LOTTERY_TIME_ZONE)
            val lottery = transaction.readLottery(lotteryDoc)
            check(lottery.status == LotteryStatus.ONGOING) {
                "This lottery has already been drawn."
            }
            check(lottery.canRunDraw(now)) {
                "Entry is still open, so the draw can't run yet."
            }
            transaction.update(lotteryDoc, "drawAt", now.toString())
            null
        }
            .addOnSuccessListener { onResult(null) }
            .addOnFailureListener { onResult(it.message ?: "Something went wrong.") }
    }

    /**
     * A winner gives their win up, which also releases every campsite in the lottery.
     *
     * @param lotteryId the lottery that was won
     * @param userId the winner declining
     * @param onResult called when done, with an error message or null
     */
    fun declineWin(
        lotteryId: String,
        userId: String,
        onResult: (String?) -> Unit = {}
    ) {
        if (lotteryId.isBlank()) {
            onResult("Invalid lottery ID.")
            return
        }
        val lotteryDoc = lotteriesRef.document(lotteryId)

        db.runTransaction { transaction ->
            val lottery = transaction.readLottery(lotteryDoc)
            check(lottery.hasOpenOffer(userId)) {
                "There's no open offer to decline."
            }
            transaction.update(
                lotteryDoc,
                mapOf("declinedIds" to FieldValue.arrayUnion(userId))
            )
            null
        }
            .addOnSuccessListener { onResult(null) }
            .addOnFailureListener { onResult(it.message ?: "Something went wrong.") }
    }

    /** Reads a lottery inside a transaction, failing the transaction if it's missing or unreadable. */
    private fun Transaction.readLottery(document: DocumentReference): Lottery {
        val snapshot = get(document)
        val data = snapshot.data
            ?: throw IllegalStateException("Lottery not found.")
        return documentToLottery(snapshot.id, data)
            ?: throw IllegalStateException("Could not read lottery.")
    }

    /**
     * Reads a lottery, applies [update] to it and saves the result in one transaction. [update]
     * can throw (e.g. with `check`) to abort, and its message is passed to [onResult].
     *
     * @param lotteryId the lottery to change
     * @param onResult called when done, with an error message or null
     * @param update builds the new lottery from the current one
     */
    private fun updateLottery(
        lotteryId: String,
        onResult: (String?) -> Unit,
        update: (Lottery) -> Lottery
    ) {
        if (lotteryId.isBlank()) {
            onResult("Invalid lottery ID.")
            return
        }

        val document = lotteriesRef.document(lotteryId)

        db.runTransaction { transaction ->

            val snapshot = transaction.get(document)

            val data = snapshot.data
                ?: throw IllegalStateException("Lottery not found.")

            val current = documentToLottery(snapshot.id, data)
                ?: throw IllegalStateException("Could not read lottery.")

            val updated = update(current)

            transaction.set(document, lotteryToMap(updated))
            null
        }
            .addOnSuccessListener {
                onResult(null)
            }
            .addOnFailureListener {
                onResult(it.message ?: "Something went wrong.")
            }
    }

    /**
     * Converts a lottery to a Firestore map. Dates are saved as strings.
     *
     * @param lottery the lottery to convert
     * @return the fields to save
     */
    private fun lotteryToMap(lottery: Lottery): Map<String, Any> {
        return mapOf(
            "id" to lottery.id,
            "ownerId" to lottery.ownerId,
            "ownerIds" to lottery.allOwnerIds,
            "invitedOwnerIds" to lottery.invitedOwnerIds,
            "name" to lottery.name,
            "campsiteIds" to lottery.campsiteIds,
            "featuredCampsiteId" to lottery.featuredCampsiteId,
            "status" to lottery.status.name,
            "capacity" to lottery.capacity,
            "winners" to lottery.winners,
            "waitlistCapacity" to lottery.waitlistCapacity,
            "entries" to lottery.entries.map { entryToMap(it) },
            "waitlist" to lottery.waitlist.map { entryToMap(it) },
            "winnerIds" to lottery.winnerIds,
            "opensAt" to lottery.opensAt.toString(),
            "closesAt" to lottery.closesAt.toString(),
            "drawAt" to lottery.drawAt.toString(),
            "stayFrom" to lottery.stayFrom.toString(),
            "stayUntil" to lottery.stayUntil.toString(),
            "nights" to lottery.nights,
            "claimedIds" to lottery.claimedIds,
            "declinedIds" to lottery.declinedIds
        )
    }

    /**
     * Converts an entry to a Firestore map.
     *
     * @param entry the entry to convert
     * @return the fields to save
     */
    private fun entryToMap(entry: LotteryEntry): Map<String, String> {
        return mapOf(
            "userId" to entry.userId,
            "campsiteId" to entry.campsiteId
        )
    }

    /**
     * Builds a lottery from a Firestore document.
     *
     * @param id the document id
     * @param data the document fields
     * @return the lottery, or null if it can't be read
     */
    private fun documentToLottery(
        id: String,
        data: Map<String, Any?>
    ): Lottery? {
        return try {
            Lottery(
                id = id,
                ownerId = data["ownerId"] as? String ?: "",
                ownerIds = (data["ownerIds"] as? List<*>)
                    ?.filterIsInstance<String>() ?: emptyList(),
                invitedOwnerIds = (data["invitedOwnerIds"] as? List<*>)
                    ?.filterIsInstance<String>() ?: emptyList(),
                name = data["name"] as? String ?: "",
                campsiteIds = (data["campsiteIds"] as? List<*>)
                    ?.filterIsInstance<String>() ?: emptyList(),
                featuredCampsiteId = data["featuredCampsiteId"] as? String ?: "",
                status = (data["status"] as? String)
                    ?.let { LotteryStatus.valueOf(it) }
                    ?: LotteryStatus.ONGOING,
                capacity = (data["capacity"] as? Number)?.toInt() ?: 50,
                winners = (data["winners"] as? Number)?.toInt() ?: 3,
                waitlistCapacity =
                    (data["waitlistCapacity"] as? Number)?.toInt() ?: 0,
                entries = readEntries(data["entries"]),
                waitlist = readEntries(data["waitlist"]),
                winnerIds = (data["winnerIds"] as? List<*>)
                    ?.filterIsInstance<String>() ?: emptyList(),
                opensAt = LocalDateTime.parse(
                    data["opensAt"] as? String
                        ?: LocalDateTime.now().toString()
                ),
                closesAt = LocalDateTime.parse(
                    data["closesAt"] as? String
                        ?: LocalDateTime.now().plusDays(1).toString()
                ),
                drawAt = LocalDateTime.parse(
                    data["drawAt"] as? String
                        ?: LocalDateTime.now().plusDays(2).toString()
                ),
                stayFrom = LocalDate.parse(
                    data["stayFrom"] as? String
                        ?: LocalDate.now().plusMonths(1).toString()
                ),
                stayUntil = LocalDate.parse(
                    data["stayUntil"] as? String
                        ?: LocalDate.now().plusMonths(2).toString()
                ),
                nights = (data["nights"] as? Number)?.toInt() ?: 2,
                claimedIds = (data["claimedIds"] as? List<*>)
                    ?.filterIsInstance<String>() ?: emptyList(),
                declinedIds = (data["declinedIds"] as? List<*>)
                    ?.filterIsInstance<String>() ?: emptyList()
            )
        } catch (e: Exception) {
            null
        }
    }

    /**
     * Reads lottery entries from a Firestore field.
     *
     * @param value the raw field
     * @return the entries, or an empty list
     */
    private fun readEntries(value: Any?): List<LotteryEntry> {
        return (value as? List<*>)
            ?.mapNotNull { item ->
                val entry = item as? Map<*, *> ?: return@mapNotNull null

                LotteryEntry(
                    userId = entry["userId"] as? String ?: "",
                    campsiteId = entry["campsiteId"] as? String ?: ""
                )
            } ?: emptyList()
    }
}
