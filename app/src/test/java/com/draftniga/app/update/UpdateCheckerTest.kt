package com.draftniga.app.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateCheckerTest {
    @Test
    fun comparesNumericSemverTags() {
        assertTrue(UpdateChecker.isNewerVersion("v1.2.3", "1.0.0"))
        assertTrue(UpdateChecker.isNewerVersion("1.10.0", "1.9.9"))
        assertFalse(UpdateChecker.isNewerVersion("v1.0.0", "1.0.0"))
        assertFalse(UpdateChecker.isNewerVersion("v0.9.9", "1.0.0"))
        assertEquals(0, UpdateChecker.compareVersions("v1.0", "1.0.0"))
        assertEquals(null, UpdateChecker.compareVersions("latest", "1.0.0"))
    }

    @Test
    fun parsesLatestReleaseAndApkAsset() {
        val json = """
            {
              "tag_name": "v1.2.3",
              "html_url": "https://github.com/example/repo/releases/tag/v1.2.3",
              "assets": [
                {"name": "notes.txt", "browser_download_url": "https://example.com/notes.txt"},
                {"name": "app-release.apk", "browser_download_url": "https://example.com/app-release.apk"}
              ]
            }
        """.trimIndent()
        val release = UpdateChecker.parseLatestRelease(json)
        assertNotNull(release)
        assertEquals("1.2.3", release!!.tag)
        assertEquals("https://example.com/app-release.apk", release.apkUrl)
        assertEquals("https://github.com/example/repo/releases/tag/v1.2.3", release.releaseUrl)
    }
}
