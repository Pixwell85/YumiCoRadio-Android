// SPDX-FileCopyrightText: 2026 Yumi Co. Radio
// SPDX-License-Identifier: GPL-3.0-or-later

package net.yumicoradio.android.playback

import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import net.yumicoradio.android.R
import net.yumicoradio.android.YumiApp

/** The quick-settings button: plays the radio or stops it. */
class RadioTileService : TileService() {
    private val app get() = application as YumiApp
    private var watching: Job? = null

    override fun onStartListening() {
        watching?.cancel()
        watching = CoroutineScope(Dispatchers.Main).launch {
            combine(app.radioOn, app.metadata.nowPlaying) { on, song -> on to song.title }.collect { (on, title) ->
                val tile = qsTile ?: return@collect
                tile.state = if (on) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
                tile.label = "Yumi Co. Radio"
                if (Build.VERSION.SDK_INT >= 29) {
                    tile.subtitle = if (on) title.ifBlank { getString(R.string.media_live_title) } else getString(R.string.widget_off)
                }
                tile.updateTile()
            }
        }
    }

    override fun onStopListening() {
        watching?.cancel()
    }

    // On the app's scope: closing the panel ends this service before the stream has started.
    override fun onClick() {
        app.appScope.launch { RadioRemote.toggle(app) }
    }
}
