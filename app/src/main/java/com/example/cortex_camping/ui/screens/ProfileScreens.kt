package com.example.cortex_camping.ui.screens

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import com.example.cortex_camping.model.Entrant
import com.example.cortex_camping.ui.components.CortexBackTopBar
import com.example.cortex_camping.ui.components.CortexButton
import com.example.cortex_camping.ui.components.CortexButtonSize
import com.example.cortex_camping.ui.components.CortexButtonStyle
import com.example.cortex_camping.ui.components.CortexConfirmDialog
import com.example.cortex_camping.ui.components.CortexDivider
import com.example.cortex_camping.ui.components.CortexOutlinedCard
import com.example.cortex_camping.ui.components.GroupedSurface
import com.example.cortex_camping.ui.components.LinkListItem
import com.example.cortex_camping.ui.components.ProfileAvatar
import com.example.cortex_camping.ui.components.ProfileFormCard
import com.example.cortex_camping.ui.components.ProfileFormState
import com.example.cortex_camping.ui.components.SectionTitle
import com.example.cortex_camping.ui.components.SwitchRow
import com.example.cortex_camping.ui.components.rememberSystemNotificationsEnabled
import com.example.cortex_camping.push.PushNotifications
import com.example.cortex_camping.ui.theme.CortexTheme
import com.example.cortex_camping.ui.components.GuidelinesPolicy


/**
 * The camper's profile and settings: their details, notification switches, profile deletion and
 * links to the policies and help. Figma frames "Profile & Settings" and
 * "Profile & Settings · Delete confirmation".
 *
 * @param onPrefsChange called with the entrant's updated notification settings
 * @param onDeleteProfile called once the user confirms deleting their profile
 * @param startWithDeleteDialog opens with the delete confirmation showing
 */
