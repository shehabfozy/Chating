package com.example.media

import android.annotation.SuppressLint
import android.media.*
import android.util.Log
import kotlinx.coroutines.*
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress

class AudioStreamer {
    private val tag = "AudioStreamer"
    private val port = 12347
    private val sampleRate = 8000
    private val channelIn = AudioFormat.CHANNEL_IN_MONO
    private val channelOut = AudioFormat.CHANNEL_OUT_MONO
    private val encoding = AudioFormat.ENCODING_PCM_16BIT

    private var audioRecord: AudioRecord? = null
    private var audioTrack: AudioTrack? = null

    private var recordingJob: Job? = null
    private var playbackJob: Job? = null

    private val mediaScope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    @SuppressLint("MissingPermission")
    fun startRecording(targetIp: String) {
        if (recordingJob != null) return
        Log.d(tag, "Starting audio recording, sending to $targetIp")

        recordingJob = mediaScope.launch {
            var socket: DatagramSocket? = null
            try {
                val minBufferSize = AudioRecord.getMinBufferSize(sampleRate, channelIn, encoding)
                if (minBufferSize == AudioRecord.ERROR_BAD_VALUE) {
                    Log.e(tag, "Invalid audio parameters for recording")
                    return@launch
                }

                audioRecord = AudioRecord(
                    MediaRecorder.AudioSource.MIC,
                    sampleRate,
                    channelIn,
                    encoding,
                    minBufferSize * 2
                )

                if (audioRecord?.state != AudioRecord.STATE_INITIALIZED) {
                    Log.e(tag, "AudioRecord initialization failed")
                    return@launch
                }

                socket = DatagramSocket()
                val buffer = ByteArray(minBufferSize)
                val address = InetAddress.getByName(targetIp)

                audioRecord?.startRecording()
                Log.d(tag, "AudioRecord started recording stream")

                while (isActive) {
                    val readBytes = audioRecord?.read(buffer, 0, buffer.size) ?: 0
                    if (readBytes > 0) {
                        val packet = DatagramPacket(buffer, readBytes, address, port)
                        socket.send(packet)
                    }
                }
            } catch (e: Exception) {
                Log.e(tag, "Audio recording exception", e)
            } finally {
                try {
                    audioRecord?.stop()
                    audioRecord?.release()
                } catch (e: Exception) {
                    // Ignore
                }
                audioRecord = null
                socket?.close()
                Log.d(tag, "AudioRecord stopped")
            }
        }
    }

    fun stopRecording() {
        recordingJob?.cancel()
        recordingJob = null
    }

    @SuppressLint("MissingPermission")
    fun startPlayback() {
        if (playbackJob != null) return
        Log.d(tag, "Starting audio playback server on port $port")

        playbackJob = mediaScope.launch {
            var socket: DatagramSocket? = null
            try {
                val minBufferSize = AudioTrack.getMinBufferSize(sampleRate, channelOut, encoding)
                if (minBufferSize == AudioTrack.ERROR_BAD_VALUE) {
                    Log.e(tag, "Invalid audio parameters for playback")
                    return@launch
                }

                // Create AudioTrack with AudioAttributes and AudioFormat for modern Android API compat
                audioTrack = AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                            .build()
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setEncoding(encoding)
                            .setSampleRate(sampleRate)
                            .setChannelMask(channelOut)
                            .build()
                    )
                    .setBufferSizeInBytes(minBufferSize * 2)
                    .setTransferMode(AudioTrack.MODE_STREAM)
                    .build()

                if (audioTrack?.state != AudioTrack.STATE_INITIALIZED) {
                    Log.e(tag, "AudioTrack initialization failed")
                    return@launch
                }

                socket = DatagramSocket(port).apply {
                    reuseAddress = true
                }
                val buffer = ByteArray(minBufferSize)
                val packet = DatagramPacket(buffer, buffer.size)

                audioTrack?.play()
                Log.d(tag, "AudioTrack playing stream")

                while (isActive) {
                    socket.receive(packet)
                    val len = packet.length
                    if (len > 0) {
                        audioTrack?.write(packet.data, 0, len)
                    }
                }
            } catch (e: Exception) {
                Log.e(tag, "Audio playback exception", e)
            } finally {
                try {
                    audioTrack?.stop()
                    audioTrack?.release()
                } catch (e: Exception) {
                    // Ignore
                }
                audioTrack = null
                socket?.close()
                Log.d(tag, "AudioTrack playback stopped")
            }
        }
    }

    fun stopPlayback() {
        playbackJob?.cancel()
        playbackJob = null
    }

    fun release() {
        stopRecording()
        stopPlayback()
    }
}
