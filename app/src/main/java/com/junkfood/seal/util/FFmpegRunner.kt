package com.junkfood.seal.util

import android.content.Context
import java.io.File

/** Runs the ffmpeg binary bundled by youtubedl-android (extracted at app init). */
object FFmpegRunner {

    private fun findBinary(context: Context): File {
        val root = File(context.noBackupFilesDir, "youtubedl-android")
        root.walkTopDown().forEach { f ->
            if (f.isFile && f.name == "ffmpeg" && f.canExecute()) return f
        }
        throw IllegalStateException("ffmpeg binary not found under ${root.absolutePath}")
    }

    /**
     * Runs ffmpeg with [args] (no leading "ffmpeg"), draining combined output.
     * Returns the process exit code; destroys the process when [isCancelled].
     */
    fun run(context: Context, args: List<String>, isCancelled: () -> Boolean = { false }): Int {
        val bin = findBinary(context)
        val pb = ProcessBuilder(listOf(bin.absolutePath) + args)
        pb.redirectErrorStream(true)
        pb.environment()["HOME"] = context.cacheDir.absolutePath
        val process = pb.start()
        val reader = process.inputStream.bufferedReader()
        val drain =
            Thread {
                try {
                    while (reader.readLine() != null) {}
                } catch (_: Exception) {}
            }
        drain.start()
        while (true) {
            try {
                val rc = process.exitValue()
                drain.join(2000)
                return rc
            } catch (_: IllegalThreadStateException) {
                if (isCancelled()) {
                    process.destroy()
                    Thread.sleep(500)
                    process.destroyForcibly()
                    return -1
                }
                Thread.sleep(200)
            }
        }
    }
}
