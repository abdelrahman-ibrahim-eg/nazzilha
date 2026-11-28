package com.junkfood.seal.util

import android.content.Context
import java.io.File
import java.security.MessageDigest
import okhttp3.OkHttpClient
import okhttp3.Request

/** Downloads and verifies the HTDemucs ONNX model (one-time, ~290 MB). */
object MusicModelManager {

    private const val MODEL_URL =
        "https://huggingface.co/soniqo/HTDemucs-Android/resolve/main/htdemucs.onnx"
    private const val MODEL_SHA256 =
        "d2b401f322558cd57d67a752ed7be3fa55178a0626011eda8ac7bb74e17280c0"
    const val MODEL_SIZE_BYTES = 304_321_552L

    private val client = OkHttpClient()

    fun modelFile(context: Context): File = File(context.filesDir, "models/htdemucs.onnx")

    fun isModelReady(context: Context): Boolean {
        val f = modelFile(context)
        return f.exists() && f.length() == MODEL_SIZE_BYTES
    }

    /** Downloads the model with byte progress. Throws on network or hash failure. */
    fun ensureModel(context: Context, onProgress: (Float) -> Unit, isCancelled: () -> Boolean): File {
        val dest = modelFile(context)
        if (isModelReady(context)) return dest
        if (dest.exists()) dest.delete()
        val part = File(dest.parentFile!!.apply { mkdirs() }, "htdemucs.onnx.part")
        if (part.exists()) part.delete()

        client
            .newCall(Request.Builder().url(MODEL_URL).build())
            .execute()
            .use { response ->
                check(response.isSuccessful) { "model download failed: ${response.code}" }
                val body = response.body
                val total = body.contentLength().takeIf { it > 0 } ?: MODEL_SIZE_BYTES
                val digest = MessageDigest.getInstance("SHA-256")
                body.byteStream().use { ins ->
                    part.outputStream().buffered().use { out ->
                        val buf = ByteArray(256 * 1024)
                        var read = 0L
                        while (true) {
                            if (isCancelled()) {
                                part.delete()
                                throw MusicSeparator.CancelledException()
                            }
                            val n = ins.read(buf)
                            if (n < 0) break
                            digest.update(buf, 0, n)
                            out.write(buf, 0, n)
                            read += n
                            onProgress(read.toFloat() / total)
                        }
                    }
                }
                val hash = digest.digest().joinToString("") { "%02x".format(it) }
                if (!hash.equals(MODEL_SHA256, ignoreCase = true)) {
                    part.delete()
                    throw IllegalStateException("model checksum mismatch")
                }
            }
        check(part.renameTo(dest)) { "could not finalize model file" }
        return dest
    }
}
