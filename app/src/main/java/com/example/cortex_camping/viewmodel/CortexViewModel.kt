package com.example.cortex_camping.viewmodel

import android.app.Application
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import com.example.cortex_camping.model.AppNotification
import com.example.cortex_camping.model.NotificationKind
import com.example.cortex_camping.model.NotificationTarget
import com.example.cortex_camping.model.Campsite
import com.example.cortex_camping.model.CampsiteOwner
import com.example.cortex_camping.model.Entrant
import com.example.cortex_camping.model.Lottery
import com.example.cortex_camping.model.Message
import com.example.cortex_camping.model.Reservation
import com.example.cortex_camping.model.ReservationStatus
import com.example.cortex_camping.ui.screens.admin.CommunicationLog
import com.example.cortex_camping.ui.screens.admin.LogType
import com.example.cortex_camping.ui.screens.admin.ManagedUser
import com.example.cortex_camping.ui.screens.owner.GuestReservation
import com.example.cortex_camping.util.DeviceUtils
import com.example.cortex_camping.util.ImageUtils
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.time.LocalDate
import com.example.cortex_camping.model.LotteryEntry
import com.example.cortex_camping.model.LotteryStatus
import com.example.cortex_camping.repository.LotteryRepository
import com.example.cortex_camping.repository.MessageRepository
import com.example.cortex_camping.repository.CampsiteImageRepository
import com.example.cortex_camping.repository.CampsiteRepository
import com.example.cortex_camping.repository.ReservationRepository
import java.util.UUID
import com.example.cortex_camping.repository.AdminModerationRepository
import com.example.cortex_camping.repository.EntrantRepository
import com.example.cortex_camping.repository.NotificationRepository
import com.example.cortex_camping.model.ReservationNotifications
import com.example.cortex_camping.model.CampsiteRating
import com.example.cortex_camping.model.past
import com.example.cortex_camping.model.upcoming
import com.example.cortex_camping.model.Admin
import com.example.cortex_camping.model.AdminRepository
import com.example.cortex_camping.repository.CampsiteOwnerRepository
import com.example.cortex_camping.model.CampsiteReview
import com.google.firebase.firestore.firestore

enum class Role(val label: String) { User("Camper"), Owner("Campsite owner"), Admin("Admin") }

class CortexViewModel(application: Application) : AndroidViewModel(application) {

    val deviceId: String = DeviceUtils.getDeviceId(application)


    private val entrantRepository = EntrantRepository()
    private val ownerRepository = CampsiteOwnerRepository()
    private val adminRepository = AdminRepository()
    private val campsiteRepository = CampsiteRepository()
    private val imageRepository = CampsiteImageRepository()
    private val moderationRepository = AdminModerationRepository()

    override fun onCleared() {
        moderationRepository.close()
        super.onCleared()
    }

    private val reservationRepository = ReservationRepository()
    private val notificationRepository = NotificationRepository()

    // false until the entrant, owner and admin repositories have loaded,
    // otherwise the app picks its start screen before it knows who the user is
    val isLoaded: Boolean get() = entrantRepository.loaded && ownerRepository.loaded && adminRepository.loaded

    var role by mutableStateOf(Role.User)

    // Owner/profile startup routing is still handled separately.
    fun startingRole(): Role = Role.User

    // Current user

    // looks up deviceId in the entrant database
    val entrant: Entrant? get() = entrantRepository.entrants.firstOrNull { it.id == deviceId }

    // looks up deviceId in the owner database
    val owner: CampsiteOwner? get() = ownerRepository.owners.firstOrNull { it.id == deviceId }

    // looks up deviceId in the admin database
    val admin: Admin? get() = adminRepository.admins.firstOrNull { it.id == deviceId }

    val hasAdminProfile: Boolean get() = admin != null

    val isAdmin: Boolean get() = role == Role.Admin

    val availableRoles: List<Role> get() = RoleAccess.availableRoles(isRegistered, hasAdminProfile, owner != null)

    val canLogIn: Boolean get() = RoleAccess.canLogIn(isRegistered, hasAdminProfile, owner != null)
    val adminError: String? get() = moderationRepository.error

    val isRegistered: Boolean get() = entrant != null

    fun entrantName(id: String): String = entrantRepository.entrants
        .firstOrNull { it.id == id }
        ?.name
        ?.takeIf { it.isNotBlank() }
        ?: "Camper"

