// SPDX-FileCopyrightText: 2026 Yumi Co. Radio
// SPDX-License-Identifier: GPL-3.0-or-later

package net.yumicoradio.android.widget

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class WidgetPlanTest {
    private val sizes = (180..900 step 10).flatMap { w -> (40..900 step 10).map { h -> WidgetPlan(w.toFloat(), h.toFloat()) } }

    @Test
    fun `the song always keeps some room, whatever the size`() {
        for (plan in sizes) for (list in listOf(true, false)) {
            if (list && !plan.listFits) continue
            val cover = plan.cover(list)
            val inside = plan.glass.right - plan.glass.left - 2 * WidgetPlan.PAD
            assertTrue((if (cover > 0f) inside - cover - 9f else inside) >= 50f, "$plan")
            if (plan.tall) assertTrue(cover + WidgetPlan.NAMES <= plan.glass.bottom - plan.glass.top - 2 * WidgetPlan.PAD + 1f, "$plan")
            // Heading and two songs.
            if (list) assertTrue(plan.glass.bottom - plan.glass.top - 2 * WidgetPlan.PAD - cover - WidgetPlan.NAMES - 8f >= 48f, "$plan")
        }
    }

    @Test
    fun `every key is large enough and stays inside, clear of the glass`() {
        for (plan in sizes) for ((key, at) in plan.keys) {
            assertTrue(at.right - at.left >= 48f && at.bottom - at.top >= 30f, "$key $plan")
            assertTrue(at.left >= 0f && at.top >= 0f && at.right <= plan.width && at.bottom <= plan.height, "$key $plan")
            assertTrue(at.left >= plan.glass.right || at.top >= plan.glass.bottom, "$key $plan")
        }
    }

    @Test
    fun `the classic window keeps room for the song and for its keys`() {
        for (w in 180..900 step 10) for (h in 50..900 step 10) {
            val plan = ClassicPlan(w.toFloat(), h.toFloat())
            assertTrue(plan.fields.right - plan.fields.left >= 75f && plan.fields.bottom - plan.fields.top >= 36f, "$plan")
            if (plan.listFits) assertTrue(plan.body.bottom - plan.listTop >= 21f + 30f, "$plan")
            for ((key, at) in plan.keys) {
                assertTrue(at.right - at.left >= 44f && at.bottom - at.top >= 36f, "$key $plan")
                assertTrue(at.left >= plan.body.right || at.top >= plan.body.bottom, "$key $plan")
            }
        }
    }

    @Test
    fun `the mini player stays low in a high row`() {
        for (w in 180..900 step 10) for (h in 50..220 step 10) {
            val plan = ClassicPlan(w.toFloat(), h.toFloat(), mini = true)
            assertTrue(!plan.full && !plan.listFits && plan.fields.right - plan.fields.left >= 75f, "$plan")
        }
    }

    /** The picture and the touch areas are separate files: they must agree on the keys and their order. */
    @Test
    fun `each layout has the keys of its plan`() {
        fun layout(name: String) = listOf(File("src/main/res/layout/$name.xml"), File("app/src/main/res/layout/$name.xml")).first { it.isFile }.readText()
        val files = mapOf(
            "widget_radio" to WidgetPlan(250f, 60f), "widget_radio_stack" to WidgetPlan(260f, 100f),
            "widget_radio_trio" to WidgetPlan(340f, 100f), "widget_radio_window" to WidgetPlan(260f, 200f),
        )
        for ((name, plan) in files) {
            val text = layout(name)
            val order = Regex("@\\+id/widget_(like|play|dislike)").findAll(text).map { it.groupValues[1].uppercase() }.toList()
            assertEquals(plan.keys.entries.sortedWith(compareBy({ it.value.left }, { it.value.top })).map { it.key.name }, order, name)
            assertTrue("\"${WidgetPlan.KEY.toInt()}dp\"" in text && "paddingEnd=\"${WidgetPlan.EDGE.toInt()}dp\"" in text, name)
        }
        val low = layout("widget_classic_low")
        assertTrue("paddingTop=\"${ClassicPlan.TOP.toInt()}dp\"" in low && "\"${ClassicPlan.KEY.toInt()}dp\"" in low)
        val full = layout("widget_classic")
        assertTrue("paddingBottom=\"${ClassicPlan.STATUS.toInt()}dp\"" in full && "\"${ClassicPlan.KEY_ROW.toInt()}dp\"" in full)
    }
}
