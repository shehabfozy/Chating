package com.example.network

import android.util.Log
import kotlinx.coroutines.*
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.PrintWriter
import java.net.Socket

class LanClient(
    private val hostAddress: String,
    private val port: Int = 12345,
    private val onMessageReceived: (sender: String, message: String, isSystem: Boolean) -> Unit,
    private val onUsersUpdated: (List<String>) -> Unit,
    private val onSignalReceived: (senderIp: String, mediaType: String, action: String) -> Unit,
    private val onDisconnected: () -> Unit
) {
    private val tag = "LanClient"
    private var socket: Socket? = null
    private var writer: PrintWriter? = null
    private var clientScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private var isConnected = false

    fun connect(nickname: String) {
        if (isConnected) return
        isConnected = true
        clientScope = CoroutineScope(Dispatchers.IO + SupervisorJob())

        clientScope.launch {
            try {
                Log.d(tag, "Connecting to host $hostAddress:$port")
                val activeSocket = withContext(Dispatchers.IO) {
                    Socket(hostAddress, port)
                }
                socket = activeSocket
                writer = PrintWriter(activeSocket.getOutputStream(), true)

                // Join immediately with nickname
                sendRaw("JOIN:$nickname")

                val reader = BufferedReader(InputStreamReader(activeSocket.getInputStream(), "UTF-8"))
                Log.d(tag, "Connected successfully, listening for messages...")

                while (isActive && isConnected) {
                    val line = withContext(Dispatchers.IO) { reader.readLine() } ?: break
                    Log.d(tag, "Client received: $line")

                    val parts = line.split(":", limit = 4)
                    if (parts.isEmpty()) continue

                    when (parts[0]) {
                        "MSG" -> {
                            val sender = parts.getOrNull(1) ?: "Unknown"
                            val content = parts.getOrNull(2) ?: ""
                            onMessageReceived(sender, content, false)
                        }
                        "SYSTEM" -> {
                            val content = parts.getOrNull(1) ?: ""
                            onMessageReceived("System", content, true)
                        }
                        "USERS" -> {
                            val namesList = parts.getOrNull(1) ?: ""
                            val names = namesList.split(",").filter { it.isNotEmpty() }
                            onUsersUpdated(names)
                        }
                        "SIGNAL" -> {
                            val senderIp = parts.getOrNull(1) ?: ""
                            val mediaType = parts.getOrNull(2) ?: ""
                            val action = parts.getOrNull(3) ?: ""
                            onSignalReceived(senderIp, mediaType, action)
                        }
                    }
                }
            } catch (e: Exception) {
                Log.e(tag, "Client connection error or socket closed", e)
            } finally {
                cleanUp()
                onDisconnected()
            }
        }
    }

    fun sendMessage(content: String) {
        sendRaw("MSG:$content")
    }

    fun sendSignal(mediaType: String, action: String) {
        sendRaw("SIGNAL:$mediaType:$action")
    }

    fun disconnect() {
        if (!isConnected) return
        clientScope.launch {
            sendRaw("LEAVE")
            cleanUp()
            onDisconnected()
        }
    }

    private fun sendRaw(data: String) {
        clientScope.launch(Dispatchers.IO) {
            try {
                writer?.println(data)
            } catch (e: Exception) {
                Log.e(tag, "Error sending data: $data", e)
            }
        }
    }

    private fun cleanUp() {
        isConnected = false
        try {
            socket?.close()
        } catch (e: Exception) {
            Log.e(tag, "Error closing socket", e)
        }
        socket = null
        writer = null
        clientScope.cancel()
    }
}
