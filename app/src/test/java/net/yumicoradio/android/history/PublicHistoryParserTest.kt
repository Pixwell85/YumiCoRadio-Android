// SPDX-FileCopyrightText: 2026 Yumi Co. Radio
// SPDX-License-Identifier: GPL-3.0-or-later

package net.yumicoradio.android.history

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class PublicHistoryParserTest {
    private fun reply(page: Int = 1, pages: Int = 20, total: Int = 400, rows: String =
        """{"artist":"Hot Singles","title":"Ash (feat. Inky - TS)","played_at":1796246400}""") =
        """{"page":$page,"total_pages":$pages,"total":$total,"tracks":[$rows]}"""

    @Test
    fun `a well formed page is read`() {
        val page = assertNotNull(PublicHistoryParser.parse(reply()))
        assertEquals(1, page.page)
        assertEquals(20, page.totalPages)
        assertEquals(400, page.total)
        assertEquals(HistoryEntry("Hot Singles", "Ash (feat. Inky - TS)", 1796246400L), page.tracks.single())
    }

    @Test
    fun `a station cover URL is kept and a foreign one is dropped`() {
        val ours = "https://yumicoradio.net/api/station/yumi_co._radio/art/dd6c952398206d687f231513-1774807429.jpg"
        fun row(art: String) = """{"artist":"A","title":"T","played_at":5,"art":"$art"}"""
        assertEquals(ours, assertNotNull(PublicHistoryParser.parse(reply(rows = row(ours)))).tracks.single().imageUrl)
        listOf(
            "https://evil.test/api/station/x/art/dd6c952398206d687f231513-1.jpg",
            "http://yumicoradio.net/api/station/x/art/dd6c952398206d687f231513-1.jpg",
            "https://yumicoradio.net.evil.test/api/station/x/art/dd6c952398206d687f231513",
            "https://yumicoradio.net/x.js",
        ).forEach { assertNull(assertNotNull(PublicHistoryParser.parse(reply(rows = row(it)))).tracks.single().imageUrl, it) }
        assertNull(assertNotNull(PublicHistoryParser.parse(reply())).tracks.single().imageUrl)
    }

    @Test
    fun `an empty page is valid, as for a search with no result`() {
        assertEquals(0, assertNotNull(PublicHistoryParser.parse(reply(total = 0, pages = 1, rows = ""))).tracks.size)
    }

    @Test
    fun `replies the website would reject are dropped`() {
        assertNull(PublicHistoryParser.parse("not json"))
        assertNull(PublicHistoryParser.parse("""{"error":"x"}"""))
        assertNull(PublicHistoryParser.parse(reply(page = 0)))
        assertNull(PublicHistoryParser.parse(reply(page = 3, pages = 2)))
        assertNull(PublicHistoryParser.parse(reply(total = -1)))
        assertNull(PublicHistoryParser.parse(reply(rows = """{"artist":"A","title":"T","played_at":0}""")))
        assertNull(PublicHistoryParser.parse(reply(rows = """{"artist":1,"title":"T","played_at":5}""")))
        assertNull(PublicHistoryParser.parse(reply(rows = """{"title":"T","played_at":5}""")))
    }

    @Test
    fun `more than twenty tracks on a page is rejected`() {
        val row = """{"artist":"A","title":"T","played_at":5}"""
        assertNull(PublicHistoryParser.parse(reply(rows = List(21) { row }.joinToString(","))))
        assertNotNull(PublicHistoryParser.parse(reply(rows = List(20) { row }.joinToString(","))))
    }
}
