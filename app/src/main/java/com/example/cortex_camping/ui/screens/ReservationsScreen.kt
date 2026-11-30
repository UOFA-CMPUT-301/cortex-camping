package com.example.cortex_camping.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.dp
import com.example.cortex_camping.model.Campsite
import com.example.cortex_camping.model.Lottery
import com.example.cortex_camping.model.Reservation
import com.example.cortex_camping.ui.components.BookingOfferCard
import com.example.cortex_camping.ui.components.CortexConfirmDialog
import com.example.cortex_camping.ui.components.CortexHomeTopBar
import com.example.cortex_camping.ui.components.CortexSegmentedToggle
import com.example.cortex_camping.ui.components.DelistedReservationCard
import com.example.cortex_camping.ui.components.PastReservationCard
import com.example.cortex_camping.ui.components.ReservationCard
import com.example.cortex_camping.ui.components.ResultsHeading
import com.example.cortex_camping.ui.theme.CortexTheme
import com.example.cortex_camping.viewmodel.Role
import com.example.cortex_camping.ui.components.ReviewDialog

/**
 * The camper's My Reservations tab. Upcoming shows lottery wins waiting for dates and active
 * reservations; Past shows finished, cancelled and rejected stays, which can be rated.
 * Figma frames "My reservations" and "My Reservations - Past".
 *
 * @param offers lottery wins the camper hasn't booked or declined yet
 * @param offerCampsite the campsite a win was entered through, or null if it no longer exists
 * @param campsite looks up a campsite by ID, or null if it no longer exists
 * @param onRate called with the stay, the stars and the review text
 * @param contentPadding padding from the surrounding scaffold, e.g. for the bottom bar
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReservationsScreen(
    upcoming: List<Reservation>,
    past: List<Reservation>,
    offers: List<Lottery>,
    offerCampsite: (Lottery) -> Campsite?,
    campsite: (String) -> Campsite?,
    currentRole: Role,
    onRoleSwitch: (Role) -> Unit,
    unreadNotifications: Int,
    onProfileClick: () -> Unit,
    onNotificationsClick: () -> Unit,
    onMessageOwner: (Reservation) -> Unit,
    onCancel: (Reservation) -> Unit,
    onChooseDates: (Lottery) -> Unit,
    onDecline: (Lottery) -> Unit,
    onRate: (Reservation, Int, String) -> Unit,
    contentPadding: PaddingValues = PaddingValues(),
) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var pendingCancel by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingDecline by rememberSaveable { mutableStateOf<String?>(null) }
    var reviewing by rememberSaveable { mutableStateOf<String?>(null) }
    val scroll = TopAppBarDefaults.pinnedScrollBehavior()
    val count = if (tab == 0) upcoming.size + offers.count { offerCampsite(it) != null } else past.size

    Scaffold(
        modifier = Modifier.nestedScroll(scroll.nestedScrollConnection),
        topBar = { CortexHomeTopBar("My Reservations", currentRole, onRoleSwitch, onProfileClick, onNotificationsClick, unreadNotifications, scroll) },
        containerColor = CortexTheme.colors.surfaceBase,
        contentWindowInsets = WindowInsets(0),
    ) { inner ->
        LazyColumn(
            Modifier.fillMaxSize().padding(inner),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 8.dp + contentPadding.calculateBottomPadding()),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item { CortexSegmentedToggle(listOf("Upcoming", "Past"), tab, { tab = it }) }
            item {
                ResultsHeading(
                    if (tab == 0) "Your upcoming stays" else "Your past stays",
                    "$count reservation${if (count == 1) "" else "s"}",
                )
            }
            if (count == 0) item {
                Text(
                    if (tab == 0) "No upcoming stays yet. Enter a campsite lottery to book your next trip." else "No past stays yet.",
                    style = MaterialTheme.typography.bodyMedium, color = CortexTheme.colors.textSecondary,
                    modifier = Modifier.padding(vertical = 24.dp),
                )
            }
            if (tab == 0) {
                items(offers, key = { "offer-${it.id}" }) { lottery ->
                    val site = offerCampsite(lottery) ?: return@items
                    BookingOfferCard(lottery, site, onChooseDates = { onChooseDates(lottery) }, onDecline = { pendingDecline = lottery.id })
                }
                items(upcoming, key = { it.bookingId }) { r ->
                    val site = campsite(r.campsiteId) ?: return@items DelistedReservationCard(r)
                    ReservationCard(r, site, onMessageOwner = { onMessageOwner(r) }, onCancel = { pendingCancel = r.bookingId })
                }
            } else {
                items(past, key = { it.bookingId }) { r ->
                    val site = campsite(r.campsiteId) ?: return@items DelistedReservationCard(r)
                    PastReservationCard(
                        r, site,
                        onRate = { stars -> onRate(r, stars, r.review) },
                        onReview = { reviewing = r.bookingId },
                    )
                }
            }
        }
    }

    pendingCancel?.let { id ->
        val r = upcoming.firstOrNull { it.bookingId == id }
        if (r == null) { pendingCancel = null; return@let }
        CortexConfirmDialog(
            title = "Cancel reservation?",
            text = "${campsite(r.campsiteId)?.name ?: "This campsite"} will be released to other campers. This cannot be undone.",
            confirmLabel = "Cancel reservation",
            dismissLabel = "Keep",
            destructive = true,
            onConfirm = { onCancel(r); pendingCancel = null },
            onDismiss = { pendingCancel = null },
        )
    }
    pendingDecline?.let { id ->
        val lottery = offers.firstOrNull { it.id == id }
        if (lottery == null) { pendingDecline = null; return@let }
        CortexConfirmDialog(
            title = "Decline this offer?",
            text = "${offerCampsite(lottery)?.name ?: "This campsite"} will be released to other campers. This cannot be undone.",
            confirmLabel = "Decline",
            dismissLabel = "Keep",
            destructive = true,
            onConfirm = { onDecline(lottery); pendingDecline = null },
            onDismiss = { pendingDecline = null },
        )
    }

    reviewing?.let { id ->
        val r = past.firstOrNull { it.bookingId == id }
        if (r == null) { reviewing = null; return@let }
        ReviewDialog(
            campsiteName = campsite(r.campsiteId)?.name ?: "this campsite",
            initialStars = r.rating,
            initialText = r.review,
            onSubmit = { stars, text -> onRate(r, stars, text); reviewing = null },
            onDismiss = { reviewing = null },
        )
    }
}
