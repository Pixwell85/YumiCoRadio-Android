// SPDX-FileCopyrightText: 2026 Yumi Co. Radio
// SPDX-License-Identifier: GPL-3.0-or-later

package net.yumicoradio.android.playback

import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AndroidAutoLibraryPolicyTest {
    @Test
    fun `a stopped player is dismissed only once the app is in the background`() {
        val idle = androidx.media3.common.Player.STATE_IDLE
        assertTrue(shouldDismissStoppedPlayer(false, idle, false, true))
        assertFalse(shouldDismissStoppedPlayer(true, idle, false, true))
        assertFalse(shouldDismissStoppedPlayer(false, androidx.media3.common.Player.STATE_READY, false, true))
        assertFalse(shouldDismissStoppedPlayer(false, idle, true, true))
        assertFalse(shouldDismissStoppedPlayer(false, idle, false, false))
    }

    @Test
    fun `legacy car browser prepares the saved station even when onConnect missed it`() {
        assertTrue(shouldPrepareBrowseSession(true, androidx.media3.common.Player.STATE_IDLE, true))
        assertFalse(shouldPrepareBrowseSession(true, androidx.media3.common.Player.STATE_READY, true))
        assertFalse(shouldPrepareBrowseSession(true, androidx.media3.common.Player.STATE_IDLE, false))
        assertFalse(shouldPrepareBrowseSession(false, androidx.media3.common.Player.STATE_IDLE, true))
    }

    @Test
    fun `car connection prepares saved station only when player is idle`() {
        assertTrue(shouldPrepareCarSession(true, androidx.media3.common.Player.STATE_IDLE, true))
        assertFalse(shouldPrepareCarSession(true, androidx.media3.common.Player.STATE_READY, true))
        assertFalse(shouldPrepareCarSession(false, androidx.media3.common.Player.STATE_IDLE, true))
        assertFalse(shouldPrepareCarSession(true, androidx.media3.common.Player.STATE_IDLE, false))
    }

    @Test
    fun `root offers the remembered live stream before quality settings`() {
        val children = androidAutoChildren(AndroidAutoLibrary.ROOT, StreamQuality.LOW)

        assertEquals(
            listOf(
                AndroidAutoEntry.Play(StreamQuality.LOW),
                AndroidAutoEntry.Browse(AndroidAutoLibrary.QUALITY_FOLDER),
            ),
            children,
        )
    }

    @Test
    fun `quality folder keeps every explicit stream choice`() {
        assertEquals(
            StreamQuality.entries.map(AndroidAutoEntry::Play),
            androidAutoChildren(AndroidAutoLibrary.QUALITY_FOLDER, StreamQuality.LOW),
        )
    }

    @Test
    fun `live shortcut resolves to the remembered stream`() {
        assertEquals(
            StreamQuality.AAC64,
            androidAutoQualityFor(AndroidAutoLibrary.LIVE, StreamQuality.AAC64),
        )
        assertEquals(
            StreamQuality.HIGH,
            androidAutoQualityFor(StreamQuality.HIGH.mediaId, StreamQuality.AAC64),
        )
    }

    @Test
    fun `an unknown media id keeps the remembered stream instead of resetting it`() {
        assertEquals(
            StreamQuality.AAC64,
            androidAutoQualityFor("some_other_app_item", StreamQuality.AAC64),
        )
        assertEquals(StreamQuality.LOW, androidAutoQualityFor(null, StreamQuality.LOW))
    }
}
