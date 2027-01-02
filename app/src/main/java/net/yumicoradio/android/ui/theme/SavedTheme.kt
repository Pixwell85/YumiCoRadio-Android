// SPDX-FileCopyrightText: 2026 Yumi Co. Radio
// SPDX-License-Identifier: GPL-3.0-or-later

package net.yumicoradio.android.ui.theme

/** A theme the user named. The list is stored as text, one per line: its code, then its name. */
data class SavedTheme(val name: String, val choice: ThemeChoice) {
    companion object {
        /** As on the site. */
        const val MAX_NAME = 30

        fun cleanName(raw: String): String = raw.filterNot(Char::isISOControl).trim().take(MAX_NAME).trim()

        fun encode(themes: List<SavedTheme>): String = themes.joinToString("\n") { "${it.choice.code()}\t${it.name}" }

        fun parse(raw: String?): List<SavedTheme> = raw.orEmpty().lines().mapNotNull { line ->
            val choice = ThemeChoice.fromCode(line.substringBefore('\t')) ?: return@mapNotNull null
            cleanName(line.substringAfter('\t', "")).takeIf(String::isNotEmpty)?.let { SavedTheme(it, choice) }
        }

        /** [themes] with this one at the end. The same name, whatever its case, is replaced. */
        fun add(themes: List<SavedTheme>, name: String, choice: ThemeChoice): List<SavedTheme> {
            val clean = cleanName(name).ifEmpty { return themes }
            return themes.filterNot { it.name.equals(clean, ignoreCase = true) } + SavedTheme(clean, choice)
        }
    }
}
