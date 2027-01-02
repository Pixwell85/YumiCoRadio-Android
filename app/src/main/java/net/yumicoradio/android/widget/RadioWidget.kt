// SPDX-FileCopyrightText: 2026 Yumi Co. Radio
// SPDX-License-Identifier: GPL-3.0-or-later

package net.yumicoradio.android.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.Build
import android.os.Bundle
import android.util.SizeF
import android.view.View
import android.widget.RemoteViews
import androidx.core.graphics.drawable.toBitmap
import coil.imageLoader
import coil.request.ImageRequest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import net.yumicoradio.android.R
import net.yumicoradio.android.YumiApp
import net.yumicoradio.android.playback.RadioRemote
import net.yumicoradio.android.ratings.VoteChoice
import net.yumicoradio.android.schedule.Program
import net.yumicoradio.android.ui.MainActivity

/**
 * The home-screen widget: a small Star OS window in the app's own theme, with the song, the
 * votes and Play or Stop, laid out for its size. It is drawn as one picture ([WidgetPainter]), because a launcher loads neither the
 * app's pixel font nor its bevels, under transparent areas that take the taps.
 * [ClassicWidget] and [MiniWidget] are the same one in other windows.
 */
open class RadioWidget : AppWidgetProvider() {

    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as YumiApp
        when (intent.action) {
            ACTION_TOGGLE -> work(app) { RadioRemote.toggle(app) }
            ACTION_LIKE -> work(app) { app.ratings.toggle(VoteChoice.LIKE) }
            ACTION_DISLIKE -> work(app) { app.ratings.toggle(VoteChoice.DISLIKE) }
            else -> super.onReceive(context, intent)
        }
    }

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) =
        work(context.applicationContext as YumiApp) { }

    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) =
        work(context.applicationContext as YumiApp) { }

    /** Keeps the process alive for [block], then shows the result. */
    private fun work(app: YumiApp, block: suspend () -> Unit) {
        val pending: BroadcastReceiver.PendingResult? = goAsync()
        app.appScope.launch {
            try { runCatching { block() }; refresh(app) } finally { pending?.finish() }
        }
    }

    companion object {
        private const val ACTION_TOGGLE = "net.yumicoradio.android.widget.TOGGLE"
        private const val ACTION_LIKE = "net.yumicoradio.android.widget.LIKE"
        private const val ACTION_DISLIKE = "net.yumicoradio.android.widget.DISLIKE"

        /** Redraws every widget from the app's current state. Costs nothing when there is none. */
        suspend fun refresh(app: YumiApp) {
            val manager = AppWidgetManager.getInstance(app) ?: return
            val widgets = listOf(RadioWidget::class.java, ClassicWidget::class.java, MiniWidget::class.java)
                .associateWith { manager.getAppWidgetIds(ComponentName(app, it)) }.filterValues { it.isNotEmpty() }
            if (widgets.isEmpty()) return
            val on = app.radioOn.value
            val song = app.metadata.nowPlaying.value.takeIf { on && it.title.isNotBlank() }
            val vote = app.ratings.state.value.currentVote?.choice.takeIf { song != null }
            val look = WidgetLook(
                palette = app.prefs.themeChoice.first().palette(),
                on = on,
                artist = song?.artist.orEmpty(),
                title = song?.title.orEmpty(),
                liked = vote == VoteChoice.LIKE,
                disliked = vote == VoteChoice.DISLIKE,
                cover = cover(app, song?.artworkUrl),
                bitrate = app.prefs.quality.first().kbps,
                // Without a playlist name there is no telling the programme.
                program = song?.playlist?.let { Program.fromPlaylist(it).label.uppercase() },
                recent = if (song == null) emptyList() else app.metadata.recent.value.filter { it.title.isNotBlank() },
            )
            for ((kind, ids) in widgets) {
                val painter = when (kind) {
                    ClassicWidget::class.java -> ClassicWidgetPainter(app)
                    MiniWidget::class.java -> MiniWidgetPainter(app)
                    else -> VfdWidgetPainter(app)
                }
                ids.forEach { id -> runCatching { manager.updateAppWidget(id, views(app, painter, look, manager.getAppWidgetOptions(id))) } }
            }
        }

        private suspend fun cover(context: Context, url: String?): Bitmap? {
            // The song's cover if it comes quickly, else the station's own.
            suspend fun load(data: Any) = withTimeoutOrNull(4_000L) {
                context.imageLoader.execute(ImageRequest.Builder(context).data(data).size(512).allowHardware(false).build()).drawable
            }
            return (url?.let { load(it) } ?: load(R.drawable.default_cover))?.toBitmap(512, 512, Bitmap.Config.ARGB_8888)
        }

        private fun views(context: Context, painter: WidgetPainter, look: WidgetLook, options: Bundle): RemoteViews {
            // Android refuses a widget whose pictures weigh more than 1.5 screens in all.
            val screen = context.resources.displayMetrics.run { widthPixels.toFloat() * heightPixels }
            fun of(width: Float, height: Float, pictures: Int): RemoteViews {
                val plan = if (painter is VfdWidgetPainter) null else ClassicPlan(width, height, mini = painter is MiniWidgetPainter)
                val layout = if (plan == null) layoutFor(WidgetPlan(width, height).shape) else if (plan.full) R.layout.widget_classic else R.layout.widget_classic_low
                return RemoteViews(context.packageName, layout).apply {
                    if (plan != null) {
                        setViewVisibility(R.id.widget_dislike, if (WidgetKey.DISLIKE in plan.keys) View.VISIBLE else View.GONE)
                        fun px(dp: Float) = (dp * context.resources.displayMetrics.density).toInt()
                        if (!plan.full) setViewPadding(R.id.widget_areas, 0, px(plan.top), px(ClassicPlan.EDGE), px(ClassicPlan.EDGE))
                    }
                    setImageViewBitmap(R.id.widget_image, painter.paint(look, width, height, screen * 1.2f / pictures))
                    val text = listOf(look.artist, look.title).filter(String::isNotBlank).joinToString(", ")
                    setContentDescription(R.id.widget_open, "Yumi Co. Radio" + if (text.isEmpty()) "" else ". $text")
                    setContentDescription(R.id.widget_play, context.getString(if (look.on) R.string.player_stop else R.string.player_play))
                    setContentDescription(R.id.widget_like, context.getString(if (look.liked) R.string.media_remove_like else R.string.player_like))
                    setContentDescription(R.id.widget_dislike, context.getString(if (look.disliked) R.string.media_remove_dislike else R.string.player_dislike))
                    setOnClickPendingIntent(R.id.widget_open, openApp(context))
                    setOnClickPendingIntent(R.id.widget_play, broadcast(context, ACTION_TOGGLE))
                    // There is no song to vote for while the radio is off.
                    setOnClickPendingIntent(R.id.widget_like, if (look.title.isEmpty()) openApp(context) else broadcast(context, ACTION_LIKE))
                    setOnClickPendingIntent(R.id.widget_dislike, if (look.title.isEmpty()) openApp(context) else broadcast(context, ACTION_DISLIKE))
                }
            }
            if (Build.VERSION.SDK_INT >= 31) {
                @Suppress("DEPRECATION")
                val sizes = options.getParcelableArrayList<SizeF>(AppWidgetManager.OPTION_APPWIDGET_SIZES)
                val wanted = sizes.orEmpty().distinct().take(4)
                if (wanted.isNotEmpty()) return RemoteViews(wanted.associateWith { of(it.width, it.height, wanted.size) })
            }
            fun option(key: String, fallback: Int) = options.getInt(key).let { if (it > 0) it else fallback }.toFloat()
            val landscape = of(option(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, 320), option(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 70), 2)
            val portrait = of(option(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 320), option(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 70), 2)
            return RemoteViews(landscape, portrait)
        }

        private fun layoutFor(shape: WidgetPlan.Shape) = when (shape) {
            WidgetPlan.Shape.ROW -> R.layout.widget_radio
            WidgetPlan.Shape.STACK -> R.layout.widget_radio_stack
            WidgetPlan.Shape.TRIO -> R.layout.widget_radio_trio
            WidgetPlan.Shape.WINDOW -> R.layout.widget_radio_window
        }

        private fun broadcast(context: Context, action: String) = PendingIntent.getBroadcast(
            context, 0, Intent(context, RadioWidget::class.java).setAction(action),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        private fun openApp(context: Context) = PendingIntent.getActivity(
            context, MainActivity.REQ_OPEN_PLAYER,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP).putExtra(MainActivity.EXTRA_OPEN_PLAYER, true),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }
}
