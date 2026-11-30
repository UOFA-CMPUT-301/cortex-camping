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

/**
 * The role the app is being used as.
 *
 * @property label the name shown to the user
 */
enum class Role(val label: String) { User("Camper"), Owner("Campsite owner"), Admin("Admin") }

/**
 * The app's main view model. Holds the current user's profiles and exposes campsites,
 * reservations, lotteries, messages, notifications and admin moderation to the UI.
 * The user is identified by [deviceId].
 */
class CortexViewModel(application: Application) : AndroidViewModel(application) {

    /** This device's ID, which identifies the user. */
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

    /**
     * False until the entrant, owner and admin repositories have loaded, so the app doesn't
     * pick its start screen before it knows who the user is.
     */
    val isLoaded: Boolean get() = entrantRepository.loaded && ownerRepository.loaded && adminRepository.loaded

    /** The role the app is currently being used as. */
    var role by mutableStateOf(Role.User)

    /** The role the app starts in. Owner and profile startup routing is handled separately. */
    fun startingRole(): Role = Role.User

    // Current user

    /** This device's entrant profile, or null if it has none. */
    val entrant: Entrant? get() = entrantRepository.entrants.firstOrNull { it.id == deviceId }

    /** This device's owner profile, or null if it has none. */
    val owner: CampsiteOwner? get() = ownerRepository.owners.firstOrNull { it.id == deviceId }

    /** This device's admin profile, or null if it has none. */
    val admin: Admin? get() = adminRepository.admins.firstOrNull { it.id == deviceId }

    /** True if this device has an admin profile. */
    val hasAdminProfile: Boolean get() = admin != null

    /** True if the app is being used as an admin. */
    val isAdmin: Boolean get() = role == Role.Admin

    /** The roles this device can log in as. */
    val availableRoles: List<Role> get() = RoleAccess.availableRoles(isRegistered, hasAdminProfile, owner != null)

    /** True if this device has any profile to log in with. */
    val canLogIn: Boolean get() = RoleAccess.canLogIn(isRegistered, hasAdminProfile, owner != null)
    /** The latest error loading user profiles for admins, or null. */
    val adminError: String? get() = moderationRepository.error

    /** True if this device has an entrant profile. */
    val isRegistered: Boolean get() = entrant != null

    /** The name of entrant [id], or "Camper" if unknown. */
    fun entrantName(id: String): String = entrantRepository.entrants
        .firstOrNull { it.id == id }
        ?.name
        ?.takeIf { it.isNotBlank() }
        ?: "Camper"

    /** The name of owner [id] for the admin screens, or "Campsite owner" if unknown. */
    fun ownerName(id: String): String = managedUsers.firstOrNull { it.isOwner && it.id == id }?.name ?: "Campsite owner"

    // Campsites

    /** Every campsite. */
    val campsites: List<Campsite> get() = campsiteRepository.campsites

    /** True once the campsites have loaded, so a missing one really doesn't exist. */
    val campsitesLoaded: Boolean get() = campsiteRepository.loaded

    /** The campsite with [id], or null if it doesn't exist. */
    fun campsite(id: String): Campsite? = campsites.firstOrNull { it.campsiteId == id }

    /** Nights that can't be booked: the ones the owner blocked off plus the ones already booked. */
    fun takenDates(campsite: Campsite): Set<LocalDate> =
        campsite.availability.unavailableDates + reservationRepository.bookedDates(campsite.campsiteId)

    /** The check-in dates a winner of [lottery] can still book at [campsite]. */
    fun openCheckIns(lottery: Lottery, campsite: Campsite): List<LocalDate> =
        lottery.availableCheckIns(
            takenDates(campsite),
            maxOf(campsite.availability.availableFrom, LocalDate.now()),
            campsite.availability.availableUntil
        )

    // Profile

    /**
     * Creates this device's entrant profile.
     *
     * @param image a picked profile picture to upload, or null for none
     * @param onImageError called with a message if the picture couldn't be saved
     */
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

    /**
     * Saves changes to this device's entrant profile, and to its owner profile if it has one.
     *
     * @param image the picture to keep, a newly picked one to upload, or null to remove it
     * @param onSaved called once the save has started
     * @param onError called with a message if a new picture couldn't be read or uploaded
     */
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

        // keeps the owner profile's name and email in step with the entrant profile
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

    /** Saves the entrant's notification settings. */
    fun updatePrefs(updated: Entrant) {
        entrantRepository.saveOrUpdateEntrant(deviceId, updated)
    }

    /** Creates an entrant profile for this device if it should have one but doesn't. */
    fun ensureEntrant() {
        RoleAccess.entrantFor(deviceId, entrant, admin)?.let { entrantRepository.saveOrUpdateEntrant(deviceId, it) }
    }

