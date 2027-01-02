// SPDX-FileCopyrightText: 2026 Yumi Co. Radio
// SPDX-License-Identifier: GPL-3.0-or-later

package net.yumicoradio.android.ui

import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.lifecycle.viewmodel.compose.viewModel
import net.yumicoradio.android.ui.components.win98ScrollBar
import net.yumicoradio.android.ui.components.Win98Button
import net.yumicoradio.android.ui.components.Win98IndeterminateProgressBar
import net.yumicoradio.android.ui.components.sunken
import net.yumicoradio.android.ui.theme.W95FA
import net.yumicoradio.android.R
import net.yumicoradio.android.history.groupHistoryByDay
import net.yumicoradio.android.metadata.model.RecentTrack
import net.yumicoradio.android.ui.components.sunkenDeep
import net.yumicoradio.android.ui.components.tappable
import net.yumicoradio.android.ui.theme.Win98
import net.yumicoradio.android.util.PlayedTime

@Composable
fun ColumnScope.HistoryContent(vm: PlayerViewModel) {
    val shortList by vm.recent.collectAsState()
    val historyVm: HistoryViewModel = viewModel()
    val history by historyVm.state.collectAsState()
    var draft by rememberSaveable { mutableStateOf("") }
    var selected by remember { mutableStateOf<RecentTrack?>(null) }
    LaunchedEffect(Unit) { historyVm.open() }

    // Until the relay has answered, or when it cannot (not installed, offline), the short list from
    // the now-playing feed stays on screen: the window is never empty because of the long history.
    val paged = history.page
    val rows = paged?.tracks?.map { RecentTrack(it.artist, it.title, imageUrl = it.imageUrl, uts = it.playedAt) } ?: shortList
    val search = { historyVm.search(draft) }
    val days = remember(paged) { paged?.let { groupHistoryByDay(it.tracks) }.orEmpty() }

    val searchLabel = stringResource(R.string.history_search)
    Row(Modifier.fillMaxWidth().padding(bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f).background(Win98.Sunken).sunken().padding(horizontal = 6.dp, vertical = 8.dp)) {
            BasicTextField(
                value = draft,
                onValueChange = { draft = it },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { search() }),
                textStyle = TextStyle(color = Win98.Ink, fontFamily = W95FA, fontSize = 13.sp),
                cursorBrush = SolidColor(Win98.Ink),
                modifier = Modifier.fillMaxWidth().semantics { contentDescription = searchLabel },
            )
        }
        Spacer(Modifier.width(4.dp))
        Win98Button(stringResource(R.string.history_search), onClick = search)
    }

    Column(
        Modifier.fillMaxWidth().weight(1f).background(Win98.Sunken).sunkenDeep().padding(3.dp),
    ) {
        if (rows.isEmpty()) {
            Text(
                stringResource(if (paged != null) R.string.history_no_results else R.string.history_empty),
                fontSize = 12.sp, color = Win98.InkDim, modifier = Modifier.padding(8.dp),
            )
        } else {
            val listState = rememberLazyListState()
            LazyColumn(Modifier.fillMaxSize().win98ScrollBar(listState), state = listState) {
                // The long history is grouped under a date heading and shows only the hour on each
                // row, as the website does; the short list keeps its own day and time label.
                val grouped: List<Pair<String?, RecentTrack>> = if (paged != null) {
                    days.flatMap { day ->
                        day.rows.mapIndexed { i, (e, time) ->
                            (if (i == 0) day.label else null) to RecentTrack(e.artist, e.title, e.imageUrl, e.playedAt, playlist = time)
                        }
                    }
                } else rows.map { null to it }
                items(grouped) { (heading, t) ->
                    if (heading != null) {
                        Text(heading, fontFamily = W95FA, fontSize = 11.sp, fontWeight = FontWeight.Bold,
                            color = Win98.Ink, modifier = Modifier.semantics { heading() }.fillMaxWidth().padding(start = 4.dp, top = 6.dp, bottom = 2.dp))
                    }
                    Row(
                        Modifier.fillMaxWidth().tappable { selected = t }.padding(4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        AsyncImage(
                            model = t.imageUrl, contentDescription = null,
                            contentScale = ContentScale.Crop,
                            placeholder = painterResource(R.drawable.default_cover),
                            error = painterResource(R.drawable.default_cover),
                            fallback = painterResource(R.drawable.default_cover),
                            modifier = Modifier.size(30.dp).background(Color(0xFF2A1C40)),
                        )
                        Spacer(Modifier.width(8.dp))
                        Column(Modifier.weight(1f)) {
                            Text(t.title, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                                color = Win98.Ink, maxLines = 1)
                            Text(t.artist, fontSize = 11.sp, color = Win98.InkDim, maxLines = 1)
                        }
                        Spacer(Modifier.width(6.dp))
                        Text(
                            if (paged != null) t.playlist.orEmpty() else PlayedTime.label(t.uts, System.currentTimeMillis()),
                            fontSize = 11.sp, color = Win98.InkDim,
                        )
                    }
                }
            }
        }
    }

    // One fixed-height line, so the list does not jump when a load starts: a progress bar while the
    // relay works (a search can take several seconds), otherwise why the list is the short one.
    val status = when {
        history.failed && paged == null -> R.string.history_unavailable
        history.failed -> R.string.history_page_failed
        else -> null
    }
    Box(Modifier.fillMaxWidth().height(18.dp).padding(top = 3.dp), contentAlignment = Alignment.CenterStart) {
        if (history.loading) {
            Win98IndeterminateProgressBar()
        } else status?.let {
            Text(stringResource(it), fontFamily = W95FA, fontSize = 11.sp, color = Win98.InkDim, maxLines = 1)
        }
    }
    if (paged != null) {
        Spacer(Modifier.height(4.dp))
        Pagination(
            page = paged.page, pages = paged.totalPages,
            previous = { historyVm.goTo(-1) }, next = { historyVm.goTo(1) },
        )
    }

    selected?.let { track ->
        TrackActionsDialog(
            track = TrackActionTarget(track.artist, track.title, artworkUrl = track.imageUrl),
            icon = R.drawable.ic_win_history,
            onDismiss = { selected = null },
        )
    }
}
