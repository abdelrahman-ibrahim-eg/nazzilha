package com.junkfood.seal

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.junkfood.seal.util.FFmpegRunner
import com.junkfood.seal.util.FileUtil
import com.junkfood.seal.util.MusicModelManager
import com.junkfood.seal.util.MusicSeparator
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

/** Foreground service that runs on-device music removal (HTDemucs). */
class MusicRemovalService : Service() {

    enum class Status {
        IDLE,
        DOWNLOADING_MODEL,
        EXTRACTING,
        SEPARATING,
        ENCODING,
        COMPRESSING,
        DONE,
        ERROR,
        CANCELLED,
    }

    data class State(
        val status: Status = Status.IDLE,
        val progress: Float = 0f,
        val error: String? = null,
        val outputPath: String? = null,
    )

    companion object {
        const val ACTION_START = "com.junkfood.seal.music.ACTION_START"
        const val ACTION_CANCEL = "com.junkfood.seal.music.ACTION_CANCEL"
        const val EXTRA_URI = "uri"
        const val EXTRA_TITLE = "title"
        const val EXTRA_AUDIO_ONLY = "audio_only"
        const val EXTRA_COMPRESS = "compress"
        const val EXTRA_CRF = "crf"
        private const val CHANNEL_ID = "music_removal"
        private const val NOTIFICATION_ID = 7301

        val cancelled = AtomicBoolean(false)
        val state = MutableStateFlow(State())

        fun start(context: Context, uri: Uri, title: String, audioOnly: Boolean) {
            cancelled.set(false)
            val intent =
                Intent(context, MusicRemovalService::class.java).apply {
                    action = ACTION_START
                    putExtra(EXTRA_URI, uri.toString())
                    putExtra(EXTRA_TITLE, title)
                    putExtra(EXTRA_AUDIO_ONLY, audioOnly)
                }
            ContextCompat.startForegroundService(context, intent)
        }

        fun startCompress(context: Context, uri: Uri, title: String, crf: Int) {
            cancelled.set(false)
            val intent =
                Intent(context, MusicRemovalService::class.java).apply {
                    action = ACTION_START
                    putExtra(EXTRA_URI, uri.toString())
                    putExtra(EXTRA_TITLE, title)
                    putExtra(EXTRA_COMPRESS, true)
                    putExtra(EXTRA_CRF, crf)
                }
            ContextCompat.startForegroundService(context, intent)
        }

        fun cancel(context: Context) {
            cancelled.set(true)
            context.startService(
                Intent(context, MusicRemovalService::class.java).setAction(ACTION_CANCEL)
            )
        }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var wakeLock: PowerManager.WakeLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_CANCEL -> cancelled.set(true)
            ACTION_START -> {
                val uri = Uri.parse(intent.getStringExtra(EXTRA_URI))
                val title = intent.getStringExtra(EXTRA_TITLE) ?: "audio"
                val audioOnly = intent.getBooleanExtra(EXTRA_AUDIO_ONLY, false)
                val compress = intent.getBooleanExtra(EXTRA_COMPRESS, false)
                val crf = intent.getIntExtra(EXTRA_CRF, 28)
                goForeground(0f, getString(R.string.music_removal_working))
                scope.launch {
                    if (compress) runCompress(uri, title, crf) else runJob(uri, title, audioOnly)
                }
            }
        }
        return START_NOT_STICKY
    }

    private fun goForeground(progress: Float, text: String) {
        val nm = getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(CHANNEL_ID) == null) {
            nm.createNotificationChannel(
                NotificationChannel(
                        CHANNEL_ID,
                        getString(R.string.music_removal_title),
                        NotificationManager.IMPORTANCE_LOW,
                    )
                    .apply { setSound(null, null) }
            )
        }
        val cancelIntent =
            PendingIntent.getService(
                this,
                1,
                Intent(this, MusicRemovalService::class.java).setAction(ACTION_CANCEL),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        val notification: Notification =
            NotificationCompat.Builder(this, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_stat_seal)
                .setContentTitle(getString(R.string.music_removal_title))
                .setContentText(text)
                .setProgress(100, (progress * 100).toInt(), progress <= 0f)
                .setOngoing(true)
                .addAction(0, getString(R.string.cancel), cancelIntent)
                .build()
        if (Build.VERSION.SDK_INT >= 34) {
            ServiceCompat.startForeground(
                this,
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE,
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun updateNotification(progress: Float, text: String) = goForeground(progress, text)

    private fun publish(s: State) {
        state.value = s
    }

    private fun acquireWakeLock() {
        val pm = getSystemService(PowerManager::class.java)
        wakeLock =
            pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "nazzilha:music_removal").apply {
                acquire(4 * 60 * 60 * 1000L)
            }
    }

    private fun runJob(inputUri: Uri, title: String, audioOnly: Boolean) {
        acquireWakeLock()
        val workDir = File(cacheDir, "music_removal").apply { mkdirs() }
        try {
            // 1. copy input from SAF
            publish(State(Status.EXTRACTING, 0.02f))
            updateNotification(0.02f, getString(R.string.music_removal_preparing))
            val input = File(workDir, "input")
            contentResolver.openInputStream(inputUri).use { ins ->
                requireNotNull(ins) { "cannot open input" }
                input.outputStream().use { out -> ins.copyTo(out) }
            }

            // 2. model (one-time download)
            if (!MusicModelManager.isModelReady(this)) {
                publish(State(Status.DOWNLOADING_MODEL, 0f))
                MusicModelManager.ensureModel(this, { p ->
                    publish(State(Status.DOWNLOADING_MODEL, p))
                    updateNotification(p, getString(R.string.music_removal_model_download))
                }, cancelled::get)
            }
            val model = MusicModelManager.modelFile(this)

            // 3. extract audio to wav
            publish(State(Status.EXTRACTING, 0.05f))
            updateNotification(0.05f, getString(R.string.music_removal_preparing))
            val wav = File(workDir, "input.wav")
            wav.delete()
            val ext =
                FFmpegRunner.run(
                        this,
                        listOf(
                            "-y",
                            "-i",
                            input.absolutePath,
                            "-vn",
                            "-ac",
                            "2",
                            "-ar",
                            "44100",
                            "-f",
                            "wav",
                            wav.absolutePath,
                        ),
                        cancelled::get,
                    )
            check(ext == 0 && wav.exists()) { "ffmpeg extract failed ($ext)" }

            // 4. separate
            publish(State(Status.SEPARATING, 0f))
            val vocals = File(workDir, "vocals.wav")
            vocals.delete()
            var lastNotified = 0f
            MusicSeparator.separateVocals(model, wav, vocals, { p ->
                publish(State(Status.SEPARATING, p))
                if (p - lastNotified > 0.02f) {
                    lastNotified = p
                    updateNotification(p, getString(R.string.music_removal_working))
                }
            }, cancelled::get)

            // 5. encode / mux
            publish(State(Status.ENCODING, 0.98f))
            updateNotification(0.98f, getString(R.string.music_removal_encoding))
            val outDir = File(App.videoDownloadDir).apply { mkdirs() }
            val baseName = title.substringBeforeLast('.').ifBlank { "audio" }
            val output: File
            if (audioOnly) {
                output = File(outDir, "$baseName (بدون موسيقى).m4a")
                val rc =
                    FFmpegRunner.run(
                            this,
                            listOf(
                                "-y",
                                "-i",
                                vocals.absolutePath,
                                "-c:a",
                                "aac",
                                "-b:a",
                                "160k",
                                output.absolutePath,
                            ),
                            cancelled::get,
                        )
                check(rc == 0) { "ffmpeg encode failed ($rc)" }
            } else {
                output = File(outDir, "$baseName (بدون موسيقى).mp4")
                val rc =
                    FFmpegRunner.run(
                            this,
                            listOf(
                                "-y",
                                "-i",
                                input.absolutePath,
                                "-i",
                                vocals.absolutePath,
                                "-map",
                                "0:v:0",
                                "-map",
                                "1:a:0",
                                "-c:v",
                                "copy",
                                "-c:a",
                                "aac",
                                "-b:a",
                                "160k",
                                "-shortest",
                                output.absolutePath,
                            ),
                            cancelled::get,
                        )
                check(rc == 0) { "ffmpeg mux failed ($rc)" }
            }

            FileUtil.scanFileToMediaLibraryPostDownload(output.nameWithoutExtension, outDir.absolutePath)
            publish(State(Status.DONE, 1f, outputPath = output.absolutePath))
        } catch (e: MusicSeparator.CancelledException) {
            publish(State(Status.CANCELLED, 0f))
        } catch (t: Throwable) {
            publish(State(Status.ERROR, 0f, error = t.message ?: t.javaClass.simpleName))
        } finally {
            wakeLock?.let { if (it.isHeld) it.release() }
            workDir.listFiles()?.forEach { it.delete() }
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }

    private fun runCompress(inputUri: Uri, title: String, crf: Int) {
        acquireWakeLock()
        val workDir = File(cacheDir, "music_removal").apply { mkdirs() }
        try {
            publish(State(Status.COMPRESSING, 0f))
            updateNotification(0f, getString(R.string.compress_working))
            val input = File(workDir, "input")
            contentResolver.openInputStream(inputUri).use { ins ->
                requireNotNull(ins) { "cannot open input" }
                input.outputStream().use { out -> ins.copyTo(out) }
            }
            val outDir = File(App.videoDownloadDir).apply { mkdirs() }
            val baseName = title.substringBeforeLast('.').ifBlank { "video" }
            val output = File(outDir, "$baseName (مضغوط).mp4")
            val rc =
                FFmpegRunner.run(
                    this,
                    listOf(
                            "-y",
                            "-i",
                            input.absolutePath,
                            "-map",
                            "0:v:0?",
                            "-map",
                            "0:a:0?",
                            "-c:v",
                            "libx264",
                            "-crf",
                            crf.toString(),
                            "-preset",
                            "veryfast",
                            "-c:a",
                            "aac",
                            "-b:a",
                            "96k",
                            "-movflags",
                            "+faststart",
                            output.absolutePath,
                        ),
                        cancelled::get,
                    )
            if (cancelled.get()) {
                output.delete()
                throw MusicSeparator.CancelledException()
            }
            check(rc == 0 && output.exists()) { "ffmpeg compress failed ($rc)" }
            FileUtil.scanFileToMediaLibraryPostDownload(output.nameWithoutExtension, outDir.absolutePath)
            publish(State(Status.DONE, 1f, outputPath = output.absolutePath))
        } catch (e: MusicSeparator.CancelledException) {
            publish(State(Status.CANCELLED, 0f))
        } catch (t: Throwable) {
            publish(State(Status.ERROR, 0f, error = t.message ?: t.javaClass.simpleName))
        } finally {
            wakeLock?.let { if (it.isHeld) it.release() }
            workDir.listFiles()?.forEach { it.delete() }
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }
}
