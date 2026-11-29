package com.example.cortex_camping.repository.trailside

import com.google.firebase.Timestamp
import java.time.LocalDateTime
import java.time.ZoneId

internal fun Any?.toLocalDateTime(): LocalDateTime? = when (this) {
    is Timestamp -> LocalDateTime.ofInstant(toDate().toInstant(), ZoneId.systemDefault())
    else -> null
}

internal fun Any?.toStringList(): List<String> = (this as? List<*>)?.filterIsInstance<String>().orEmpty()

internal fun Any?.toCount(): Int = (this as? Number)?.toInt() ?: 0
