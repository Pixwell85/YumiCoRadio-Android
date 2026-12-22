// SPDX-FileCopyrightText: 2026 Yumi Co. Radio
// SPDX-License-Identifier: GPL-3.0-or-later

package net.yumicoradio.android.ratings

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RatingsJsonTest {
    @Test fun `parses current vote and reset boundary`() {
        val value = Json.parseToJsonElement("""{
          "track":{"trackId":"track-1","artist":"Artist","title":"Title","artworkUrl":null},
          "occurrenceId":"occurrence-1","choice":"like","changed":true,
          "ballot":{"weekKey":"2026-08-31","startMs":10,"endMs":20},"nextResetMs":20
        }""")
        val vote = parseCurrentVote(value)
        assertEquals(VoteChoice.LIKE, vote.choice)
        assertEquals(20, vote.nextResetMs)
    }

    @Test fun `parses the all-time votes of the requested track only`() {
        val value = Json.parseToJsonElement("""{"trackId":"track-1","likes":12,"dislikes":0}""")
        assertEquals(TrackTotals(12, 0), parseTrackTotals(value, "track-1"))
        assertTrue(runCatching { parseTrackTotals(value, "track-2") }.exceptionOrNull() is RatingsApiException)
    }

    @Test fun `rejects non HTTPS artwork`() {
        val value = Json.parseToJsonElement("""{
          "track":{"trackId":"track-1","artist":"Artist","title":"Title","artworkUrl":"http://bad"},
          "occurrenceId":"occurrence-1","choice":"none","changed":false,
          "ballot":{"weekKey":"2026-08-31","startMs":10,"endMs":20},"nextResetMs":20
        }""")
        assertTrue(runCatching { parseCurrentVote(value) }.exceptionOrNull() is RatingsApiException)
    }

    @Test fun `parses a changed My Votes ballot`() {
        val value = Json.parseToJsonElement("""{
          "track":{"trackId":"track-1","artist":"Artist","title":"Title","artworkUrl":null},
          "choice":"none","changed":true,
          "ballot":{"weekKey":"2026-11-23","startMs":10,"endMs":20},"nextResetMs":20
        }""")
        val vote = parseExistingVote(value, "track-1")
        assertEquals(VoteChoice.NONE, vote.choice)
        assertEquals(20, vote.ballot.endMs)
    }

    @Test fun `rejects a My Votes answer for another track or a broken reset`() {
        fun body(trackId: String, reset: Int) = Json.parseToJsonElement("""{
          "track":{"trackId":"$trackId","artist":"Artist","title":"Title","artworkUrl":null},
          "choice":"like","changed":false,
          "ballot":{"weekKey":"2026-11-23","startMs":10,"endMs":20},"nextResetMs":$reset
        }""")
        assertTrue(runCatching { parseExistingVote(body("track-2", 20), "track-1") }.exceptionOrNull() is RatingsApiException)
        assertTrue(runCatching { parseExistingVote(body("track-1", 21), "track-1") }.exceptionOrNull() is RatingsApiException)
    }

    @Test fun `keeps covers from the station, iTunes and Discogs only`() {
        assertEquals("https://yumicoradio.net/api/station/1/art/ab", trustedArtwork("https://yumicoradio.net/api/station/1/art/ab"))
        assertEquals("https://is1-ssl.mzstatic.com/a.jpg", trustedArtwork("https://is1-ssl.mzstatic.com/a.jpg"))
        assertEquals("https://i.discogs.com/a.jpg", trustedArtwork("https://i.discogs.com/a.jpg"))
        assertEquals(null, trustedArtwork("https://evil.example/a.jpg"))
        assertEquals(null, trustedArtwork("https://yumicoradio.net.evil.example/a.jpg"))
    }
}
