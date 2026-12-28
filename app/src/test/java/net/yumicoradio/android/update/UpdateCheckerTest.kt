// SPDX-FileCopyrightText: 2026 Yumi Co. Radio
// SPDX-License-Identifier: GPL-3.0-or-later

package net.yumicoradio.android.update

import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class UpdateCheckerTest {
    @Test
    fun `reads the suggested version code from the F-Droid package response`() {
        val json = """{"suggestedVersionCode":116,"packages":[{"versionName":"0.38.2008"}]}"""
        assertEquals(116, UpdateParser.suggestedVersionCode(json))
    }

    @Test
    fun `rejects missing malformed or non-positive version codes`() {
        assertNull(UpdateParser.suggestedVersionCode("{}"))
        assertNull(UpdateParser.suggestedVersionCode("not json"))
        assertNull(UpdateParser.suggestedVersionCode("""{"suggestedVersionCode":0}"""))
    }

    @Test
    fun `reads the tag of a GitHub release that has its APK`() {
        assertEquals("v1.1.2312", UpdateParser.releaseTag("""{"tag_name":"v1.1.2312","assets":[{"name":"yumicoradio-1.1.2312.apk"}]}"""))
        assertNull(UpdateParser.releaseTag("""{"tag_name":"v1.1.2312","assets":[]}"""))
        assertNull(UpdateParser.releaseTag("""{"tag_name":"../x","assets":[{"name":"a.apk"}]}"""))
        assertNull(UpdateParser.releaseTag("not json"))
    }

    @Test
    fun `reads the version code of this very project`() {
        val script = java.io.File("build.gradle.kts").readText()
        assertEquals(net.yumicoradio.android.BuildConfig.VERSION_CODE, UpdateParser.gradleVersionCode(script))
        assertNull(UpdateParser.gradleVersionCode("// versionCode = 12"))
    }

    @Test
    fun `an install outside the stores follows GitHub and is asked about it`() {
        for (client in listOf("org.fdroid.fdroid", "com.looker.droidify")) {
            assertEquals(UpdateSource.FDROID, UpdateSource.of(client))
            assertEquals(false, UpdateSource.needsQuestion(client))
        }
        for (other in listOf(null, "com.google.android.packageinstaller")) {
            assertEquals(UpdateSource.GITHUB, UpdateSource.of(other))
            assertEquals(true, UpdateSource.needsQuestion(other))
        }
        assertEquals(UpdateSource.GITHUB, UpdateSource.of("dev.imranr.obtainium"))
        assertEquals(false, UpdateSource.needsQuestion("dev.imranr.obtainium"))
    }
}
