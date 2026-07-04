package com.example.ui

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.viewModelScope
import com.example.media.AudioStreamer
import com.example.media.VideoStreamer
import com.example.network.LanClient
import com.example.network.LanRoom
import com.example.network.LanServer
import com.example.network.NsdHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.net.Inet4Address
import java.net.NetworkInterface

data class ChatMessage(
    val sender: String,
    val message: String,
    val timestamp: Long = System.currentTimeMillis(),
    val isSystem: Boolean = false,
    val isMe: Boolean = false
)

class ChatViewModel(application: Application) : AndroidViewModel(application) {
    private val tag = "ChatViewModel"

    private val nsdHelper = NsdHelper(application)
    private var server: LanServer? = null
    private var client: LanClient? = null

    private val audioStreamer = AudioStreamer()
    private val videoStreamer = VideoStreamer()

    // UI States
    private val _nickname = MutableStateFlow("User_${(1000..9999).random()}")
    val nickname: StateFlow<String> = _nickname.asStateFlow()

    private val _localIp = MutableStateFlow(getLocalIpAddress())
    val localIp: StateFlow<String> = _localIp.asStateFlow()

    private val _isHosting = MutableStateFlow(false)
    val isHosting: StateFlow<Boolean> = _isHosting.asStateFlow()

    private val _isConnected = MutableStateFlow(false)
    val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()

    private val _activeRoomName = MutableStateFlow<String?>(null)
    val activeRoomName: StateFlow<String?> = _activeRoomName.asStateFlow()

    private val _messages = MutableStateFlow<List<ChatMessage>>(emptyList())
    val messages: StateFlow<List<ChatMessage>> = _messages.asStateFlow()

    private val _connectedUsers = MutableStateFlow<List<String>>(emptyList())
    val connectedUsers: StateFlow<List<String>> = _connectedUsers.asStateFlow()

    val discoveredRooms: StateFlow<List<LanRoom>> = nsdHelper.discoveredRooms

    // Media states
    private val _partnerIp = MutableStateFlow<String?>(null)
    val partnerIp: StateFlow<String?> = _partnerIp.asStateFlow()

    private val _isAudioActive = MutableStateFlow(false)
    val isAudioActive: StateFlow<Boolean> = _isAudioActive.asStateFlow()

    private val _isVideoActive = MutableStateFlow(false)
    val isVideoActive: StateFlow<Boolean> = _isVideoActive.asStateFlow()

    private val _localVideoBitmap = MutableStateFlow<Bitmap?>(null)
    val localVideoBitmap: StateFlow<Bitmap?> = _localVideoBitmap.asStateFlow()

    private val _remoteVideoBitmap = MutableStateFlow<Bitmap?>(null)
    val remoteVideoBitmap: StateFlow<Bitmap?> = _remoteVideoBitmap.asStateFlow()

    init {
        // Refresh local IP
        refreshIp()
        // Start discovering available rooms on LAN
        startRoomDiscovery()
    }

    fun updateNickname(newName: String) {
        if (newName.isNotBlank()) {
            _nickname.value = newName.trim()
        }
    }

    fun refreshIp() {
        _localIp.value = getLocalIpAddress()
    }

    fun startRoomDiscovery() {
        nsdHelper.startDiscovery()
    }

    fun stopRoomDiscovery() {
        nsdHelper.stopDiscovery()
    }

    // --- HOSTING FLOW ---
    fun hostRoom() {
        if (_isConnected.value) return
        val myName = _nickname.value
        val myIp = _localIp.value

        _messages.value = emptyList()
        _isHosting.value = true
        _isConnected.value = true
        _activeRoomName.value = "$myName's Room"

        // 1. Create and start TCP Server
        server = LanServer(
            port = 12345,
            onMessageReceived = { sender, text, isSys ->
                addMessage(sender, text, isSys, sender == "Host (You)")
            },
            onUsersUpdated = { userList ->
                _connectedUsers.value = userList
            },
            onSignalReceived = { senderIp, mediaType, action ->
                handleMediaSignal(senderIp, mediaType, action)
            }
        )
        server?.start()

        // 2. Register local service on LAN so other devices discover us
        nsdHelper.registerService(myName, 12345)

        // 3. Set up local video/audio streaming servers on host to be ready
        videoStreamer.startReceivingVideo { bitmap ->
            _remoteVideoBitmap.value = bitmap
        }
        audioStreamer.startPlayback()

        addMessage("System", "Hosting room on $myIp:12345. Waiting for participants to join...", isSystem = true)
    }

    // --- JOINING FLOW ---
    fun joinRoom(hostIp: String) {
        if (_isConnected.value) return
        val myName = _nickname.value

        _messages.value = emptyList()
        _isHosting.value = false
        _isConnected.value = true
        _activeRoomName.value = "LAN Chat Room"
        _partnerIp.value = hostIp

        // 1. Set up receiving video/audio stream playback first on client side
        videoStreamer.startReceivingVideo { bitmap ->
            _remoteVideoBitmap.value = bitmap
        }
        audioStreamer.startPlayback()

        // 2. Create client connection to host
        client = LanClient(
            hostAddress = hostIp,
            port = 12345,
            onMessageReceived = { sender, text, isSys ->
                addMessage(sender, text, isSys, sender == myName)
            },
            onUsersUpdated = { userList ->
                _connectedUsers.value = userList
            },
            onSignalReceived = { senderIp, mediaType, action ->
                handleMediaSignal(senderIp, mediaType, action)
            },
            onDisconnected = {
                viewModelScope.launch(Dispatchers.Main) {
                    addMessage("System", "Disconnected from server.", isSystem = true)
                    leaveRoom()
                }
            }
        )
        client?.connect(myName)
    }

