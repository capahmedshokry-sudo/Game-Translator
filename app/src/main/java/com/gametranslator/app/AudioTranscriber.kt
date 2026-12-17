package com.gametranslator.app

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioPlaybackCaptureConfiguration
import android.media.AudioRecord
import android.media.projection.MediaProjection
import android.os.Build
import androidx.annotation.RequiresApi
import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer
import java.io.File
import kotlin.concurrent.thread

@RequiresApi(Build.VERSION_CODES.Q)
class AudioTranscriber(
    private val ctx: Context,
    private val projection: MediaProjection,
    private val onText: (String) -> Unit,
    private val onError: () -> Unit
) {
    @Volatile private var running = true

    private fun copyAssets(path: String, dest: File) {
        val children = ctx.assets.list(path) ?: emptyArray()
        if (children.isEmpty()) {
            dest.parentFile?.mkdirs()
            ctx.assets.open(path).use { i -> dest.outputStream().use { i.copyTo(it) } }
        } else children.forEach { copyAssets("$path/$it", File(dest, it)) }
    }

    @SuppressLint("MissingPermission")
    fun start() = thread {
        var rec: AudioRecord? = null
        var model: Model? = null
        var recognizer: Recognizer? = null
        try {
            val dir = File(ctx.filesDir, "model-en")
            val ready = File(ctx.filesDir, "model-en.ready")
            if (!ready.exists()) {
                copyAssets("model-en", dir)
                ready.createNewFile()
            }
            model = Model(dir.absolutePath)
            recognizer = Recognizer(model, 16000f)
            val config = AudioPlaybackCaptureConfiguration.Builder(projection)
                .addMatchingUsage(AudioAttributes.USAGE_MEDIA)
                .addMatchingUsage(AudioAttributes.USAGE_GAME)
                .addMatchingUsage(AudioAttributes.USAGE_UNKNOWN)
                .build()
            rec = AudioRecord.Builder()
                .setAudioFormat(AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(16000)
                    .setChannelMask(AudioFormat.CHANNEL_IN_MONO).build())
                .setBufferSizeInBytes(32000)
                .setAudioPlaybackCaptureConfig(config)
                .build()
            rec.startRecording()
            val buf = ShortArray(3200)
            while (running) {
                val n = rec.read(buf, 0, buf.size)
                if (n < 0) throw IllegalStateException("audio read $n")
                if (n > 0 && recognizer.acceptWaveForm(buf, n)) {
                    val t = JSONObject(recognizer.result).optString("text").trim()
                    if (t.split(" ").size >= 2) onText(t)
                }
            }
        } catch (e: Throwable) {
            if (running) onError()
        } finally {
            rec?.release()
            recognizer?.close()
            model?.close()
        }
    }

    fun stop() { running = false }
}
