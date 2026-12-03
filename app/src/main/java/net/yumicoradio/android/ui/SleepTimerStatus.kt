// SPDX-FileCopyrightText: 2026 Yumi Co. Radio
// SPDX-License-Identifier: GPL-3.0-or-later

package net.yumicoradio.android.ui

/** The service owns the monotonic deadline; only the visible player formats its countdown. */
internal fun sleepTimerStatusLabel(deadlineElapsedMs: Long?, nowElapsedMs: Long): String? {
    val remainingMs = (deadlineElapsedMs ?: return null) - nowElapsedMs
    if (remainingMs <= 0L) return null
    val seconds = (remainingMs + 999L) / 1_000L
    val minutes = seconds / 60L
    val partSeconds = (seconds % 60L).toString().padStart(2, '0')
    return if (minutes >= 60L) {
        val hours = minutes / 60L
        "$hours:${(minutes % 60L).toString().padStart(2, '0')}:$partSeconds"
    } else {
        "$minutes:$partSeconds"
    }
}