    /** Deletes this device's entrant profile and its picture. */
    fun deleteProfile() {
        val image = entrant?.profileImageUrl
        entrantRepository.deleteEntrant(deviceId)
        imageRepository.delete(image)
    }

    // Reservations (entrant)

    private val myReservations: List<Reservation>
        get() = reservationRepository.reservations.filter { it.userId == deviceId }

    /** The entrant's active reservations, soonest first. */
    val upcomingReservations: List<Reservation>
        get() = myReservations.upcoming()

    /** The entrant's finished, cancelled and rejected reservations, most recent first. */
    val pastReservations: List<Reservation>
        get() = myReservations.past()

    /** Lotteries the entrant won but hasn't booked or declined yet. */
    val bookingOffers: List<Lottery>
        get() = lotteryRepository.lotteries.filter { it.hasOpenOffer(deviceId) }

    /** The campsite the entrant entered [lottery] through. */
    fun offerCampsite(lottery: Lottery): Campsite? = lottery.entryFor(deviceId)?.campsiteId?.let(::campsite)

    /**
     * Books a lottery win: the winner picks one of the lottery's campsites and their dates.
     * The other campsites in the lottery are simply not taken.
     *
     * @param onResult gets null on success, or an error message
     */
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
        // checked here so the user gets an instant message; claimWin re-checks everything on the server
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

    /**
     * Gives up a lottery win.
     *
     * @param onResult gets null on success, or an error message
     */
    fun declineOffer(lottery: Lottery, onResult: (String?) -> Unit = {}) {
        lotteryRepository.declineWin(lottery.id, deviceId, onResult)
    }

    /**
     * Cancels one of the entrant's reservations, frees its nights and sends the entrant a confirmation.
     *
     * @param onResult gets null on success, or an error message
     */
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

    /**
     * Rates one of the entrant's stays and updates the campsite's average (US 01.13.01).
     *
     * @param stars the rating, from 1 to 5
     * @param review the written review, may be blank
     * @param onResult gets null on success, or why it couldn't be saved
     */
    fun rate(reservation: Reservation, stars: Int, review: String = "", onResult: (String?) -> Unit = {}) {
        val current = reservationRepository.reservations.firstOrNull { it.bookingId == reservation.bookingId }
        if (current == null) { onResult("We couldn't find that reservation."); return }
        val problem = CampsiteRating.problem(current, stars, review, LocalDate.now(), deviceId)
        if (problem != null) { onResult(problem); return }
        reservationRepository.rate(current, deviceId, stars, review, onResult)
    }

    /** The reviews shown on a campsite's page, newest stay first. */
    fun reviewsFor(campsiteId: String): List<CampsiteReview> =
        reservationRepository.reservations
            .filter { it.campsiteId == campsiteId && it.rating != 0 }
            .sortedByDescending { it.checkOut }
            .map { CampsiteReview(it.bookingId, entrantName(it.userId), it.rating, it.review, it.checkOut) }
    // Lotteries (entrant)

    /** Lotteries the entrant has entered. */
    val myLotteries: List<Lottery>
        get() = lotteryRepository.lotteries.filter {
        it.entryFor(deviceId) != null
    }

    private val lotteryRepository = LotteryRepository()
    private val messageRepository = MessageRepository()

    /** Lotteries a winner could book [campsiteId] through, cancelled ones left out. */
    fun lotteriesFor(campsiteId: String): List<Lottery> =
        lotteryRepository.lotteries.filter {
            campsiteId in it.campsiteIds && it.status != LotteryStatus.CANCELLED
        }

    /**
     * Enters the lottery through its featured campsite, whichever campsite page the camper is on.
     *
     * @param onResult gets null on success, or an error message
     */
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

    /**
     * Leaves a lottery; the first person on the waitlist takes the spot.
     *
     * @param onResult gets null on success, or an error message
     */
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

    /**
     * Joins a full lottery's waitlist, if the waitlist has room.
     *
     * @param onResult gets null on success, or an error message
     */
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

    /**
     * Leaves a lottery's waitlist.
     *
     * @param onResult gets null on success, or an error message
     */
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

    /** Creates an owner profile for this device if it should have one but doesn't. */
    fun ensureOwner() {
        RoleAccess.ownerFor(deviceId, owner, entrant, admin)?.let { ownerRepository.saveOrUpdateOwner(deviceId, it) }
    }

    /** Campsites this owner listed. */
    val myCampsites: List<Campsite>
        get() = campsiteRepository.campsites.filter { it.ownerId == deviceId }

