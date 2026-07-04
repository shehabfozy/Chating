package com.example.network

import android.util.Log
import kotlinx.coroutines.*
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.PrintWriter
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.ConcurrentHashMap

data class ConnectedClient(
    val nickname: String,
    val ipAddress: String,
    val socket: Socket,
    val writer: PrintWriter
)

class LanServer(
    private val port: Int = 12345,
    private val onMessageReceived: (sender: String, message: String, isSystem: Boolean) -> Unit,
    private val onUsersUpdated: (List<String>) -> Unit,
    private val onSignalReceived: (senderIp: String, mediaType: String, action: String) -> Unit
) {
    private val tag = "LanServer"
    private var serverSocket: ServerSocket? = null
    private val clients = ConcurrentHashMap<String, ConnectedClient>() // Key: IP Address
    private var serverScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private var isRunning = false

    fun start() {
        if (isRunning) return
        isRunning = true
        serverScope = CoroutineScope(Dispatchers.IO + SupervisorJob())

        serverScope.launch {
            try {
                serverSocket = ServerSocket(port).apply {
                    reuseAddress = true
                }
                Log.d(tag, "Server started on port $port")

                while (isActive && isRunning) {
                    val clientSocket = serverSocket?.accept() ?: break
                    val clientIp = clientSocket.inetAddress.hostAddress ?: "unknown"
                    Log.d(tag, "Client connecting from $clientIp")

                    launch {
                        handleClient(clientSocket, clientIp)
                    }
                }
            } catch (e: Exception) {
                Log.e(tag, "Server error or socket closed", e)
            }
        }
    }

    fun stop() {
        isRunning = false
        try {
            serverSocket?.close()
        } catch (e: Exception) {
            Log.e(tag, "Error closing server socket", e)
        }
        serverSocket = null

        // Close all clients
        clients.values.forEach { client ->
            try {
                client.writer.println("SYSTEM:Server is shutting down")
                client.socket.close()
            } catch (e: Exception) {
                // Ignore
            }
        }
        clients.clear()
        serverScope.cancel()
        onUsersUpdated(emptyList())
    }

    private suspend fun handleClient(socket: Socket, clientIp: String) {
        var nickname = "Anonymous"
        var writer: PrintWriter? = null
        try {
            val reader = BufferedReader(InputStreamReader(socket.getInputStream(), "UTF-8"))
            writer = PrintWriter(socket.getOutputStream(), true)

            while (isRunning) {
                val line = withContext(Dispatchers.IO) { reader.readLine() } ?: break
                Log.d(tag, "Server received from $clientIp: $line")

                val parts = line.split(":", limit = 3)
                if (parts.isEmpty()) continue

                when (parts[0]) {
                    "JOIN" -> {
                        nickname = parts.getOrNull(1) ?: "Guest"
                        val client = ConnectedClient(nickname, clientIp, socket, writer)
                        clients[clientIp] = client

                        broadcastSystemMessage("$nickname connected from $clientIp")
                        broadcastUserList()
                    }
                    "MSG" -> {
                        val messageText = parts.getOrNull(1) ?: ""
                        broadcastTextMessage(nickname, messageText)
                        // Trigger local callback for Host
                        onMessageReceived(nickname, messageText, false)
                    }
                    "SIGNAL" -> {
                        val mediaType = parts.getOrNull(1) ?: ""
                        val action = parts.getOrNull(2) ?: ""
                        // Broadcast signal to other clients
                        broadcastRaw("SIGNAL:$clientIp:$mediaType:$action")
                        // Trigger local callback for Host
                        onSignalReceived(clientIp, mediaType, action)
                    }
                    "LEAVE" -> {
                        break
                    }
                }
            }
        } catch (e: Exception) {
            Log.e(tag, "Error handling client $clientIp", e)
        } finally {
            socket.close()
            clients.remove(clientIp)
            broadcastSystemMessage("$nickname disconnected")
            broadcastUserList()
        }
    }

    fun broadcastSystemMessage(content: String) {
        onMessageReceived("System", content, true)
        broadcastRaw("SYSTEM:$content")
    }

    fun broadcastTextMessage(sender: String, content: String) {
        broadcastRaw("MSG:$sender:$content")
    }

    fun broadcastSignal(senderIp: String, mediaType: String, action: String) {
        broadcastRaw("SIGNAL:$senderIp:$mediaType:$action")
    }

    private fun broadcastUserList() {
        val names = clients.values.map { it.nickname }.toMutableList()
        // Include host in the names
        names.add(0, "Host (You)")
        onUsersUpdated(names)

        val joinedNames = names.joinToString(",")
        broadcastRaw("USERS:$joinedNames")
    }

    private fun broadcastRaw(data: String) {
        clients.values.forEach { client ->
            try {
                client.writer.println(data)
            } catch (e: Exception) {
                Log.e(tag, "Error broadcasting to ${client.ipAddress}", e)
            }
        }
    }
}
