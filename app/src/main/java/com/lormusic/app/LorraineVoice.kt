package com.lormusic.app

import android.content.Context
import android.media.MediaRecorder
import android.os.Build
import java.io.File
import java.net.URL
import javax.net.ssl.HttpsURLConnection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

internal class LorraineVoice(context: Context, onLimit: () -> Unit) {
    val file = File.createTempFile("lorraine-voice-", ".m4a", context.cacheDir)
    @Suppress("DEPRECATION")
    private val recorder = if (Build.VERSION.SDK_INT >= 31) MediaRecorder(context) else MediaRecorder()

    init {
        try {
            recorder.setAudioSource(MediaRecorder.AudioSource.MIC)
            recorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            recorder.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            recorder.setAudioChannels(1)
            recorder.setAudioSamplingRate(16000)
            recorder.setAudioEncodingBitRate(32000)
            recorder.setMaxDuration(30000)
            recorder.setOutputFile(file.absolutePath)
            recorder.setOnInfoListener { _, what, _ ->
                if (what == MediaRecorder.MEDIA_RECORDER_INFO_MAX_DURATION_REACHED) onLimit()
            }
            recorder.prepare()
            recorder.start()
        } catch (e: Exception) {
            discard()
            throw e
        }
    }

    fun finish(): File {
        try {
            try {
                recorder.stop()
            } finally {
                recorder.release()
            }
            require(file.length() > 0)
            return file
        } catch (e: Exception) {
            file.delete()
            throw e
        }
    }

    fun discard() {
        recorder.release()
        file.delete()
    }
}

internal suspend fun transcribeLorraine(endpoint: String, file: File): String = withContext(Dispatchers.IO) {
    val url = URL(URL(endpoint), "/v1/audio/transcriptions")
    val connection = url.openConnection() as HttpsURLConnection
    try {
        connection.instanceFollowRedirects = false
        connection.connectTimeout = 12000
        connection.readTimeout = 65000
        connection.requestMethod = "POST"
        connection.setRequestProperty("Content-Type", "audio/mp4")
        connection.setFixedLengthStreamingMode(file.length())
        connection.doOutput = true
        connection.outputStream.use { out -> file.inputStream().use { it.copyTo(out) } }
        check(connection.responseCode == 200)
        connection.inputStream.bufferedReader().use { JSONObject(it.readText()).getString("text").trim() }
    } finally {
        connection.disconnect()
    }
}