@Composable
fun ProfileScreen(
    entrant: Entrant,
    onPrefsChange: (Entrant) -> Unit,
    onBack: () -> Unit,
    onEditProfile: () -> Unit,
    onDeleteProfile: () -> Unit,
    onHelp: () -> Unit,
    contentPadding: PaddingValues = PaddingValues(),
    startWithDeleteDialog: Boolean = false,
) {
    val colors = CortexTheme.colors
    var confirmDelete by rememberSaveable { mutableStateOf(startWithDeleteDialog) }
    var showGuidelines by rememberSaveable { mutableStateOf(false) }

    // android's notification setting is the more important one: the app can't show anything while it's off
    val context = LocalContext.current
    val systemOn by rememberSystemNotificationsEnabled()
    val currentEntrant by rememberUpdatedState(entrant)
    // set when the user turns notifications on while Android has them off, until Android allows them
    var pendingEnable by rememberSaveable { mutableStateOf(false) }
    val askPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            pendingEnable = false
            onPrefsChange(currentEntrant.copy(notificationsEnabled = true))
        }
    }
    // the user came back from Android's settings with notifications allowed: turn them on here too
    LaunchedEffect(systemOn) {
        if (systemOn && pendingEnable) {
            pendingEnable = false
            if (!currentEntrant.notificationsEnabled) onPrefsChange(currentEntrant.copy(notificationsEnabled = true))
        }
    }
    val openSystemSettings = { context.startActivity(PushNotifications.settingsIntent(context)) }
    val onMasterChange = { on: Boolean ->
        if (on && !systemOn) {
            pendingEnable = true
            val activity = context.findActivity()
            // Android only shows its permission dialog again after a first "no"; after that, or on
            // Android 12 and older, the only way is the settings page
            val canAsk = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && activity != null &&
                    ActivityCompat.shouldShowRequestPermissionRationale(activity, Manifest.permission.POST_NOTIFICATIONS)
            if (canAsk) askPermission.launch(Manifest.permission.POST_NOTIFICATIONS) else openSystemSettings()
        } else {
            onPrefsChange(entrant.copy(notificationsEnabled = on))
        }
    }
    Scaffold(
        topBar = { CortexBackTopBar("Profile & Settings", onBack) },
        containerColor = colors.surfaceBase,
        contentWindowInsets = WindowInsets(0),
    ) { inner ->
        Column(
            Modifier.fillMaxSize().padding(inner).verticalScroll(rememberScrollState())
                .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 16.dp + contentPadding.calculateBottomPadding()),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SectionTitle("Profile information")
                CortexOutlinedCard {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            ProfileAvatar(entrant.initials, imageUrl = entrant.profileImageUrl)
                            Column(Modifier.weight(1f)) {
                                Text("Full name", style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
                                Text(entrant.name, style = MaterialTheme.typography.titleMedium, color = colors.textPrimary)
                            }
                            CortexButton("Edit Profile", onEditProfile, style = CortexButtonStyle.Outlined, size = CortexButtonSize.XSmall, leadingIcon = Icons.Filled.Edit)
                        }
                        CortexDivider()
                        Row {
                            LabeledValue("Email address", entrant.email, Modifier.weight(1f))
                            LabeledValue("Phone number", entrant.phoneNumber.ifBlank { "Not added" }, Modifier.weight(0.6f))
                        }
                    }
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SectionTitle("Notification settings")
                GroupedSurface {
                    if (!systemOn) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                "Notifications are turned off for Cortex Camping in your Android settings, so none will arrive.",
                                style = MaterialTheme.typography.bodySmall, color = colors.textSecondary,
                            )
                            CortexButton("Open Android settings", openSystemSettings, style = CortexButtonStyle.Outlined, size = CortexButtonSize.XSmall)
                        }
                        CortexDivider()
                    }
                    val all = systemOn && entrant.notificationsEnabled
                    SwitchRow(
                        "Enable notifications", if (systemOn) "Manage all app notifications" else "Off in Android settings",
                        all, onMasterChange,
                    )
                    CortexDivider()
                    SwitchRow(
                        "Lottery notifications", "Draw results and entry updates · ${if (entrant.lotteryNotifications) "On" else "Off"}",
                        all && entrant.lotteryNotifications, { onPrefsChange(entrant.copy(lotteryNotifications = it)) }, enabled = all,
                    )
                    SwitchRow(
                        "Reservation notifications", "Booking updates and reminders · ${if (entrant.reservationNotifications) "On" else "Off"}",
                        all && entrant.reservationNotifications, { onPrefsChange(entrant.copy(reservationNotifications = it)) }, enabled = all,
                    )
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SectionTitle("Account management")
                GroupedSurface {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            "Deleting your profile removes your personal profile information. This action cannot be undone.",
                            style = MaterialTheme.typography.bodySmall, color = colors.textSecondary,
                        )
                        CortexButton("Delete Profile", { confirmDelete = true }, style = CortexButtonStyle.Danger, size = CortexButtonSize.XSmall)
                    }
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SectionTitle("App policy & guidelines")
                GroupedSurface {
                    LinkListItem("Policy & Guidelines", "Privacy, app policies and community guidelines",{ showGuidelines = true })
                    CortexDivider()
                    LinkListItem("Help Docs", "Answers and guidance for your next stay", onHelp)
                }
            }
        }
    }
    if (showGuidelines) {
        GuidelinesPolicy(onDismiss = { showGuidelines = false })
    }
    if (confirmDelete) {
        CortexConfirmDialog(
            title = "Delete your profile?",
            text = "Your full name, email address, phone number and profile picture will be removed from your Cortex Camping profile. This cannot be undone.\n\nAre you sure you want to delete your profile?",
            confirmLabel = "Delete Profile",
            destructive = true,
            onConfirm = { confirmDelete = false; onDeleteProfile() },
            onDismiss = { confirmDelete = false },
        )
    }
}

/** A small label with a value under it. */
@Composable
private fun LabeledValue(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = CortexTheme.colors.textSecondary)
        Text(value, style = MaterialTheme.typography.bodyMedium, color = CortexTheme.colors.textPrimary)
    }
}

/** The activity this context belongs to, or null if there isn't one. */
private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

/**
 * Lets the camper edit their name, email, phone and picture. Figma frame "Edit Profile".
 *
 * @param onSave called with the trimmed details and the picture (a newly picked local Uri, the
 * saved URL, or null if removed)
 * @param saving disables the save button while a save is in progress
 */
