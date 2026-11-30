package com.example.cortex_camping.util

import android.content.Context
import android.provider.Settings

/**
 * Identifies users by their device, so they don't need a username and password (US 1.09.01).
 * Entrants, owners and admins are all keyed by this ID.
 */
object DeviceUtils {
    /**
     * The device's Android ID.
     *
     * @param context any context
     * @return the ID, or "unknown device" if it isn't available
     */
    fun getDeviceId(context: Context): String {
        return Settings.Secure.getString(
            context.contentResolver,
            Settings.Secure.ANDROID_ID
        ) ?: "unknown device"
    }
}