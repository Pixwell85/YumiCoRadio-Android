// SPDX-FileCopyrightText: 2026 Yumi Co. Radio
// SPDX-License-Identifier: GPL-3.0-or-later

package net.yumicoradio.android.history

import java.text.DateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/** One heading and the tracks under it, each with its time of day. */
data class HistoryDay(val label: String, val rows: List<Pair<HistoryEntry, String>>)

/**
 * The website's `groupHistoryByDay`: a long date as the heading, the hour and minute on each row, in
 * the device's language and time zone (never UTC, so a late-night track stays on the right day).
 */
fun groupHistoryByDay(
    entries: List<HistoryEntry>,
    locale: Locale = Locale.getDefault(),
    zone: TimeZone = TimeZone.getDefault(),
): List<HistoryDay> {
    val dayFormat = DateFormat.getDateInstance(DateFormat.LONG, locale).apply { timeZone = zone }
    val timeFormat = DateFormat.getTimeInstance(DateFormat.SHORT, locale).apply { timeZone = zone }
    val days = mutableListOf<Pair<String, MutableList<Pair<HistoryEntry, String>>>>()
    for (entry in entries) {
        val date = Date(entry.playedAt * 1000)
        val label = dayFormat.format(date)
        if (days.lastOrNull()?.first != label) days += label to mutableListOf()
        days.last().second += entry to timeFormat.format(date)
    }
    return days.map { HistoryDay(it.first, it.second) }
}
