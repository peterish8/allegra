package com.peterish8.luvlyrics.social

import com.peterish8.luvlyrics.restore.SafeFiles
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** A Blend opens with what it was last time, for the listener it belongs to and nobody else. */
@RunWith(RobolectricTestRunner::class) class BlendShelfTest {
    @get:Rule val folder = TemporaryFolder()
    private var owner = "u1"
    private fun shelf() = BlendShelf(SafeFiles(folder.root), CoroutineScope(Dispatchers.Unconfined), Dispatchers.Unconfined) { owner }
    private fun ours() = JSONObject().put("id", "b1").put("name", "Ours")

    @Test fun `it is there after a restart, and not for somebody else`() = runBlocking {
        shelf().run { open(); keep(JSONArray().put(ours())); keep("b1", ours()) }
        shelf().run { open(); assertEquals("Ours", one("b1")?.optString("name")); assertEquals(1, all()?.length()) }
        owner = "u2"; shelf().run { open(); assertNull(one("b1")); assertNull(all()) }
    }
    @Test fun `a Blend that was left is gone, and signing out leaves nothing`() = runBlocking {
        val s = shelf(); s.open(); s.keep(JSONArray().put(ours())); s.keep("b1", ours()); s.drop("b1"); assertNull(s.one("b1")); assertEquals(0, s.all()?.length())
        s.keep("b1", ours()); s.forget(); s.keep("b1", ours()); assertNull(s.one("b1")); shelf().run { open(); assertNull(one("b1")) }
    }
}
