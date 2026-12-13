package com.lyricflow.app.playback

import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executor
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.TimeUnit

/**
 * The one owner of the saved queue file. Saves and erases go through the same single writer, in the order
 * they were asked for, so an erase (the queue was cleared, or its last song was removed) can never be undone
 * by a save that was queued before it and ran after it — the bug that brought a cleared queue back at launch.
 *
 * A save is written whole next to the real file and renamed over it, so a kill mid-write leaves the last good
 * file, never half of a new one. [writer] must run tasks one at a time, in order (a single-thread executor).
 */
class QueueStore(
    private val file: File,
    private val writer: Executor,
    private val warn: (String) -> Unit = {},
) {
    /** Encoding a long playlist must not block transport taps on the player thread. */
    fun save(snapshot: QueueSnapshot) = submit { write(snapshot.encode()) }

    fun save(text: String) = submit { write(text) }

    private fun write(text: String) {
        val temp = File(file.parentFile, file.name + ".tmp")
        temp.writeText(text)
        if (!temp.renameTo(file)) {
            temp.delete()
            warn("queue not saved: could not replace the saved file")
        }
    }

    /**
     * The saved text once every save and erase queued before this call has run, or null when nothing is saved. A
     * service that restarts reads here, so the queue it puts back is the old service's last word. The wait is
     * bounded: a stuck disk falls back to whatever file is there.
     */
    fun read(timeoutMs: Long = READ_WAIT_MS): String? {
        val drained = CountDownLatch(1)
        try {
            writer.execute { drained.countDown() }
            drained.await(timeoutMs, TimeUnit.MILLISECONDS)
        } catch (_: RejectedExecutionException) {
            // Nothing more can be queued, so nothing is pending behind this read.
        }
        return try {
            file.takeIf { it.isFile }?.readText()
        } catch (e: Exception) {
            warn("saved queue unreadable: ${e.message}")
            null
        }
    }

    /** Queues removing the saved queue, behind every save already queued. */
    fun erase() = submit {
        File(file.parentFile, file.name + ".tmp").delete()
        if (file.exists() && !file.delete()) warn("saved queue not removed")
    }

    private fun submit(task: () -> Unit) {
        try {
            writer.execute {
                try {
                    task()
                } catch (e: Exception) {
                    warn("queue store: ${e.message}")
                }
            }
        } catch (_: RejectedExecutionException) {
            // The service is going away and the writer is already shut down: the last request went out.
        }
    }

    companion object {
        private const val READ_WAIT_MS = 1_000L

        /**
         * One writer for the whole process. Each playback service builds a new engine; with a writer per engine
         * a restarted service could read the file before the old engine's final save had been written.
         */
        val sharedWriter: ExecutorService by lazy {
            Executors.newSingleThreadExecutor { task -> Thread(task, "queue-store").apply { isDaemon = true } }
        }
    }
}