    // Moderation profiles provide owner names on the admin browse screens.
    fun ownerName(id: String): String = managedUsers.firstOrNull { it.isOwner && it.id == id }?.name ?: "Campsite owner"

    // Campsites

    val campsites: List<Campsite> get() = campsiteRepository.campsites

    fun campsite(id: String): Campsite? = campsites.firstOrNull { it.campsiteId == id }

    // nights the owner don't allow plus nights already booked are taken
    fun takenDates(campsite: Campsite): Set<LocalDate> =
        campsite.availability.unavailableDates + reservationRepository.bookedDates(campsite.campsiteId)

    // check-in dates a winner is allowed to book after winning
    fun openCheckIns(lottery: Lottery, campsite: Campsite): List<LocalDate> =
        lottery.availableCheckIns(
            takenDates(campsite),
            maxOf(campsite.availability.availableFrom, LocalDate.now()),
            campsite.availability.availableUntil
        )

    // Profile

    // saves entrant data to the database, using deviceID as their id
    fun register(name: String, email: String, phone: String, image: String? = null, onImageError: (String) -> Unit = {}) {
        val newEntrant = Entrant(
            id = deviceId,
            name = name,
            email = email,
            phoneNumber = phone,
        )
        entrantRepository.saveOrUpdateEntrant(deviceId, newEntrant)
        if (image != null) saveProfile(newEntrant, newEntrant, image, onSaved = {}, onError = onImageError)
    }

    // updates user profile in firebase
    fun updateProfile(
        name: String,
        email: String,
        phone: String,
        image: String?,
        onSaved: () -> Unit = {},
        onError: (String) -> Unit = {},
    ) {
        val current = entrant ?: return
        val updated = current.copy(name = name, email = email, phoneNumber = phone)
        saveProfile(current, updated, image, onSaved, onError)
    }

    /**
     * Saves the profile along with its picture. A new photo is uploaded first, and if that fails
     * nothing is saved and [onError] is called. The old picture is deleted once it's replaced
     * or removed.
     */
    private fun saveProfile(current: Entrant, updated: Entrant, image: String?, onSaved: () -> Unit, onError: (String) -> Unit) {
        val name = updated.name
        val email = updated.email
        val stored = current.profileImageUrl

        // function to update owner profile if the entrant has one
        fun updateOwnerIfExists() {
            val db = com.google.firebase.Firebase.firestore
            db.collection("owners").document(deviceId).get().addOnSuccessListener { doc ->
                if (doc.exists()) {
                    db.collection("owners").document(deviceId).update(
                        mapOf("name" to name, "email" to email)
                    )
                }
            }
        }

        when (val change = ProfileImageChange.between(stored, image)) {
            ProfileImageChange.Keep -> {
                entrantRepository.saveOrUpdateEntrant(deviceId, updated.copy(profileImageUrl = stored)) { error ->
                    if (error == null) updateOwnerIfExists()
                }
                onSaved()
            }
            ProfileImageChange.Remove -> {
                entrantRepository.saveOrUpdateEntrant(deviceId, updated.copy(profileImageUrl = null)) { error ->
                    if (error == null) {
                        imageRepository.delete(stored)
                        updateOwnerIfExists()
                    }
                }
                onSaved()
            }
            is ProfileImageChange.Upload -> viewModelScope.launch {
                val jpeg = try {
                    ImageUtils.encodeAsJpeg(getApplication(), change.uri)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.e("CortexViewModel", "Couldn't read profile picture", e)
                    onError("Couldn't use that picture. Nothing was saved, please pick a different one.")
                    return@launch
                }
                val uploaded = try {
                    imageRepository.uploadProfileImage(deviceId, jpeg)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.e("CortexViewModel", "Couldn't upload profile picture", e)
                    onError("Couldn't upload your picture. Nothing was saved, please try again.")
                    return@launch
                }
                entrantRepository.saveOrUpdateEntrant(deviceId, updated.copy(profileImageUrl = uploaded)) { error ->
                    if (error == null) {
                        imageRepository.delete(stored)
                        updateOwnerIfExists()
                    } else {
                        imageRepository.delete(uploaded)
                    }
                }
                onSaved()
            }
        }
    }

    // saves the entrant's notification settings
    fun updatePrefs(updated: Entrant) {
        entrantRepository.saveOrUpdateEntrant(deviceId, updated)
    }