@Composable
fun EditProfileScreen(
    entrant: Entrant,
    onSave: (name: String, email: String, phone: String, image: String?) -> Unit,
    onCancel: () -> Unit,
    contentPadding: PaddingValues = PaddingValues(),
    saving: Boolean = false,
) {
    var form by rememberSaveable(stateSaver = ProfileFormSaver) { mutableStateOf(ProfileFormState(entrant.name, entrant.email, entrant.phoneNumber)) }
    var image by rememberSaveable { mutableStateOf(entrant.profileImageUrl) }
    val pickImage = rememberProfileImagePicker { image = it }
    Scaffold(
        topBar = { CortexBackTopBar("Edit Profile", onCancel) },
        containerColor = CortexTheme.colors.surfaceBase,
        contentWindowInsets = WindowInsets(0),
    ) { inner ->
        Column(
            Modifier.fillMaxSize().padding(inner).imePadding().verticalScroll(rememberScrollState())
                .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 16.dp + contentPadding.calculateBottomPadding()),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            FormIntro()
            ProfileFormCard(
                state = form, onChange = { form = it },
                initials = Entrant(name = form.fullName).initials,
                imageUrl = image,
                onPickImage = pickImage,
                onRemoveImage = { image = null },
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    CortexButton(
                        if (saving) "Saving..." else "Save Changes",
                        { onSave(form.fullName.trim(), form.email.trim(), form.phone.trim(), image) },
                        Modifier.weight(1f), enabled = form.isComplete && !saving,
                    )
                    CortexButton("Cancel Changes", onCancel, Modifier.weight(1f), style = CortexButtonStyle.Danger)
                }
            }
            Text(
                "Changes are only applied when you select Save Changes. Cancel Changes keeps your current profile information.",
                style = MaterialTheme.typography.bodySmall, color = CortexTheme.colors.textSecondary,
            )
        }
    }
}

/**
 * Creates the camper's profile. Figma frame "Register".
 *
 * @param onRegister called with the trimmed details and the picked picture's Uri, or null for none
 */
@Composable
fun RegisterScreen(
    onRegister: (name: String, email: String, phone: String, image: String?) -> Unit,
) {
    var form by rememberSaveable(stateSaver = ProfileFormSaver) { mutableStateOf(ProfileFormState("", "", "")) }
    var image by rememberSaveable { mutableStateOf<String?>(null) }
    val pickImage = rememberProfileImagePicker { image = it }
    val colors = CortexTheme.colors
    var showGuidelines by rememberSaveable { mutableStateOf(false) }
    Column(
        Modifier.fillMaxSize().statusBarsPadding().imePadding().verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
    ) {
        Text(
            "Register", style = CortexTheme.emphasized.headlineMedium, color = colors.textPrimary,
            modifier = Modifier.padding(top = 8.dp, bottom = 12.dp),
        )
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            FormIntro()
            ProfileFormCard(
                state = form, onChange = { form = it },
                initials = Entrant(name = form.fullName).initials,
                imageUrl = image,
                onPickImage = pickImage,
                onRemoveImage = { image = null },
            ) {
                SectionTitle("App policy & guidelines", Modifier.padding(top = 8.dp))
                GroupedSurface {
                    LinkListItem("Policy & Guidelines", "Privacy, app policies and community guidelines", { showGuidelines = true})
                }
                CortexButton(
                    "Register", { onRegister(form.fullName.trim(), form.email.trim(), form.phone.trim(), image) },
                    Modifier.align(Alignment.CenterHorizontally), enabled = form.isComplete,
                )
            }
        }
    }
    if (showGuidelines) {
        GuidelinesPolicy(onDismiss = { showGuidelines = false })
    }
}

/** Opens the photo picker and passes the chosen photo's Uri to [onPicked]. */
@Composable
private fun rememberProfileImagePicker(onPicked: (String) -> Unit): () -> Unit {
    val context = LocalContext.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            runCatching { context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            onPicked(uri.toString())
        }
    }
    return { launcher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
}

/** The heading and short explanation above the profile form. */
@Composable
private fun FormIntro() {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        SectionTitle("Profile information")
        Text(
            "Keep your contact details up to date for your next outdoor adventure.",
            style = MaterialTheme.typography.bodyMedium, color = CortexTheme.colors.textSecondary,
        )
    }
}

/** Saves [ProfileFormState] across configuration changes. */
private val ProfileFormSaver = androidx.compose.runtime.saveable.listSaver<ProfileFormState, String>(
    save = { listOf(it.fullName, it.email, it.phone) },
    restore = { ProfileFormState(it[0], it[1], it[2]) },
)
