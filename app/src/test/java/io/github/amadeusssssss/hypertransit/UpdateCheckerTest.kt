package io.github.amadeusssssss.hypertransit

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateCheckerTest {
    @Test
    fun rearBuildTracksItsUpstreamVersion() {
        assertFalse(UpdateChecker.isNewerVersion("v0.1.4", "0.1.4-rear.1"))
        assertTrue(UpdateChecker.isNewerVersion("v0.1.5", "0.1.4-rear.1"))
        assertTrue(UpdateChecker.isNewerVersion("v0.1.4", "0.1.4-beta-rear.2"))
        assertTrue(UpdateChecker.isNewerVersion("v0.1.4", "0.1.4-rear.preview"))
    }


    @Test
    fun `isNewerVersion compares semantic versions with optional v prefix and prerelease`() {
        assertTrue(UpdateChecker.isNewerVersion("v0.1.1", "0.1.0"))
        assertTrue(UpdateChecker.isNewerVersion("0.2.0", "v0.1.9"))
        assertTrue(UpdateChecker.isNewerVersion("1.0.0", "0.9.9"))
        assertTrue(UpdateChecker.isNewerVersion("0.1.0", "0.1.0-alpha"))

        assertFalse(UpdateChecker.isNewerVersion("v0.1.0", "0.1.0"))
        assertFalse(UpdateChecker.isNewerVersion("0.1.0", "0.1.1"))
        assertFalse(UpdateChecker.isNewerVersion("0.1.0-beta", "0.1.0"))
    }

    @Test
    fun `parseReleaseJson extracts apk asset and fallback url`() {
        val withApk = """
            {
              "tag_name": "v0.1.1",
              "html_url": "https://github.com/Amadeusssssss/HyperTransitIsland/releases/tag/v0.1.1",
              "body": "Fix native walk island yielding.",
              "assets": [
                {
                  "name": "SHA256SUMS.txt",
                  "browser_download_url": "https://example.com/SHA256SUMS.txt"
                },
                {
                  "name": "HyperTransitIsland-v0.1.1-release.apk",
                  "browser_download_url": "https://example.com/HyperTransitIsland-v0.1.1-release.apk"
                }
              ]
            }
        """.trimIndent()
        val parsed = UpdateChecker.parseReleaseJson(withApk)
        assertNotNull(parsed)
        assertEquals("v0.1.1", parsed!!.tagName)
        assertEquals("0.1.1", parsed.version)
        assertEquals("https://example.com/HyperTransitIsland-v0.1.1-release.apk", parsed.apkUrl)
        assertEquals("Fix native walk island yielding.", parsed.body)

        val withoutApk = """
            {
              "tag_name": "v0.1.2",
              "body": "Notes only",
              "assets": []
            }
        """.trimIndent()
        val parsedNoApk = UpdateChecker.parseReleaseJson(withoutApk)
        assertNotNull(parsedNoApk)
        assertEquals(UpdateChecker.RELEASES_PAGE, parsedNoApk!!.htmlUrl)
        assertNull(parsedNoApk.apkUrl)

        assertNull(UpdateChecker.parseReleaseJson("{}"))
        assertNull(UpdateChecker.parseReleaseJson("not json"))
    }

    @Test
    fun `formatReleaseNotes cleans markdown and drops full changelog line`() {
        val raw = """
            ## What's Changed
            - **Fix**: `cycling` leg rendering
            * Add update notes dialog

            **Full Changelog**: https://github.com/example/compare/v0.1.1...v0.1.2
        """.trimIndent()
        val expected = """
            What's Changed
            • Fix: cycling leg rendering
            • Add update notes dialog
        """.trimIndent()
        assertEquals(expected, UpdateChecker.formatReleaseNotes(raw))
        assertEquals("", UpdateChecker.formatReleaseNotes("   \n  "))
    }

    @Test
    fun `shouldAutoCheck respects toggle and cooldown interval`() {
        val interval = UpdateChecker.AUTO_CHECK_INTERVAL_MS
        assertFalse(UpdateChecker.shouldAutoCheck(enabled = false, lastCheckedMs = 0L, nowMs = 1_000_000L))
        assertTrue(UpdateChecker.shouldAutoCheck(enabled = true, lastCheckedMs = 0L, nowMs = 1_000_000L))
        assertFalse(
            UpdateChecker.shouldAutoCheck(
                enabled = true,
                lastCheckedMs = 1_000_000L,
                nowMs = 1_000_000L + interval - 1L,
            ),
        )
        assertTrue(
            UpdateChecker.shouldAutoCheck(
                enabled = true,
                lastCheckedMs = 1_000_000L,
                nowMs = 1_000_000L + interval,
            ),
        )
    }
}