    fun ensureEntrant() {
        RoleAccess.entrantFor(deviceId, entrant, admin)?.let { entrantRepository.saveOrUpdateEntrant(deviceId, it) }
    }

    // deletes user profile from firebase
    fun deleteProfile() {
        val image = entrant?.profileImageUrl
        entrantRepository.deleteEntrant(deviceId)
        imageRepository.delete(image)
    }

    // Reservations (entrant)

    private val myReservations: List<Reservation>
        get() = reservationRepository.reservations.filter { it.userId == deviceId }

    // the entrant's active reservations
    val upcomingReservations: List<Reservation>
        get() = myReservations.upcoming()

    // the entrant's past reservations
    val pastReservations: List<Reservation>
        get() = myReservations.past()

    // lotteries the entrant won but hasn't picked dates for yet
    val bookingOffers: List<Lottery>
        get() = lotteryRepository.lotteries.filter { it.hasOpenOffer(deviceId) }

    fun offerCampsite(lottery: Lottery): Campsite? = lottery.entryFor(deviceId)?.campsiteId?.let(::campsite)

    // books the win: the winner picks one of the lottery's campsites and their dates.
    // The other campsites in the lottery are simply not taken.
    // TODO: let the owner know
    fun chooseDates(
        lottery: Lottery,
        campsiteId: String,
        checkIn: LocalDate,
        checkOut: LocalDate,
        onResult: (String?) -> Unit = {}
    ) {
        val site = campsite(campsiteId)
        val reservation = Reservation(
            bookingId = UUID.randomUUID().toString(),
            campsiteId = campsiteId,
            userId = deviceId,
            lotteryId = lottery.id,
            checkIn = checkIn,
            checkOut = checkOut,
            campsiteName = site?.name.orEmpty()
        )
        // check so the user gets an instant message; claimWin re-checks everything on the server
        if (site != null && (0 until reservation.nights).any { checkIn.plusDays(it.toLong()) in takenDates(site) }) {
            onResult("Some of those nights are already taken.")
            return
        }
        lotteryRepository.claimWin(lottery.id, reservation) { error ->
            if (error == null) {
                notificationRepository.send(
                    ReservationNotifications.confirmed(reservation, site?.name ?: "your campsite")
                )
            }
            onResult(error)
        }    }

    // give the lottery win up
    fun declineOffer(lottery: Lottery, onResult: (String?) -> Unit = {}) {
        lotteryRepository.declineWin(lottery.id, deviceId, onResult)
    }

    // marks the reservation cancelled and frees its nights, then sends the entrant
    // TODO: let the owner know
    fun cancelReservation(reservation: Reservation, onResult: (String?) -> Unit = {}) {
        reservationRepository.cancel(reservation, deviceId) { error ->
            if (error == null) {
                val name = campsite(reservation.campsiteId)?.name ?: "your campsite"
                notificationRepository.send(ReservationNotifications.cancelled(reservation, name))
            }
            onResult(error)
        }
    }

    // saves the rating on the reservation and updates the campsite's average (US 01.13.01)
    fun rate(reservation: Reservation, stars: Int, review: String = "", onResult: (String?) -> Unit = {}) {
        val current = reservationRepository.reservations.firstOrNull { it.bookingId == reservation.bookingId }
        if (current == null) { onResult("We couldn't find that reservation."); return }
        val problem = CampsiteRating.problem(current, stars, review, LocalDate.now(), deviceId)
        if (problem != null) { onResult(problem); return }
        reservationRepository.rate(current, deviceId, stars, review, onResult)
    }

    // reviews shown on a campsite's page, newest stay first
    fun reviewsFor(campsiteId: String): List<CampsiteReview> =
        reservationRepository.reservations
            .filter { it.campsiteId == campsiteId && it.rating != 0 }
            .sortedByDescending { it.checkOut }
            .map { CampsiteReview(it.bookingId, entrantName(it.userId), it.rating, it.review, it.checkOut) }
    // Lotteries (entrant)

    // lotteries the entrant has entered
    val myLotteries: List<Lottery>
        get() = lotteryRepository.lotteries.filter {
        it.entryFor(deviceId) != null
    }

    private val lotteryRepository = LotteryRepository()
    private val messageRepository = MessageRepository()

