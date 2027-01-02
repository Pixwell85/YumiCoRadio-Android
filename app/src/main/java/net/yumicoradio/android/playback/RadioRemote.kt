// SPDX-FileCopyrightText: 2026 Yumi Co. Radio
// SPDX-License-Identifier: GPL-3.0-or-later

package net.yumicoradio.android.playback

import android.content.ComponentName
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.MoreExecutors
import kotlin.coroutines.resume
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import net.yumicoradio.android.YumiApp

/** Plays or stops the radio from outside the app's own screens: the widget and the quick settings. */
object RadioRemote {
    /** A receiver has about ten seconds; connecting and starting share them. */
    private const val CONNECT_MS = 4_000L
    private const val START_MS = 5_000L

    suspend fun toggle(app: YumiApp) = withContext(Dispatchers.Main) {
        val controller = withTimeoutOrNull(CONNECT_MS) { connect(app) } ?: return@withContext
        try {
            if (controller.playWhenReady) controller.stop()
            else {
                controller.volume = app.prefs.volume.first()
                controller.play()
                // Until the service runs in the foreground, this connection is all that keeps it alive.
                withTimeoutOrNull(START_MS) { controller.awaitPlaying() }
            }
        } finally {
            controller.release()
        }
    }

    private suspend fun connect(app: YumiApp): MediaController? = suspendCancellableCoroutine { waiting ->
        val future = MediaController.Builder(app, SessionToken(app, ComponentName(app, RadioPlaybackService::class.java))).buildAsync()
        future.addListener({ waiting.resume(runCatching { future.get() }.getOrNull()) }, MoreExecutors.directExecutor())
        waiting.invokeOnCancellation { MediaController.releaseFuture(future) }
    }

    private suspend fun MediaController.awaitPlaying() = suspendCancellableCoroutine { waiting ->
        if (isPlaying) { waiting.resume(Unit); return@suspendCancellableCoroutine }
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (isPlaying && waiting.isActive) { removeListener(this); waiting.resume(Unit) }
            }
        }
        addListener(listener)
    }
}