    /** Lotteries this owner created, or was invited to and accepted. */
    val ownerLotteries: List<Lottery>
        get() = lotteryRepository.lotteries.filter { it.isOwner(deviceId) }

    /** Lotteries other owners invited this owner to that they haven't answered yet. */
    val lotteryInvites: List<Lottery>
        get() = lotteryRepository.lotteries.filter { it.isInvited(deviceId) && it.status != LotteryStatus.CANCELLED }

    /** IDs of every campsite [ownerId] listed. */
    private fun campsiteIdsOf(ownerId: String): Set<String> =
        campsiteRepository.campsites.filter { it.ownerId == ownerId }.map { it.campsiteId }.toSet()

    /** The name shown on a Trailside clip or comment: the author's entrant name, then owner name, then "Camper". */
    fun trailAuthorName(id: String): String =
        entrantRepository.entrants.firstOrNull { it.id == id }?.name?.takeIf { it.isNotBlank() }
            ?: ownerRepository.owners.firstOrNull { it.id == id }?.name?.takeIf { it.isNotBlank() }
            ?: "Camper"

    /** An owner's name, falling back to their email, then "Campsite owner". */
    fun lotteryOwnerName(id: String): String = ownerRepository.owners.firstOrNull { it.id == id }
        ?.let { it.name.ifBlank { it.email } }
        ?.takeIf { it.isNotBlank() }
        ?: "Campsite owner"

    /** Sends a lottery notification to another owner's owner feed. */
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

    /**
     * The creator pulls out before the draw: the lottery is cancelled and every entrant and
     * owner in it is told.
     *
     * @param onResult gets null on success, or an error message
     */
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

    /**
     * Invites the owner registered with [email] to list their campsites in the lottery, and notifies them.
     *
     * @param onResult gets null on success, or an error message
     */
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

    /**
     * Accepts or declines a lottery invite, and tells the lottery's creator.
     *
     * @param onResult gets null on success, or an error message
     */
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

    /**
     * Sets which of this owner's campsites are listed in the lottery.
     *
     * @param onResult gets null on success, or an error message
     */
    fun setMyLotteryCampsites(lottery: Lottery, chosen: Set<String>, onResult: (String?) -> Unit = {}) {
        lotteryRepository.setOwnerCampsites(lottery.id, deviceId, campsiteIdsOf(deviceId), chosen, onResult)
    }

    /**
     * The creator removes an owner or cancels their invite, or an owner removes themselves.
     *
     * @param onResult gets null on success, or an error message
     */
    fun removeLotteryOwner(lottery: Lottery, ownerId: String, onResult: (String?) -> Unit = {}) {
        lotteryRepository.removeOwner(lottery.id, deviceId, ownerId, campsiteIdsOf(ownerId), onResult)
    }

    /** True if [campsite] is in a lottery that hasn't been drawn yet. */
    fun hasOngoingLottery(campsite: Campsite): Boolean =
        lotteriesFor(campsite.campsiteId).any { it.status == LotteryStatus.ONGOING }

    /** Every guest's reservation at any of this owner's campsites. */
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
     *
     * @param campsite the campsite to save; a blank ID or owner ID is filled in
     * @param onSaved called once the campsite is being written
     * @param onError called with a message if the photo couldn't be read or uploaded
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

    /**
     * Rejects a guest's reservation and tells them why. A lottery win with stay dates left
     * opens again so they can choose new dates.
     *
     * @param reason shown to the guest, may be blank
     * @param onResult gets null on success, or an error message
     */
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

    /**
     * Creates the lottery (blank ID) or saves changes to it. The owner ID is set to whoever
     * is saving, which the repository checks against the creator on an edit.
     *
     * @param onResult gets null on success, or an error message
     */
    fun saveLottery(lottery: Lottery, onResult: (String?) -> Unit = {}) {
        lotteryRepository.saveLottery(
            lottery.copy(ownerId = deviceId),
            campsiteIdsOf(deviceId),
            onResult
        )
    }

    /** Sends one in-app notification to each person on the lottery's waitlist. */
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

    /**
     * Runs the draw now, once entry has closed.
     *
     * @param onResult gets null on success, or an error message
     */
    fun runDraw(lottery: Lottery, onResult: (String?) -> Unit = {}) {
        lotteryRepository.drawNow(lottery.id, onResult)
    }

    /** Nights at [campsite] that can't be booked. Same as [takenDates]. */
    fun bookedDates(campsite: Campsite): Set<LocalDate> = takenDates(campsite)

    // Notifications

    /** Notifications sent to this device as an entrant, newest first. */
    val myNotifications: List<AppNotification>
        get() = notificationRepository.notifications
            .filter { it.recipientId == deviceId && !it.forOwner }
            .sortedByDescending { it.sentAt }