    // lotteries a winner could book this campsite through, cancelled ones left out
    fun lotteriesFor(campsiteId: String): List<Lottery> =
        lotteryRepository.lotteries.filter {
            campsiteId in it.campsiteIds && it.status != LotteryStatus.CANCELLED
        }

    // enters the lottery through its featured campsite, whichever campsite page the camper is on
    fun enterLottery(
        lottery: Lottery,
        onResult: (String?) -> Unit = {}
    ) {
        lotteryRepository.enterLottery(
            lottery.id,
            LotteryEntry(deviceId, lottery.entryCampsiteId),
            onResult
        )
    }

    // leave a lotto
    fun leaveLottery(
        lottery: Lottery,
        onResult: (String?) -> Unit = {}
    ) {
        lotteryRepository.leaveLottery(
            lottery.id,
            deviceId,
            onResult
        )
    }

    // joins a waitlist if there is room
    fun joinWaitlist(
        lottery: Lottery,
        onResult: (String?) -> Unit = {}
    ) {
        lotteryRepository.joinWaitlist(
            lottery.id,
            LotteryEntry(deviceId, lottery.entryCampsiteId),
            onResult
        )
    }

    // removes an entrant from the waitlist
    fun leaveWaitlist(
        lottery: Lottery,
        onResult: (String?) -> Unit = {}
    ) {
        lotteryRepository.leaveWaitlist(
            lottery.id,
            deviceId,
            onResult
        )
    }

    // Owner

    fun ensureOwner() {
        RoleAccess.ownerFor(deviceId, owner, entrant, admin)?.let { ownerRepository.saveOrUpdateOwner(deviceId, it) }
    }

    val myCampsites: List<Campsite>
        get() = campsiteRepository.campsites.filter { it.ownerId == deviceId }

    // lotteries this owner created or was invited to and accepted
    val ownerLotteries: List<Lottery>
        get() = lotteryRepository.lotteries.filter { it.isOwner(deviceId) }

    // lotteries other owners invited this owner to that they haven't answered yet
    val lotteryInvites: List<Lottery>
        get() = lotteryRepository.lotteries.filter { it.isInvited(deviceId) && it.status != LotteryStatus.CANCELLED }

    private fun campsiteIdsOf(ownerId: String): Set<String> =
        campsiteRepository.campsites.filter { it.ownerId == ownerId }.map { it.campsiteId }.toSet()

    // name of an owner from their profile, falling back to their email
    fun trailAuthorName(id: String): String =
        entrantRepository.entrants.firstOrNull { it.id == id }?.name?.takeIf { it.isNotBlank() }
            ?: ownerRepository.owners.firstOrNull { it.id == id }?.name?.takeIf { it.isNotBlank() }
            ?: "Camper"

    fun lotteryOwnerName(id: String): String = ownerRepository.owners.firstOrNull { it.id == id }
        ?.let { it.name.ifBlank { it.email } }
        ?.takeIf { it.isNotBlank() }
        ?: "Campsite owner"

    private fun notifyOwner(recipientId: String, title: String, body: String) {
        notificationRepository.send(
            AppNotification(
                recipientId = recipientId,
                senderId = deviceId,
                kind = NotificationKind.LOTTERY_UPDATED,
                title = title,
                body = body,
                link = "View lotteries →",
                target = NotificationTarget.OWNER_LOTTERIES,
                forOwner = true
            )
        )
    }

    // the creator pulls out before the draw: the lottery is cancelled and everyone in it is told
    fun cancelLottery(lottery: Lottery, onResult: (String?) -> Unit = {}) {
        lotteryRepository.cancelLottery(lottery.id, deviceId) { error ->
            if (error == null) {
                (lottery.entries + lottery.waitlist).map { it.userId }.filter { it.isNotBlank() }.distinct().forEach { userId ->
                    notificationRepository.send(
                        AppNotification(
                            recipientId = userId,
                            senderId = deviceId,
                            kind = NotificationKind.CANCELLED,
                            title = "${lottery.name} was cancelled",
                            body = "The campsite owner cancelled this lottery, so there won't be a draw.",
                            link = "View lotteries →",
                            campsiteId = lottery.entryCampsiteId,
                            target = NotificationTarget.MY_LOTTERIES
                        )
                    )
                }
                (lottery.allOwnerIds + lottery.invitedOwnerIds).filter { it != deviceId }.distinct().forEach {
                    notifyOwner(it, "${lottery.name} was cancelled", "${lotteryOwnerName(deviceId)} cancelled this shared lottery before the draw.")
                }
            }
            onResult(error)
        }
    }

