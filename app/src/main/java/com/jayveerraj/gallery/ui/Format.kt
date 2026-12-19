package com.jayveerraj.gallery.ui

import android.text.format.DateFormat
import android.text.format.Formatter
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.jayveerraj.gallery.R
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Date
import java.util.Locale

/** "1:05" or "1:02:03". */
fun formatDuration(millis: Long): String {
    val totalSeconds = (millis / 1000).coerceAtLeast(0)
    val hours = totalSeconds / 3600
    val minutes = totalSeconds % 3600 / 60
    val seconds = totalSeconds % 60
    return if (hours > 0) "%d:%02d:%02d".format(hours, minutes, seconds) else "%d:%02d".format(minutes, seconds)
}

@Composable
private fun locale(): Locale = LocalConfiguration.current.locales[0]

@Composable
private fun formatter(skeleton: String): DateTimeFormatter {
    val locale = locale()
    return remember(locale, skeleton) {
        DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, skeleton), locale)
    }
}

/** "Today", "Yesterday", "Sat, 12 Dec", or with the year when it isn't this year. */
@Composable
fun dayLabel(day: LocalDate): String {
    val today = LocalDate.now()
    val sameYear = formatter("EEEdMMM")
    val otherYear = formatter("EEEdMMMyyyy")
    return when (day) {
        today -> stringResource(R.string.today)
        today.minusDays(1) -> stringResource(R.string.yesterday)
        else -> (if (day.year == today.year) sameYear else otherYear).format(day)
    }
}

/** "December 2026", shown next to the fast-scroll handle. */
@Composable
fun monthFormatter(): DateTimeFormatter = formatter("MMMMyyyy")

/** "12 December 2026" for the viewer's title. */
@Composable
fun fullDate(millis: Long): String =
    formatter("dMMMMyyyy").format(Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()))

/** The time in the user's 12- or 24-hour setting. */
@Composable
fun timeOfDay(millis: Long): String = DateFormat.getTimeFormat(LocalContext.current).format(Date(millis))

@Composable
fun fileSize(bytes: Long): String = Formatter.formatShortFileSize(LocalContext.current, bytes)
