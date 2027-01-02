// SPDX-FileCopyrightText: 2026 Yumi Co. Radio
// SPDX-License-Identifier: GPL-3.0-or-later

package net.yumicoradio.android.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import net.yumicoradio.android.ui.theme.W95FA
import net.yumicoradio.android.ui.theme.Win98

/**
 * A Win9x tab control: a strip of tabs over a raised panel, the 98.css `menu[role=tablist]`
 * idiom reimplemented in Compose (98.css is MIT, credited in ATTRIBUTION.md).
 *
 * The selected tab stands 2dp taller and drops over the panel's top edge, so it reads as the front
 * card of the stack; the others sit back with the panel's lit edge running under them. Tabs share
 * the width equally: on a phone a tab is a thumb target, not a label-sized sliver.
 */
@Composable
fun Win98Tabs(
    labels: List<String>,
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    enabled: (Int) -> Boolean = { true },
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().zIndex(1f)) {
            labels.forEachIndexed { i, label ->
                val front = i == selected
                val on = enabled(i)
                Box(
                    Modifier
                        .weight(1f)
                        .padding(top = if (front) 0.dp else 3.dp)
                        .heightIn(min = if (front) 40.dp else 37.dp)
                        .offset(y = if (front) 2.dp else 0.dp)
                        .background(Win98.Face)
                        .drawBehind { tabEdges(front) }
                        .selectable(
                            selected = front, interactionSource = null, indication = null,
                            enabled = on, role = Role.Tab,
                        ) { onSelect(i) },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        label, fontFamily = W95FA, fontSize = 11.sp, maxLines = 1,
                        color = if (on) Win98.Ink else Win98.DisabledInk,
                    )
                }
            }
        }
        Column(
            Modifier.fillMaxWidth().weight(1f).background(Win98.Face).raised().padding(8.dp),
            content = content,
        )
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.tabEdges(front: Boolean) {
    val t = 1.dp.toPx()
    val w = size.width
    val h = size.height
    // Lit outer ring left and top, softer inner ring inside it; dark edge and shadow on the right.
    drawRect(Win98.Highlight, Offset(0f, t), Size(t, h - t))
    drawRect(Win98.Highlight, Offset(t, 0f), Size(w - 2 * t, t))
    drawRect(Win98.FaceLit, Offset(t, t), Size(t, h - t))
    drawRect(Win98.FaceLit, Offset(2 * t, t), Size(w - 4 * t, t))
    drawRect(Win98.DarkEdge, Offset(w - t, t), Size(t, h - t))
    drawRect(Win98.Shadow, Offset(w - 2 * t, t), Size(t, h - t))
    // A back tab stands on the panel: the panel's lit top edge runs under it.
    if (!front) drawRect(Win98.Highlight, Offset(0f, h - t), Size(w, t))
}
