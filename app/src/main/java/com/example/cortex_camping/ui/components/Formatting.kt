package com.example.cortex_camping.ui.components

import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

private val shortDate = DateTimeFormatter.ofPattern("MMM d")
private val fullDate = DateTimeFormatter.ofPattern("MMM d, yyyy")
private val clockTime = DateTimeFormatter.ofPattern("h:mm a", Locale.US)

/** Formats a date like "Mar 5, 2026". */
fun formatDate(date: LocalDate): String = date.format(fullDate)

/** Formats a date like "Mar 5". */
fun formatShortDate(date: LocalDate): String = date.format(shortDate)

/** Formats a stay like "Mar 5, 2026 – Mar 7, 2026". */
fun formatStay(start: LocalDate, end: LocalDate) = "${start.format(fullDate)} – ${end.format(fullDate)}"

/** Formats a date range, leaving out the first year if both dates are in the same year, e.g. "Mar 5 – Mar 7, 2026". */
fun formatRange(start: LocalDate, end: LocalDate) =
    if (start.year == end.year) "${start.format(shortDate)} – ${end.format(fullDate)}" else formatStay(start, end)

/** Formats a time like "3:45 PM". */
fun formatTime(time: LocalDateTime): String = time.format(clockTime)

/** Formats when something was sent: the time if it was today, otherwise the date. */
fun formatSentAt(time: LocalDateTime): String =
    if (time.toLocalDate() == LocalDate.now()) formatTime(time) else time.format(shortDate)

/** How long ago [time] was, e.g. "now", "5m", "3h", "2d", or the date after a week. */
fun formatRelativeTime(time: LocalDateTime, now: LocalDateTime = LocalDateTime.now()): String {
    val elapsed = Duration.between(time, now)
    return when {
        elapsed.toMinutes() < 1 -> "now"
        elapsed.toHours() < 1 -> "${elapsed.toMinutes()}m"
        elapsed.toDays() < 1 -> "${elapsed.toHours()}h"
        elapsed.toDays() < 7 -> "${elapsed.toDays()}d"
        else -> time.format(shortDate)
    }
}

/** E.g. "1 night" or "3 nights". */
fun nights(nights: Int) = "$nights night${if (nights == 1) "" else "s"}"

/** E.g. "2 nights · 1 guest". */
fun nightsGuests(nights: Int, guests: Int) = "${nights(nights)} · $guests guest${if (guests == 1) "" else "s"}"

/** [count] followed by [word], made plural unless the count is 1, e.g. "3 campsites". */
fun countLabel(count: Int, word: String) = "$count $word${if (count == 1) "" else "s"}"