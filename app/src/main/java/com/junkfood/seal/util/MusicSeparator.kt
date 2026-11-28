package com.junkfood.seal.util

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer

/**
 * On-device music removal using the HTDemucs ONNX model (MIT, soniqo/HTDemucs-Android).
 * Ported from demixr-app's OnnxDemixingEngine (MIT): chunked overlap-add with a
 * triangular window, matching the reference demucs-onnx implementation.
 * Only the vocals stem (= speech) is kept; drums/bass/other are discarded.
 */
object MusicSeparator {

    const val SAMPLE_RATE = 44100
    const val CHANNELS = 2
    const val SEGMENT = 343980 // 7.8 s @ 44.1 kHz, baked into the model input
    const val OVERLAP = SEGMENT / 4
    const val STRIDE = SEGMENT - OVERLAP
    private const val VOCALS_ROW = 3 // stems order: drums, bass, other, vocals

    class CancelledException : Exception("cancelled")

    /** Reads a PCM s16le WAV into interleaved shorts. Returns (samples, frames). */
    private fun readWavPcm16(file: File): Pair<ShortArray, Int> {
        BufferedInputStream(FileInputStream(file)).use { ins ->
            val header = ByteArray(12)
            check(ins.read(header) == 12) { "bad wav" }
            check(String(header, 0, 4) == "RIFF" && String(header, 8, 4) == "WAVE") { "not wav" }
            var dataSize = -1
            var audioFormat = 1
            var channels = CHANNELS
            var rate = SAMPLE_RATE
            while (true) {
                val chunkHeader = ByteArray(8)
                if (ins.read(chunkHeader) < 8) break
                val id = String(chunkHeader, 0, 4)
                val size = ByteBuffer.wrap(chunkHeader, 4, 4).order(ByteOrder.LITTLE_ENDIAN).int
                when (id) {
                    "fmt " -> {
                        val fmt = ByteArray(size)
                        check(ins.read(fmt) == size)
                        val bb = ByteBuffer.wrap(fmt).order(ByteOrder.LITTLE_ENDIAN)
                        audioFormat = bb.short.toInt()
                        channels = bb.short.toInt()
                        rate = bb.int
                    }
                    "data" -> {
                        dataSize = size
                        break
                    }
                    else -> ins.skip(size.toLong() + (size % 2))
                }
            }
            check(dataSize > 0) { "no data chunk" }
            check(audioFormat == 1 && channels == CHANNELS && rate == SAMPLE_RATE) {
                "unexpected wav format: fmt=$audioFormat ch=$channels rate=$rate"
            }
            val raw = ByteArray(dataSize)
            var off = 0
            while (off < dataSize) {
                val n = ins.read(raw, off, dataSize - off)
                if (n <= 0) break
                off += n
            }
            val shorts = ShortArray(off / 2)
            ByteBuffer.wrap(raw, 0, off).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(shorts)
            return shorts to off / 2 / CHANNELS
        }
    }

    private fun writeWavHeader(out: BufferedOutputStream, frames: Int) {
        val dataSize = frames * CHANNELS * 2
        val bb = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
        bb.put("RIFF".toByteArray())
        bb.putInt(36 + dataSize)
        bb.put("WAVE".toByteArray())
        bb.put("fmt ".toByteArray())
        bb.putInt(16)
        bb.putShort(1) // PCM
        bb.putShort(CHANNELS.toShort())
        bb.putInt(SAMPLE_RATE)
        bb.putInt(SAMPLE_RATE * CHANNELS * 2)
        bb.putShort((CHANNELS * 2).toShort())
        bb.putShort(16)
        bb.put("data".toByteArray())
        bb.putInt(dataSize)
        out.write(bb.array())
    }

    private fun buildWindow(): FloatArray {
        val w = FloatArray(SEGMENT) { 1f }
        for (i in 0 until OVERLAP) {
            val v = i.toFloat() / (OVERLAP - 1)
            w[i] = v
            w[SEGMENT - 1 - i] = v
        }
        return w
    }

