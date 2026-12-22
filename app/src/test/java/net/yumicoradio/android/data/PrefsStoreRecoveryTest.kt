// SPDX-FileCopyrightText: 2026 Yumi Co. Radio
// SPDX-License-Identifier: GPL-3.0-or-later

package net.yumicoradio.android.data

import androidx.datastore.core.CorruptionException
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/** GitHub issue 1: a hand-edited settings file left the app on a blank screen. */
class PrefsStoreRecoveryTest {
    @get:Rule val folder = TemporaryFolder()

    @Test
    fun `an unreadable settings file falls back to defaults and can be written again`() = runBlocking {
        val file = folder.newFile("yumi_prefs.preferences_pb").apply { writeText("#ff00ff edited by hand") }
        val store = PreferenceDataStoreFactory.create(corruptionHandler = resetUnreadableSettings) { file }
        val key = stringPreferencesKey("chat_nick_color")

        assertEquals(null, store.data.first()[key])
        store.edit { it[key] = "#0000fc" }
        assertEquals("#0000fc", store.data.first()[key])
    }

    @Test
    fun `without the reset the same file cannot be read at all`() = runBlocking {
        val file = folder.newFile("yumi_prefs.preferences_pb").apply { writeText("#ff00ff edited by hand") }
        assertFailsWith<CorruptionException> { PreferenceDataStoreFactory.create { file }.data.first() }
        Unit
    }

    @Test
    fun `a stored nickname colour that is not a colour means automatic`() {
        assertEquals("#0000fc", nickColorOrAuto("#0000fc"))
        for (bad in listOf(null, "", "red-ish", "#zzzzzz", "#fff", "0000fc", "#0000fc0")) {
            assertEquals("", nickColorOrAuto(bad), "$bad")
        }
    }
}
