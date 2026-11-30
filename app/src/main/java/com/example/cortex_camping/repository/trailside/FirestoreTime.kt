package com.example.cortex_camping.repository.trailside

import com.google.firebase.Timestamp
import java.time.LocalDateTime
import java.time.ZoneId

/** Converts a Firestore [Timestamp] to a local date-time, or null if this isn't one. */
internal fun Any?.toLocalDateTime(): LocalDateTime? = when (this) {
    is Timestamp -> LocalDateTime.ofInstant(toDate().toInstant(), ZoneId.systemDefault())
    else -> null
}

/** The strings in this Firestore list, or an empty list if this isn't a list. */
internal fun Any?.toStringList(): List<String> = (this as? List<*>)?.filterIsInstance<String>().orEmpty()

/** This Firestore number as an Int, or 0 if it isn't a number. */
internal fun Any?.toCount(): Int = (this as? Number)?.toInt() ?: 0
