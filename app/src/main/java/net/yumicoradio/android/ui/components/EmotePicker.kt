// SPDX-FileCopyrightText: 2026 Yumi Co. Radio
// SPDX-License-Identifier: GPL-3.0-or-later

package net.yumicoradio.android.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import net.yumicoradio.android.R
import net.yumicoradio.android.YumiApp
import net.yumicoradio.android.chat.Emotes
import net.yumicoradio.android.ui.theme.*

private const val RECENT_TAB = 0

/**
 * The emote picker, as on the website: the recent emotes, then one tab per category, and a search
 * box over all of them. Tapping an emote gives its shortcut and leaves the picker open.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EmotePicker(onPick: (String) -> Unit, modifier: Modifier = Modifier) {
    val prefs = (LocalContext.current.applicationContext as YumiApp).prefs
    val scope = rememberCoroutineScope()
    var tab by rememberSaveable { mutableIntStateOf(-1) }
    var query by rememberSaveable { mutableStateOf("") }
    // Read when the tab is opened, not live: an emote must not move away under the finger.
    var recent by remember { mutableStateOf(emptyList<Emotes.Emote>()) }
    LaunchedEffect(tab) {
        if (tab > RECENT_TAB) return@LaunchedEffect
        recent = prefs.recentEmotes.first().mapNotNull(Emotes.BY_SHORTCUT::get)
        if (tab < 0) tab = if (recent.isEmpty()) RECENT_TAB + 1 else RECENT_TAB
    }
    val search = query.trim()
    val shown = remember(tab, search, recent) {
        when {
            search.isNotEmpty() -> Emotes.search(search)
            tab <= RECENT_TAB -> recent
            else -> Emotes.CATEGORIES[tab - 1].emotes
        }
    }
    fun pick(emote: Emotes.Emote) {
        scope.launch { prefs.addRecentEmote(emote.shortcut) }
        onPick(emote.shortcut)
    }

    Column(modifier.fillMaxWidth().background(Win98.Face).raised().padding(3.dp)) {
        Row(Modifier.fillMaxWidth()) {
            for (index in 0..Emotes.CATEGORIES.size) {
                val category = Emotes.CATEGORIES.getOrNull(index - 1)
                val label = stringResource(category?.label ?: R.string.emotes_recent)
                val selected = search.isEmpty() && index == tab
                Box(
                    Modifier.weight(1f).height(36.dp)
                        .background(if (selected) Win98.FaceLit else Win98.Face)
                        .then(if (selected) Modifier.sunken() else Modifier.raised())
                        .selectable(selected, role = Role.Tab) { query = ""; tab = index }
                        .semantics { contentDescription = label },
                    contentAlignment = Alignment.Center,
                ) {
                    AsyncImage(
                        model = "file:///android_asset/emotes/${category?.icon ?: "joi3_288.png"}",
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }
        Spacer(Modifier.height(3.dp))
        val hint = stringResource(R.string.emotes_search)
        Box(Modifier.fillMaxWidth().background(Win98.Sunken).sunken().padding(horizontal = 6.dp, vertical = 7.dp)) {
            if (query.isEmpty()) Text(hint, color = Win98.InkDim, fontFamily = W95FA, fontSize = 12.sp, maxLines = 1)
            BasicTextField(
                value = query,
                onValueChange = { query = it },
                singleLine = true,
                keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Search),
                // As on the site, the keyboard's own key takes the first result.
                keyboardActions = KeyboardActions(onSearch = { if (search.isNotEmpty()) shown.firstOrNull()?.let(::pick) }),
                textStyle = TextStyle(color = Win98.Ink, fontFamily = W95FA, fontSize = 12.sp),
                cursorBrush = SolidColor(Win98.Ink),
                modifier = Modifier.fillMaxWidth().semantics { contentDescription = hint },
            )
        }
        Spacer(Modifier.height(3.dp))
        // The keyboard already takes half of the screen: leave some of the rest to the conversation.
        val height = if (WindowInsets.isImeVisible) 84.dp else 160.dp
        Box(Modifier.fillMaxWidth().height(height).background(Win98.Sunken).sunkenDeep().padding(3.dp)) {
            if (shown.isEmpty()) {
                Text(
                    stringResource(if (search.isEmpty()) R.string.emotes_no_recent else R.string.emotes_no_result),
                    color = Win98.InkDim, fontFamily = W95FA, fontSize = 11.sp,
                    modifier = Modifier.align(Alignment.Center).padding(12.dp),
                )
            }
            key(tab, search) {
                val grid = rememberLazyGridState()
                LazyVerticalGrid(
                    state = grid,
                    columns = GridCells.Adaptive(36.dp),
                    modifier = Modifier.fillMaxSize().win98ScrollBar(grid),
                ) {
                    items(shown, key = { it.shortcut }) { emote ->
                        Box(
                            // No bevel: every emote framed as a button is a wall of edges, and the
                            // site's picker is plain images too.
                            Modifier.padding(2.dp).size(32.dp).tappable { pick(emote) },
                            contentAlignment = Alignment.Center,
                        ) {
                            AsyncImage(
                                model = emote.assetPath,
                                contentDescription = emote.shortcut,
                                modifier = Modifier.size(26.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}