    // invites the owner registered with [email] to list their campsites in the lottery
    fun inviteOwner(lottery: Lottery, email: String, onResult: (String?) -> Unit = {}) {
        val invitee = ownerRepository.owners.firstOrNull { it.email.trim().equals(email.trim(), ignoreCase = true) }
        if (email.isBlank() || invitee == null) {
            onResult("No campsite owner is registered with that email.")
            return
        }
        lotteryRepository.inviteOwner(lottery.id, deviceId, invitee.id) { error ->
            if (error == null) {
                notifyOwner(
                    invitee.id,
                    "Lottery invite",
                    "${lotteryOwnerName(deviceId)} invited you to list your campsites in ${lottery.name}."
                )
            }
            onResult(error)
        }
    }

    fun respondToInvite(lottery: Lottery, accept: Boolean, onResult: (String?) -> Unit = {}) {
        lotteryRepository.respondToInvite(lottery.id, deviceId, accept) { error ->
            if (error == null) {
                notifyOwner(
                    lottery.ownerId,
                    if (accept) "Lottery invite accepted" else "Lottery invite declined",
                    "${lotteryOwnerName(deviceId)} ${if (accept) "accepted" else "declined"} your invite to ${lottery.name}."
                )
            }
            onResult(error)
        }
    }

    // sets which of this owner's campsites are listed in the lottery
    fun setMyLotteryCampsites(lottery: Lottery, chosen: Set<String>, onResult: (String?) -> Unit = {}) {
        lotteryRepository.setOwnerCampsites(lottery.id, deviceId, campsiteIdsOf(deviceId), chosen, onResult)
    }

    // the creator removes an owner or cancels their invite, or an owner leaves
    fun removeLotteryOwner(lottery: Lottery, ownerId: String, onResult: (String?) -> Unit = {}) {
        lotteryRepository.removeOwner(lottery.id, deviceId, ownerId, campsiteIdsOf(ownerId), onResult)
    }

    fun hasOngoingLottery(campsite: Campsite): Boolean =
        lotteriesFor(campsite.campsiteId).any { it.status == LotteryStatus.ONGOING }

    // Include every guest's reservation at any campsite owned by this device.
    val ownerReservations: List<GuestReservation>
        get() {
            val campsiteIds = myCampsites.map { it.campsiteId }.toSet()
            return reservationRepository.reservations
                .filter { it.campsiteId in campsiteIds }
                .map { GuestReservation(it, entrantName(it.userId)) }
        }

    /**
     * Uploads a newly picked photo to Firebase Storage, then writes the campsite with its URL. If
     * the photo can't be read or uploaded, [onError] gets a message and nothing is saved: a
     * device-local Uri is useless in Firestore. Photos that predate Firebase Storage are moved
     * there the next time their campsite is saved.
     */
    fun saveCampsite(campsite: Campsite, onSaved: () -> Unit = {}, onError: (String) -> Unit = {}) {
        val campsiteId = campsite.campsiteId.ifBlank { UUID.randomUUID().toString() }
        val ownerId = campsite.ownerId.ifBlank { deviceId }
        val base = campsite.copy(campsiteId = campsiteId, ownerId = ownerId)
        val image = base.imageUrl
        val storedInDocument = ImageUtils.decodeDataUri(image)

        if (image == null || (storedInDocument == null && !ImageUtils.isLocalUri(image))) {
            campsiteRepository.addCampsite(base)
            onSaved()
            return
        }

        fun fail(message: String, error: Exception) {
            Log.e("CortexViewModel", "$message (campsite $campsiteId)", error)
            // an image that was already saved like this shouldn't block other edits
            if (image == campsite(campsiteId)?.imageUrl) {
                campsiteRepository.addCampsite(base)
                onSaved()
            } else {
                onError(message)
            }
        }

        viewModelScope.launch {
            val jpeg = try {
                storedInDocument ?: ImageUtils.encodeAsJpeg(getApplication(), image)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                fail("Couldn't use that image. Nothing was saved, please pick a different one.", e)
                return@launch
            }
            val uploaded = try {
                imageRepository.upload(campsiteId, jpeg)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                fail("Couldn't upload the image. Nothing was saved, please try again.", e)
                return@launch
            }
            val replaced = campsite(campsiteId)?.imageUrl
            // whichever photo the campsite doesn't end up using is deleted
            campsiteRepository.addCampsite(base.copy(imageUrl = uploaded)) { error ->
                imageRepository.delete(if (error == null) replaced else uploaded)
            }
            onSaved()
        }
    }

