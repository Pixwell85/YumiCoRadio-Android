// SPDX-FileCopyrightText: 2026 Yumi Co. Radio
// SPDX-License-Identifier: GPL-3.0-or-later

package net.yumicoradio.android.chat

import net.yumicoradio.android.R
import androidx.annotation.StringRes

/**
 * How big the chat text is drawn. A multiplier over the default sizes rather than absolute points,
 * so every piece of chat text — messages, the user list, the composer — scales together and keeps
 * its proportions.
 */
enum class ChatFontSize(val id: String, @param:StringRes val label: Int, val scale: Float) {
    SMALL("small", R.string.font_small, 0.85f),
    NORMAL("normal", R.string.font_normal, 1f),
    LARGE("large", R.string.font_large, 1.2f);

    companion object {
        val DEFAULT = NORMAL
        fun fromId(id: String?): ChatFontSize = entries.firstOrNull { it.id == id } ?: DEFAULT
    }
}
