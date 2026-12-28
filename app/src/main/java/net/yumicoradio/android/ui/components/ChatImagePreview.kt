// SPDX-FileCopyrightText: 2026 Yumi Co. Radio
// SPDX-License-Identifier: GPL-3.0-or-later

package net.yumicoradio.android.ui.components

import android.graphics.drawable.Animatable
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import coil.compose.AsyncImagePainter
import coil.compose.rememberAsyncImagePainter
import net.yumicoradio.android.chat.ChatMediaPolicy
import net.yumicoradio.android.chat.MediaLinks

/**
 * Sizes of the pictures already shown. A row is rebuilt each time it scrolls back into view, and an
 * unknown size takes the full 180 dp before shrinking: that pushed the row off screen again, so the
 * reader could never scroll up past a picture.
 */
private val imageSizes = LruCache<String, Size>(200)

/** Draws nothing, but gives the row its final height while the picture loads again. */
private class ReservedSizePainter(override val intrinsicSize: Size) : Painter() {
    override fun DrawScope.onDraw() = Unit
}

/** Inline chat image whose animated drawable runs only while its message can actually be seen. */
@Composable
fun ChatImagePreview(
    link: MediaLinks.Link,
    messageVisible: Boolean,
    onOpen: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val lifecycleOwner = LocalLifecycleOwner.current
    var foreground by remember(lifecycleOwner) {
        mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED))
    }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, _ ->
            foreground = lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val painter = rememberAsyncImagePainter(
        model = link.url,
        placeholder = imageSizes[link.url]?.let(::ReservedSizePainter),
    )
    val loadedSize = (painter.state as? AsyncImagePainter.State.Success)?.painter?.intrinsicSize
    if (loadedSize != null && loadedSize.isSpecified) SideEffect { imageSizes.put(link.url, loadedSize) }
    val animatable = (painter.state as? AsyncImagePainter.State.Success)
        ?.result?.drawable as? Animatable
    val isGif = remember(link) { ChatMediaPolicy.isAnimatedGif(link) }
    val allowAnimation = ChatMediaPolicy.shouldAnimateGif(isGif, messageVisible, foreground)

    DisposableEffect(animatable, allowAnimation) {
        if (allowAnimation) animatable?.start() else animatable?.stop()
        onDispose { animatable?.stop() }
    }

    Image(
        painter = painter,
        contentDescription = null,
        contentScale = ContentScale.Fit,
        modifier = modifier
            .padding(vertical = 2.dp)
            .heightIn(max = 180.dp)
            .sunkenDeep()
            .padding(2.dp)
            .tappable { onOpen(link.url) },
    )
}