    // rejects a guest's reservation and tells them why. A lottery win with stay dates left
    // opens again so they can choose new dates
    fun rejectReservation(item: GuestReservation, reason: String, onResult: (String?) -> Unit = {}) {
        val reservation = item.reservation
        reservationRepository.reject(reservation, deviceId, reason) { error, winReopened ->
            if (error == null) {
                notificationRepository.send(
                    ReservationNotifications.rejected(
                        reservation.copy(status = ReservationStatus.REJECTED, rejectionReason = reason.trim()),
                        campsite(reservation.campsiteId)?.name ?: "your campsite",
                        winReopened
                    ).copy(senderId = deviceId)
                )
            }
            onResult(error)
        }
    }

    // create the lottery (blank id) or save the changes. ownerId is whoever is saving, which
    // the repository checks against the creator on an edit
    fun saveLottery(lottery: Lottery, onResult: (String?) -> Unit = {}) {
        lotteryRepository.saveLottery(
            lottery.copy(ownerId = deviceId),
            campsiteIdsOf(deviceId),
            onResult
        )
    }

    // Send one in-app notification per waitlisted user.
    fun notifyWaitlist(lottery: Lottery) {
        lottery.waitlist.filter { it.userId.isNotBlank() }.distinctBy { it.userId }.forEach { entry ->
            notificationRepository.send(
                AppNotification(
                    recipientId = entry.userId,
                    senderId = deviceId,
                    kind = NotificationKind.LOTTERY_UPDATED,
                    title = "Lottery waitlist update",
                    body = "You are on the waitlist for ${lottery.name}. Check the lottery for the latest details.",
                    link = "View lottery →",
                    campsiteId = entry.campsiteId,
                    target = NotificationTarget.CAMPSITE_LOTTERY,
                    forOwner = false
                )
            )
        }
    }

    fun runDraw(lottery: Lottery, onResult: (String?) -> Unit = {}) {
        lotteryRepository.drawNow(lottery.id, onResult)
    }

    fun bookedDates(campsite: Campsite): Set<LocalDate> = takenDates(campsite)

    // Notifications

    // notifications sent to this device as an entrant, newest first
    val myNotifications: List<AppNotification>
        get() = notificationRepository.notifications
            .filter { it.recipientId == deviceId && !it.forOwner }
            .sortedByDescending { it.sentAt }

    // Notifications received in the owner role, newest first.
    val ownerReceived: List<AppNotification>
        get() = notificationRepository.notifications
            .filter { it.recipientId == deviceId && it.forOwner }
            .sortedByDescending { it.sentAt }

    // Notifications this owner sent to entrants, including waitlist updates.
    val ownerSent: List<AppNotification>
        get() = notificationRepository.notifications
            .filter { it.senderId == deviceId && !it.forOwner }
            .sortedByDescending { it.sentAt }

    val unreadCount: Int get() = myNotifications.count { !it.read }
    val ownerUnreadCount: Int get() = ownerReceived.count { !it.read }


    // marks these notifications as read, skipping ones that already are
    fun markRead(notifications: List<AppNotification>) {
        notificationRepository.markRead(notifications.filter { !it.read }.map { it.id })
    }

    fun notificationsCsv(notifications: List<AppNotification>): String = buildString {
        appendLine("title,detail,link,sent,read")
        notifications.forEach { n ->
            appendLine(listOf(n.title, n.body, n.link, n.sentAt.toString(), n.read.toString())
                .joinToString(",") { "\"" + it.replace("\"", "\"\"") + "\"" })
        }
    }

    // Chat

    // One latest message per campsite/entrant conversation, scoped to the current role.
    fun chats(asOwner: Boolean): List<Message> {
        val sites = campsites.associateBy { it.campsiteId }
        return messageRepository.messages.filter { message ->
            val site = sites[message.campsiteId]
            site != null && if (asOwner) site.ownerId == deviceId else message.entrantId == deviceId
        }.groupBy { it.campsiteId to it.entrantId }
            .values.map { messages -> messages.maxBy { it.sentAt } }
            .sortedByDescending { it.sentAt }
    }