    /**
     * Separates [wavIn] (PCM16, stereo, 44.1 kHz) and writes the vocals stem
     * to [wavOut]. [onProgress] gets 0..1 after each segment. Throws
     * [CancelledException] when [isCancelled] returns true.
     */
    fun separateVocals(
        modelFile: File,
        wavIn: File,
        wavOut: File,
        onProgress: (Float) -> Unit,
        isCancelled: () -> Boolean,
    ) {
        val (pcm, totalFrames) = readWavPcm16(wavIn)
        require(totalFrames > 0) { "empty audio" }

        val env = OrtEnvironment.getEnvironment()
        val options =
            OrtSession.SessionOptions().apply {
                // NO_OPT: ORT's default constant-folds the in-graph STFT into huge
                // tensors (~5 GB peak). Disabled, peak stays near one segment.
                setOptimizationLevel(OrtSession.SessionOptions.OptLevel.NO_OPT)
                runCatching { setMemoryPatternOptimization(false) }
                setIntraOpNumThreads(4)
            }

        val window = buildWindow()
        val inputBuf = FloatArray(CHANNELS * SEGMENT)
        val acc = Array(CHANNELS) { FloatArray(SEGMENT) }
        val weight = FloatArray(SEGMENT)
        val nChunks = ((totalFrames + STRIDE - 1) / STRIDE).coerceAtLeast(1)

        BufferedOutputStream(FileOutputStream(wavOut)).use { wav ->
            writeWavHeader(wav, totalFrames)
            val outBytes = ByteArray(SEGMENT * CHANNELS * 2)
            val outBb = ByteBuffer.wrap(outBytes).order(ByteOrder.LITTLE_ENDIAN)

            env.createSession(modelFile.absolutePath, options).use { session ->
                val inputName = session.inputNames.first()
                var base = 0
                for (i in 0 until nChunks) {
                    if (isCancelled()) throw CancelledException()
                    val start = i * STRIDE
                    val chunkLen = minOf(start + SEGMENT, totalFrames) - start

                    // channel-major [1, 2, SEGMENT], zero-padded
                    java.util.Arrays.fill(inputBuf, 0f)
                    for (c in 0 until CHANNELS) {
                        val off = c * SEGMENT
                        for (k in 0 until chunkLen) {
                            inputBuf[off + k] = pcm[(start + k) * CHANNELS + c] / 32768f
                        }
                    }

                    val tensor =
                        OnnxTensor.createTensor(
                            env,
                            FloatBuffer.wrap(inputBuf),
                            longArrayOf(1, CHANNELS.toLong(), SEGMENT.toLong()),
                        )
                    val stems: FloatBuffer
                    tensor.use { t ->
                        session.run(mapOf(inputName to t)).use { result ->
                            stems = (result.get(0) as OnnxTensor).floatBuffer
                            // overlap-add only the vocals stem
                            for (c in 0 until CHANNELS) {
                                val outBase = (VOCALS_ROW * CHANNELS + c) * SEGMENT
                                val dst = acc[c]
                                for (k in 0 until chunkLen) {
                                    dst[k] += stems.get(outBase + k) * window[k]
                                }
                            }
                        }
                    }
                    for (k in 0 until chunkLen) weight[k] += window[k]

                    // finalize samples no later chunk touches
                    val isLast = i == nChunks - 1
                    val flushEnd = if (isLast) totalFrames else (i + 1) * STRIDE
                    val flushCount = flushEnd - base

                    outBb.clear()
                    for (k in 0 until flushCount) {
                        val w = if (weight[k] < 1e-8f) 1e-8f else weight[k]
                        for (c in 0 until CHANNELS) {
                            var v = acc[c][k] / w
                            if (v > 1f) v = 1f else if (v < -1f) v = -1f
                            outBb.putShort((v * 32767f).toInt().toShort())
                        }
                    }
                    wav.write(outBytes, 0, flushCount * CHANNELS * 2)

                    if (!isLast) {
                        val keep = SEGMENT - flushCount
                        for (c in 0 until CHANNELS) {
                            System.arraycopy(acc[c], flushCount, acc[c], 0, keep)
                            java.util.Arrays.fill(acc[c], keep, SEGMENT, 0f)
                        }
                        System.arraycopy(weight, flushCount, weight, 0, keep)
                        java.util.Arrays.fill(weight, keep, SEGMENT, 0f)
                        base += flushCount
                    }
                    onProgress((i + 1).toFloat() / nChunks)
                }
            }
        }
    }
}
