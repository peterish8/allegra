package com.peterish8.luvlyrics.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdatesTest {
    private val sha = "a".repeat(64)
    private val assets = Assets("https://github.com/o/r/releases/download/t/luvlyrics.apk", 10, "https://github.com/o/r/releases/download/t/luvlyrics.json")
    private fun asset(name: String, url: String, size: Int = 10) = """{"name":"$name","browser_download_url":"$url","size":$size}"""

    @Test fun aReleaseNeedsBothFilesFromGitHub() {
        val apk = asset("luvlyrics.apk", assets.apk); val about = asset("luvlyrics.json", assets.about)
        assertEquals(assets, assetsOf("""{"assets":[$apk,$about]}"""))
        assertNull(assetsOf("""{"assets":[$apk]}"""))
        assertNull(assetsOf("""{"assets":[$about,${asset("luvlyrics.apk", "https://example.com/luvlyrics.apk")}]}"""))
        assertNull(assetsOf("not json"))
    }

    @Test fun theDescriptionMustNameOneExactFile() {
        val notes = (1..6).joinToString(",") { """{"version":"2.0.$it","date":"2026-12-30","items":["Better $it"]}""" }
        val r = releaseOf("""{"version":"2.0.1","versionCode":7,"sha256":"${sha.uppercase()}","notes":[$notes]}""", assets)!!
        assertEquals(7L, r.code); assertEquals(sha, r.sha256); assertEquals(10L, r.size)
        assertEquals(listOf("2.0.1", "2.0.2", "2.0.3", "2.0.4"), r.notes.map { it.version })
        assertNull(releaseOf("""{"version":"2.0.1","versionCode":7,"sha256":"short"}""", assets))
        assertNull(releaseOf("""{"version":"2.0.1","sha256":"$sha"}""", assets))
        assertNull(releaseOf("<html>", assets))
    }

    @Test fun onlyAHigherVersionCodeIsNewer() { assertTrue(isNewer(8, 7)); assertFalse(isNewer(7, 7)); assertFalse(isNewer(6, 7)) }

    @Test fun aBackgroundCheckWaitsSixHours() {
        val six = 6L * 60 * 60 * 1000; val last = 1_000_000_000L
        assertTrue(isDue(0, last)); assertFalse(isDue(last, last + six - 1)); assertTrue(isDue(last, last + six)); assertTrue(isDue(last, last - 1))
    }
}