    // --- SEND MESSAGE ---
    fun sendMessage(text: String) {
        if (text.isBlank()) return
        val myName = _nickname.value

        if (_isHosting.value) {
            // If host, add locally and broadcast to all clients
            addMessage("Host (You)", text, isSystem = false, isMe = true)
            server?.broadcastTextMessage("Host", text)
        } else {
            // If client, send to host (who will broadcast back)
            client?.sendMessage(text)
        }
    }

    // --- LEAVE ROOM / CLEAN UP ---
    fun leaveRoom() {
        nsdHelper.unregisterService()

        // Stop host server or disconnect client
        server?.stop()
        server = null

        client?.disconnect()
        client = null

        // Stop media streams
        audioStreamer.release()
        videoStreamer.release()

        // Clear states
        _isHosting.value = false
        _isConnected.value = false
        _activeRoomName.value = null
        _connectedUsers.value = emptyList()
        _isAudioActive.value = false
        _isVideoActive.value = false
        _localVideoBitmap.value = null
        _remoteVideoBitmap.value = null
        _partnerIp.value = null

        // Resume room discovery
        startRoomDiscovery()
    }

    // --- MEDIA STREAMING CONTROLS ---
    fun toggleAudio() {
        val active = !_isAudioActive.value
        _isAudioActive.value = active

        // Determine who to stream to
        val target = getStreamingTargetIp() ?: return

        if (active) {
            // Signal the peer that we started our mic
            sendMediaSignal("audio", "start")
            audioStreamer.startRecording(target)
        } else {
            sendMediaSignal("audio", "stop")
            audioStreamer.stopRecording()
        }
    }

    fun toggleVideo(context: Context, lifecycleOwner: LifecycleOwner) {
        val active = !_isVideoActive.value
        _isVideoActive.value = active

        // Determine who to stream to
        val target = getStreamingTargetIp() ?: return

        if (active) {
            sendMediaSignal("video", "start")
            videoStreamer.startSendingVideo(context, lifecycleOwner, target, isFrontCamera = true) { bitmap ->
                _localVideoBitmap.value = bitmap
            }
        } else {
            sendMediaSignal("video", "stop")
            videoStreamer.stopSendingVideo()
            _localVideoBitmap.value = null
        }
    }

    private fun getStreamingTargetIp(): String? {
        // If client, our streaming target is always the host IP
        if (!_isHosting.value) {
            return _partnerIp.value
        }
        // If host, our streaming target is the partner IP (whoever initiated/received signals)
        return _partnerIp.value
    }

    private fun sendMediaSignal(mediaType: String, action: String) {
        if (_isHosting.value) {
            val peerIp = _partnerIp.value ?: ""
            server?.broadcastSignal(peerIp, mediaType, action)
        } else {
            client?.sendSignal(mediaType, action)
        }
    }

    private fun handleMediaSignal(senderIp: String, mediaType: String, action: String) {
        Log.d(tag, "Received signal: $mediaType -> $action from $senderIp")
        // Dynamically capture the partner's IP for media routing
        _partnerIp.value = senderIp

        viewModelScope.launch(Dispatchers.Main) {
            if (mediaType == "video") {
                if (action == "stop") {
                    _remoteVideoBitmap.value = null
                }
            } else if (mediaType == "audio") {
                if (action == "stop") {
                    // Handled internally in AudioStreamer receiver loop
                }
            }
        }
    }

    private fun addMessage(sender: String, message: String, isSystem: Boolean, isMe: Boolean = false) {
        viewModelScope.launch(Dispatchers.Main) {
            val newList = _messages.value + ChatMessage(sender, message, isSystem = isSystem, isMe = isMe)
            _messages.value = newList
        }
    }

    override fun onCleared() {
        super.onCleared()
        leaveRoom()
        stopRoomDiscovery()
    }

    private fun getLocalIpAddress(): String {
        try {
            val interfaces = NetworkInterface.getNetworkInterfaces()
            while (interfaces.hasMoreElements()) {
                val networkInterface = interfaces.nextElement()
                val addresses = networkInterface.inetAddresses
                while (addresses.hasMoreElements()) {
                    val inetAddress = addresses.nextElement()
                    if (!inetAddress.isLoopbackAddress && inetAddress is Inet4Address) {
                        val ip = inetAddress.hostAddress ?: ""
                        if (ip.startsWith("192.168.") || ip.startsWith("10.") || ip.startsWith("172.")) {
                            return ip
                        }
                    }
                }
            }
        } catch (ex: Exception) {
            Log.e(tag, "Error getting IP", ex)
        }
        return "127.0.0.1"
    }
}
