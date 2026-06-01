package com.example.audio

import android.content.Context
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.os.Build
import android.util.Base64
import java.io.File

class AudioRecorderPlayer(private val context: Context) {

    private var mediaRecorder: MediaRecorder? = null
    private var mediaPlayer: MediaPlayer? = null
    private var outputFile: File? = null

    val recordFile: File
        get() = outputFile ?: File(context.cacheDir, "user_speech.m4a").also { outputFile = it }

    interface PlaybackListener {
        fun onPlaybackStarted()
        fun onPlaybackFinished()
        fun onPlaybackError(error: String)
    }

    fun startRecording() {
        val file = recordFile
        if (file.exists()) {
            file.delete()
        }

        @Suppress("DEPRECATION")
        val recorder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            MediaRecorder(context)
        } else {
            MediaRecorder()
        }

        recorder.apply {
            setAudioSource(MediaRecorder.AudioSource.MIC)
            setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            setAudioSamplingRate(16000)
            setAudioEncodingBitRate(32000)
            setOutputFile(file.absolutePath)
            prepare()
            start()
        }
        mediaRecorder = recorder
    }

    fun stopRecording(): File {
        mediaRecorder?.apply {
            try {
                stop()
            } catch (e: Exception) {
                // Ignore if not started or failed
            }
            release()
        }
        mediaRecorder = null
        return recordFile
    }

    fun isRecording(): Boolean {
        return mediaRecorder != null
    }

    fun playBase64Audio(base64Audio: String, listener: PlaybackListener) {
        stopPlayback()
        try {
            val audioBytes = Base64.decode(base64Audio, Base64.DEFAULT)
            val responseFile = File(context.cacheDir, "ai_speech_response.mp3")
            if (responseFile.exists()) {
                responseFile.delete()
            }
            responseFile.writeBytes(audioBytes)

            val player = MediaPlayer().apply {
                setDataSource(responseFile.absolutePath)
                setOnPreparedListener {
                    listener.onPlaybackStarted()
                    start()
                }
                setOnCompletionListener {
                    listener.onPlaybackFinished()
                    release()
                    if (mediaPlayer == this) mediaPlayer = null
                }
                setOnErrorListener { _, what, extra ->
                    listener.onPlaybackError("MediaPlayer error: what=$what extra=$extra")
                    release()
                    if (mediaPlayer == this) mediaPlayer = null
                    true
                }
                prepareAsync()
            }
            mediaPlayer = player
        } catch (e: Exception) {
            listener.onPlaybackError("Failed to prepare or play audio: ${e.message}")
        }
    }

    fun stopPlayback() {
        mediaPlayer?.apply {
            if (isPlaying) {
                stop()
            }
            release()
        }
        mediaPlayer = null
    }

    fun isPlaying(): Boolean {
        return mediaPlayer?.isPlaying == true
    }
}