    // TODO: messages between this entrant and the campsite's owner, oldest first
    fun conversation(campsiteId: String, entrantId: String): List<Message> =
        messageRepository.conversation(campsiteId, entrantId)

    // Use the same notification path as owner waitlist updates after the message saves.
    fun sendMessage(campsiteId: String, entrantId: String, text: String) {
        val site = campsite(campsiteId) ?: return
        val senderId = deviceId
        val body = text.trim()
        if (body.isEmpty() || entrantId.isBlank() || senderId.isBlank()) return
        if (senderId != entrantId && senderId != site.ownerId) return
        val forOwner = if (entrantId == site.ownerId) role != Role.Owner else senderId == entrantId
        val recipientId = if (forOwner) site.ownerId else entrantId
        if (recipientId.isBlank()) return
        val senderName = if (forOwner) entrantName(senderId) else lotteryOwnerName(senderId)
        messageRepository.sendMessage(
            campsiteId = campsiteId,
            entrantId = entrantId,
            senderId = senderId,
            text = body,
            onSent = {
                notificationRepository.send(
                    AppNotification(
                        recipientId = recipientId,
                        senderId = senderId,
                        kind = NotificationKind.MESSAGE,
                        title = "New message from $senderName",
                        body = body,
                        link = "Open chat →",
                        campsiteId = campsiteId,
                        target = NotificationTarget.CHAT,
                        forOwner = forOwner
                    )
                )
            }
        )
    }

    // Admin

    val ratedReservations: List<Reservation>
        get() = reservationRepository.reservations.filter { it.rating != 0 }
            .sortedByDescending { it.checkOut }

    fun deleteReview(reservation: Reservation, onResult: (String?) -> Unit) {
        if (!isAdmin) {
            onResult("Switch to the admin role to remove ratings.")
            return
        }
        moderationRepository.deleteReview(reservation.bookingId, reservation.rating, onResult)
    }

    // Profiles displayed by the admin user browser.
    val managedUsers: List<ManagedUser> get() = moderationRepository.users

    // Delete the selected role's profile, preserving independent records.
    fun deleteUser(user: ManagedUser, onResult: (String?) -> Unit) {
        moderationRepository.deleteUser(user, onResult)
    }

    // Completion callbacks report the server result to the confirmation flow.
    fun deleteCampsite(campsite: Campsite, onResult: (String?) -> Unit) {
        moderationRepository.deleteCampsite(campsite.campsiteId, campsite.name) { error ->
            if (error == null) imageRepository.delete(campsite.imageUrl)
            onResult(error)
        }
    }

    val campsitesWithImages: List<Campsite> get() = campsites.filter { !it.imageUrl.isNullOrBlank() }

    // Remove only the reviewed image, without overwriting campsite edits.
    fun deleteImage(campsite: Campsite, onResult: (String?) -> Unit) {
        moderationRepository.deleteImage(campsite.campsiteId, campsite.imageUrl) { error ->
            if (error == null) imageRepository.delete(campsite.imageUrl)
            onResult(error)
        }
    }

    // Both repositories expose live state, so the admin log updates as activity arrives.
    val communicationLogs: List<CommunicationLog>
        get() {
            val messages = messageRepository.messages.map { message ->
                message.sentAt to CommunicationLog(
                    id = "message-${message.id.ifBlank { "${message.campsiteId}-${message.entrantId}-${message.sentAt}" }}",
                    type = LogType.Message,
                    subject = "Campsite ${message.campsiteId}",
                    route = "Room ${message.campsiteId}/${message.entrantId}",
                    meta = "Sender ${message.senderId} · Entrant ${message.entrantId} · ${message.sentAt}",
                    message = message.text
                )
            }
            val notifications = notificationRepository.notifications.map { notification ->
                notification.sentAt to CommunicationLog(
                    id = "notification-${notification.id}",
                    type = LogType.Notification,
                    subject = notification.title,
                    route = "Sender ${notification.senderId.ifBlank { "System" }} · Recipient ${notification.recipientId}",
                    meta = "${if (notification.forOwner) "Owner" else "Camper"} · ${notification.kind} · ${notification.sentAt} · ${if (notification.read) "Read" else "Unread"}",
                    message = notification.body
                )
            }
            return (messages + notifications)
                .sortedByDescending { it.first }
                .map { it.second }
        }
}
