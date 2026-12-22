// SPDX-FileCopyrightText: 2026 Yumi Co. Radio
// SPDX-License-Identifier: GPL-3.0-or-later

package net.yumicoradio.android.ui

import net.yumicoradio.android.R
import net.yumicoradio.android.ratings.MyVoteRow
import net.yumicoradio.android.ratings.RankingRow
import net.yumicoradio.android.ratings.RatingTrack
import net.yumicoradio.android.ratings.VoteChoice
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RankingTrackActionTest {
    private val track = RatingTrack(
        trackId = "mariya-takeuchi-plastic-love",
        artist = "Mariya Takeuchi",
        title = "Plastic Love",
        artworkUrl = "https://example.test/cover.jpg",
    )

    @Test
    fun `ranking entries open actions for their displayed track`() {
        val row = RankingRow(rank = 1, track = track, count = 8, visitorHasMatchingVote = true)

        assertEquals(
            TrackActionTarget("Mariya Takeuchi", "Plastic Love", artworkUrl = "https://example.test/cover.jpg",
                totalsTrackId = "mariya-takeuchi-plastic-love"),
            row.trackActionTarget(),
        )
    }

    private fun myVote(current: VoteChoice, weekEnd: Long?) = MyVoteRow(
        track = track,
        latestChoice = VoteChoice.LIKE,
        currentChoice = current,
        currentWeekKey = weekEnd?.let { "2026-11-23" },
        currentWeekEndMs = weekEnd,
        likedWeeks = 1,
        dislikedWeeks = 0,
        firstVoteMs = 1L,
        latestVoteMs = 1L,
    )

    @Test
    fun `my votes entries open actions for their displayed track with their ballot`() {
        assertEquals(
            TrackActionTarget(
                "Mariya Takeuchi", "Plastic Love",
                EditableVote("mariya-takeuchi-plastic-love", VoteChoice.LIKE, 1_000L),
                "https://example.test/cover.jpg",
            ),
            myVote(VoteChoice.LIKE, 1_000L).trackActionTarget(),
        )
    }

    @Test
    fun `only a vote of the running week can be changed`() {
        assertNull(myVote(VoteChoice.NONE, null).trackActionTarget().vote, "an old song has no ballot")
        assertNull(myVote(VoteChoice.NONE, 1_000L).trackActionTarget().vote, "a removed vote has no ballot")
        val vote = myVote(VoteChoice.DISLIKE, 1_000L).trackActionTarget().vote!!
        assertTrue(vote.isEditable(nowMs = 999L))
        assertFalse(vote.isEditable(nowMs = 1_000L), "the week has ended")
        assertFalse(vote.copy(choice = VoteChoice.NONE).isEditable(nowMs = 0L), "removal closes the editor")
    }

    @Test
    fun `change confirmations name the new vote`() {
        assertEquals(R.string.track_vote_changed_like, voteChangedMessage(VoteChoice.LIKE))
        assertEquals(R.string.track_vote_removed, voteChangedMessage(VoteChoice.NONE))
    }
}