    /** Notifications received in the owner role, newest first. */
    val ownerReceived: List<AppNotification>
        get() = notificationRepository.notifications
            .filter { it.recipientId == deviceId && it.forOwner }
            .sortedByDescending { it.sentAt }

    /** Notifications this owner sent to entrants, including waitlist updates, newest first. */
    val ownerSent: List<AppNotification>
        get() = notificationRepository.notifications
            .filter { it.senderId == deviceId && !it.forOwner }
            .sortedByDescending { it.sentAt }

    /** Unread notifications in the entrant feed. */
    val unreadCount: Int get() = myNotifications.count { !it.read }
    /** Unread notifications in the owner feed. */
    val ownerUnreadCount: Int get() = ownerReceived.count { !it.read }


    /** Marks these notifications as read, skipping ones that already are. */
    fun markRead(notifications: List<AppNotification>) {
        notificationRepository.markRead(notifications.filter { !it.read }.map { it.id })
    }

    /** Exports notifications as CSV with a header row; every field is quoted. */
    fun notificationsCsv(notifications: List<AppNotification>): String = buildString {
        appendLine("title,detail,link,sent,read")
        notifications.forEach { n ->
            appendLine(listOf(n.title, n.body, n.link, n.sentAt.toString(), n.read.toString())
                .joinToString(",") { "\"" + it.replace("\"", "\"\"") + "\"" })
        }
    }

    // Chat

    /**
     * The latest message of each conversation this device is in, newest first.
     *
     * @param asOwner true for conversations about this owner's campsites, false for this entrant's own
     */
    fun chats(asOwner: Boolean): List<Message> {
        val sites = campsites.associateBy { it.campsiteId }
        return messageRepository.messages.filter { message ->
            val site = sites[message.campsiteId]
            site != null && if (asOwner) site.ownerId == deviceId else message.entrantId == deviceId
        }.groupBy { it.campsiteId to it.entrantId }
            .values.map { messages -> messages.maxBy { it.sentAt } }
            .sortedByDescending { it.sentAt }
    }

    /** The messages between an entrant and a campsite's owner, oldest first. */
    fun conversation(campsiteId: String, entrantId: String): List<Message> =
        messageRepository.conversation(campsiteId, entrantId)

    /**
     * Sends a chat message and, once it's saved, notifies the other side. Only the entrant
     * or the campsite's owner can send in a conversation; anything else is ignored.
     */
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

    /** Every stay with a rating, most recent first, for admin review. */
    val ratedReservations: List<Reservation>
        get() = reservationRepository.reservations.filter { it.rating != 0 }
            .sortedByDescending { it.checkOut }

    /**
     * Removes a stay's rating and review. Only works in the admin role.
     *
     * @param onResult gets null on success, or an error message
     */
    fun deleteReview(reservation: Reservation, onResult: (String?) -> Unit) {
        if (!isAdmin) {
            onResult("Switch to the admin role to remove ratings.")
            return
        }
        moderationRepository.deleteReview(reservation.bookingId, reservation.rating, onResult)
    }

    /** Every entrant and owner profile, for the admin user browser. */
    val managedUsers: List<ManagedUser> get() = moderationRepository.users

    /**
     * Deletes one entrant or owner profile. Other records, like the user's campsites and messages, are kept.
     *
     * @param onResult gets null on success, or an error message
     */
    fun deleteUser(user: ManagedUser, onResult: (String?) -> Unit) {
        moderationRepository.deleteUser(user, onResult)
    }

    /**
     * Deletes a campsite and its photo, and cancels its active reservations.
     *
     * @param onResult gets null on success, or an error message
     */
    fun deleteCampsite(campsite: Campsite, onResult: (String?) -> Unit) {
        moderationRepository.deleteCampsite(campsite.campsiteId, campsite.name) { error ->
            if (error == null) imageRepository.delete(campsite.imageUrl)
            onResult(error)
        }
    }

    /** Campsites that have a photo, for admin review. */
    val campsitesWithImages: List<Campsite> get() = campsites.filter { !it.imageUrl.isNullOrBlank() }

    /**
     * Removes a campsite's photo, without overwriting other campsite edits. Fails if the photo
     * changed since the admin reviewed it.
     *
     * @param onResult gets null on success, or an error message
     */
    fun deleteImage(campsite: Campsite, onResult: (String?) -> Unit) {
        moderationRepository.deleteImage(campsite.campsiteId, campsite.imageUrl) { error ->
            if (error == null) imageRepository.delete(campsite.imageUrl)
            onResult(error)
        }
    }

    /** Every message and notification, newest first, for the admin communication log. Updates live. */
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
