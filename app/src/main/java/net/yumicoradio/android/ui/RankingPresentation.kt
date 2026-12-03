// SPDX-FileCopyrightText: 2026 Yumi Co. Radio
// SPDX-License-Identifier: GPL-3.0-or-later

package net.yumicoradio.android.ui

import androidx.annotation.DrawableRes
import java.util.Calendar
import java.util.TimeZone
import net.yumicoradio.android.R
import net.yumicoradio.android.ratings.RankingPeriodType
import net.yumicoradio.android.ratings.RankingTab
import net.yumicoradio.android.ratings.VoteChoice

/** Time left before a ranking period resets: whole days, then a zero-padded hh:mm:ss. */
internal data class ResetCountdown(val days: Long, val clock: String)

internal fun rankingResetPrefix(type: RankingPeriodType): Int = when (type) {
    RankingPeriodType.DAY -> R.string.rankings_reset_daily
    RankingPeriodType.WEEK -> R.string.rankings_reset_weekly
    RankingPeriodType.MONTH -> R.string.rankings_reset_monthly
}

internal fun rankingResetCountdown(
    type: RankingPeriodType,
    nowMs: Long = System.currentTimeMillis(),
    timeZone: TimeZone = TimeZone.getDefault(),
): ResetCountdown {
    val remainingSeconds = ((nextRankingBoundaryMs(type, nowMs, timeZone) - nowMs) / 1_000)
        .coerceAtLeast(0)
    val days = remainingSeconds / 86_400
    val hours = remainingSeconds % 86_400 / 3_600
    val minutes = remainingSeconds % 3_600 / 60
    val seconds = remainingSeconds % 60
    val clock = listOf(hours, minutes, seconds).joinToString(":") { it.toString().padStart(2, '0') }
    return ResetCountdown(days, clock)
}

private fun nextRankingBoundaryMs(type: RankingPeriodType, nowMs: Long, timeZone: TimeZone): Long {
    val boundary = Calendar.getInstance(timeZone).apply {
        timeInMillis = nowMs
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }
    when (type) {
        RankingPeriodType.DAY -> boundary.add(Calendar.DAY_OF_MONTH, 1)
        RankingPeriodType.WEEK -> {
            val daysUntilMonday = (Calendar.MONDAY - boundary.get(Calendar.DAY_OF_WEEK) + 7) % 7
            boundary.add(Calendar.DAY_OF_MONTH, if (daysUntilMonday == 0) 7 else daysUntilMonday)
        }
        RankingPeriodType.MONTH -> {
            boundary.set(Calendar.DAY_OF_MONTH, 1)
            boundary.add(Calendar.MONTH, 1)
        }
    }
    return boundary.timeInMillis
}

@DrawableRes
internal fun rankingVoteIcon(tab: RankingTab): Int = when (tab) {
    RankingTab.LIKE -> R.drawable.ic_vote_heart
    RankingTab.DISLIKE -> R.drawable.ic_vote_heart_broken
}

@DrawableRes
internal fun rankingVoteIcon(choice: VoteChoice): Int = when (choice) {
    VoteChoice.DISLIKE -> R.drawable.ic_vote_heart_broken
    VoteChoice.LIKE, VoteChoice.NONE -> R.drawable.ic_vote_heart
}
