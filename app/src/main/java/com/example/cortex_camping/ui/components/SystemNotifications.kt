/*
 * SystemNotifications.kt
 *
 * Lets a screen follow Android's own notification setting for this app.
 */

package com.example.cortex_camping.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.cortex_camping.push.PushNotifications

/**
 * Whether Android currently lets this app show notifications. It is read again every time the
 * screen comes back to the front, so turning notifications on or off in Android's settings and
 * returning to the app shows up straight away.
 */

@Composable
fun rememberSystemNotificationsEnabled(): State<Boolean> {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val enabled = remember { mutableStateOf(PushNotifications.systemAllows(context)) }
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) enabled.value = PushNotifications.systemAllows(context)
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    return enabled
}
