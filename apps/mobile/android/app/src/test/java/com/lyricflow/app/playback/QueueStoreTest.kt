package com.lyricflow.app.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import com.lyricflow.app.playback.QueueMath.RepeatKind
import java.io.File
import java.util.concurrent.Executor
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class QueueStoreTest {

    @get:Rule
    val folder = TemporaryFolder()

    /** Holds tasks until [runAll], in the order they arrived, like the engine's single writer under load. */
    private class HeldWriter : Executor {
        val tasks = ArrayDeque<Runnable>()
        override fun execute(command: Runnable) { tasks.addLast(command) }
        fun runAll() { while (tasks.isNotEmpty()) tasks.removeFirst().run() }
    }

    private fun file(): File = File(folder.root, "native-queue.json")

    @Test
    fun `a save queued before a clear cannot bring the cleared queue back`() {
        val writer = HeldWriter()
        val store = QueueStore(file(), writer)
        store.save("old queue")
        store.erase() // the listener cleared the queue while the save was still waiting to be written
        writer.runAll()
        assertFalse(file().exists())
    }

    @Test
    fun `a save after a clear is the queue that is kept`() {
        val writer = HeldWriter()
        val store = QueueStore(file(), writer)
        store.save("old queue")
        store.erase()
        store.save("new queue")
        writer.runAll()
        assertEquals("new queue", file().readText())
    }

    @Test
    fun `removing the last song erases a queue saved earlier`() {
        val writer = HeldWriter()
        val store = QueueStore(file(), writer)
        store.save("one song")
        writer.runAll()
        assertTrue(file().exists())
        store.erase()
        writer.runAll()
        assertFalse(file().exists())
        assertFalse(File(folder.root, "native-queue.json.tmp").exists())
    }

    @Test
    fun `a real single writer keeps the order under many interleaved requests`() {
        val writer = Executors.newSingleThreadExecutor()
        val store = QueueStore(file(), writer)
        repeat(50) { store.save("queue $it"); store.erase() }
        store.save("final")
        writer.shutdown()
        assertTrue(writer.awaitTermination(5, TimeUnit.SECONDS))
        assertEquals("final", file().readText())
    }

    @Test
    fun `requests after the writer shut down are dropped quietly`() {
        val writer = Executors.newSingleThreadExecutor()
        val store = QueueStore(file(), writer)
        writer.shutdown()
        store.save("late")
        store.erase()
        assertFalse(file().exists())
    }

    @Test
    fun `a saved snapshot is written whole and reads back the same`() {
        val writer = HeldWriter()
        val store = QueueStore(file(), writer)
        val snapshot = QueueSnapshot(
            tag = "library#7", index = 1, positionMs = 4_200L, shuffle = false, repeat = RepeatKind.ALL,
            items = listOf(QueueItemSpec("a", "file:///a.mp3", "A"), QueueItemSpec("b", "file:///b.mp3", "B")),
        )
        store.save(snapshot)
        writer.runAll()
        assertEquals(snapshot, QueueSnapshot.decode(file().readText()))
    }

    @Test
    fun `a read waits for the saves and erases queued before it`() {
        val writer = Executors.newSingleThreadExecutor()
        val store = QueueStore(file(), writer)
        store.save("first")
        store.erase()
        store.save("last word")
        assertEquals("last word", store.read())
        store.erase()
        assertNull(store.read())
        writer.shutdown()
    }

    @Test
    fun `a stuck writer cannot hold a read for ever`() {
        val writer = HeldWriter() // never runs: the read gives up and returns what is on disk
        file().writeText("on disk")
        val store = QueueStore(file(), writer)
        store.save("never written")
        assertEquals("on disk", store.read(timeoutMs = 50))
    }

    @Test
    fun `a read after the writer shut down still returns the file`() {
        val writer = Executors.newSingleThreadExecutor()
        file().writeText("kept")
        val store = QueueStore(file(), writer)
        writer.shutdown()
        assertEquals("kept", store.read())
    }
}
