// SPDX-FileCopyrightText: 2026 Yumi Co. Radio
// SPDX-License-Identifier: GPL-3.0-or-later

package net.yumicoradio.android.util

import androidx.annotation.StringRes

/**
 * String resources for code that has no Context: the account and ratings clients word their errors
 * deep in the network layer. The app installs [resolve] at startup; until then (and in JVM tests)
 * callers fall back to their English text.
 */
object AppText {
    @Volatile var resolve: (Int) -> String? = { null }

    fun get(@StringRes id: Int, english: String): String = resolve(id) ?: english
}
