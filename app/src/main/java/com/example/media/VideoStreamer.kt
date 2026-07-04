package com.example.media

import android.content.Context
import android.graphics.*
import android.util.Log
import androidx.camera.core.*
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import kotlinx.coroutines.*
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

class VideoStreamer {
    private val tag = "VideoStreamer"
    private val port = 12346

    private var serverSocket: ServerSocket? = null
    private var sendSocket: Socket? = null
    private var sendStream: DataOutputStream? = null

    private var sendJob: Job? = null
    private var receiveJob: Job? = null

    private val mediaScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private var cameraExecutor: ExecutorService? = null
    private var cameraProvider: ProcessCameraProvider? = null

    // Callbacks to update UI
    private var onLocalFrameCaptured: ((Bitmap) -> Unit)? = null

    fun startSendingVideo(
        context: Context,
        lifecycleOwner: LifecycleOwner,
        targetIp: String,
        isFrontCamera: Boolean = true,
        onLocalFrame: (Bitmap) -> Unit
    ) {
        if (sendJob != null) return
        this.onLocalFrameCaptured = onLocalFrame
        cameraExecutor = Executors.newSingleThreadExecutor()

        Log.d(tag, "Starting video stream, sending to $targetIp")

        sendJob = mediaScope.launch {
            var attempt = 0
            val maxAttempts = 10
            // Keep trying to connect for a few seconds to let the receiver start their ServerSocket
            while (isActive && sendSocket == null && attempt < maxAttempts) {
                try {
                    sendSocket = Socket(targetIp, port)
                    sendStream = DataOutputStream(sendSocket!!.getOutputStream())
                    Log.d(tag, "Connected to video receiver at $targetIp:$port")
                    break
                } catch (e: Exception) {
                    attempt++
                    Log.d(tag, "Retrying video socket connection ($attempt/$maxAttempts)...")
                    delay(800)
                }
            }

            if (sendSocket == null) {
                Log.e(tag, "Failed to connect to video receiver at $targetIp")
                cameraExecutor?.shutdown()
                return@launch
            }

            withContext(Dispatchers.Main) {
                setupCameraX(context, lifecycleOwner, isFrontCamera)
            }
        }
    }

    fun stopSendingVideo() {
        sendJob?.cancel()
        sendJob = null

        cameraExecutor?.shutdown()
        cameraExecutor = null

        mediaScope.launch(Dispatchers.Main) {
            try {
                cameraProvider?.unbindAll()
            } catch (e: Exception) {
                // Ignore
            }
            cameraProvider = null
        }

        mediaScope.launch(Dispatchers.IO) {
            try {
                sendStream?.close()
                sendSocket?.close()
            } catch (e: Exception) {
                // Ignore
            }
            sendStream = null
            sendSocket = null
        }
        onLocalFrameCaptured = null
        Log.d(tag, "Stopped sending video stream")
    }

    private fun setupCameraX(context: Context, lifecycleOwner: LifecycleOwner, isFrontCamera: Boolean) {
        val cameraProviderFuture = ProcessCameraProvider.getInstance(context)
        cameraProviderFuture.addListener({
            try {
                cameraProvider = cameraProviderFuture.get()
                cameraProvider?.unbindAll()

                val imageAnalysis = ImageAnalysis.Builder()
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_YUV_420_888)
                    .build()

                imageAnalysis.setAnalyzer(cameraExecutor!!, ImageAnalysis.Analyzer { imageProxy ->
                    processAndSendImage(imageProxy, isFrontCamera)
                })

                val cameraSelector = if (isFrontCamera) {
                    CameraSelector.DEFAULT_FRONT_CAMERA
                } else {
                    CameraSelector.DEFAULT_BACK_CAMERA
                }

                cameraProvider?.bindToLifecycle(lifecycleOwner, cameraSelector, imageAnalysis)
                Log.d(tag, "CameraX Analysis successfully bound")
            } catch (e: Exception) {
                Log.e(tag, "Error setting up CameraX", e)
            }
        }, ContextCompat.getMainExecutor(context))
    }

    private fun processAndSendImage(image: ImageProxy, isFrontCamera: Boolean) {
        try {
            // 1. Convert YUV to JPEG byte array
            val yBuffer = image.planes[0].buffer
            val uBuffer = image.planes[1].buffer
            val vBuffer = image.planes[2].buffer

            val ySize = yBuffer.remaining()
            val uSize = uBuffer.remaining()
            val vSize = vBuffer.remaining()

            val nv21 = ByteArray(ySize + uSize + vSize)

            yBuffer.get(nv21, 0, ySize)
            vBuffer.get(nv21, ySize, vSize)
            uBuffer.get(nv21, ySize + vSize, uSize)

            val width = image.width
            val height = image.height

            val yuvImage = YuvImage(nv21, ImageFormat.NV21, width, height, null)
            val out = ByteArrayOutputStream()
            yuvImage.compressToJpeg(Rect(0, 0, width, height), 40, out) // 40% quality keeps it fast and lightweight!
            val jpegBytes = out.toByteArray()

            // 2. Decode local preview to bitmap with rotation for local UI
            val rotationDegrees = image.imageInfo.rotationDegrees
            val bitmap = BitmapFactory.decodeByteArray(jpegBytes, 0, jpegBytes.size)
            val rotatedBitmap = rotateBitmap(bitmap, rotationDegrees.toFloat(), isFrontCamera)

            // Notify local UI
            onLocalFrameCaptured?.invoke(rotatedBitmap)

            // 3. Send over the socket if connected
            sendStream?.let { stream ->
                synchronized(stream) {
                    stream.writeInt(jpegBytes.size)
                    stream.writeInt(rotationDegrees)
                    stream.writeBoolean(isFrontCamera)
                    stream.write(jpegBytes)
                    stream.flush()
                }
            }
        } catch (e: Exception) {
            Log.e(tag, "Error processing/sending video frame", e)
        } finally {
            image.close()
        }
    }

    fun startReceivingVideo(onFrameReceived: (Bitmap) -> Unit) {
        if (receiveJob != null) return
        Log.d(tag, "Starting video receiver server on port $port")

        receiveJob = mediaScope.launch {
            try {
                serverSocket = ServerSocket(port).apply {
                    reuseAddress = true
                }

                while (isActive) {
                    val clientSocket = serverSocket?.accept() ?: break
                    Log.d(tag, "Video sender connected from ${clientSocket.inetAddress.hostAddress}")

                    val dis = DataInputStream(clientSocket.getInputStream())
                    try {
                        while (isActive && !clientSocket.isClosed) {
                            val size = dis.readInt()
                            if (size <= 0) break

                            val rotationDegrees = dis.readInt()
                            val isFrontCamera = dis.readBoolean()

                            val buffer = ByteArray(size)
                            dis.readFully(buffer)

                            val bitmap = BitmapFactory.decodeByteArray(buffer, 0, size)
                            if (bitmap != null) {
                                val rotatedBitmap = rotateBitmap(bitmap, rotationDegrees.toFloat(), isFrontCamera)
                                onFrameReceived(rotatedBitmap)
                            }
                        }
                    } catch (e: Exception) {
                        Log.e(tag, "Error reading video stream", e)
                    } finally {
                        clientSocket.close()
                        Log.d(tag, "Video streaming socket closed")
                    }
                }
            } catch (e: Exception) {
                Log.e(tag, "Video receiver ServerSocket closed or crashed", e)
            } finally {
                serverSocket = null
            }
        }
    }

    fun stopReceivingVideo() {
        receiveJob?.cancel()
        receiveJob = null

        mediaScope.launch(Dispatchers.IO) {
            try {
                serverSocket?.close()
            } catch (e: Exception) {
                // Ignore
            }
            serverSocket = null
        }
        Log.d(tag, "Stopped receiving video stream")
    }

    private fun rotateBitmap(source: Bitmap, angle: Float, isFrontCamera: Boolean): Bitmap {
        val matrix = Matrix()
        matrix.postRotate(angle)
        if (isFrontCamera && angle == 270f) {
            // Mirror horizontal for natural front camera preview
            matrix.postScale(-1f, 1f)
        }
        return Bitmap.createBitmap(source, 0, 0, source.width, source.height, matrix, true)
    }

    fun release() {
        stopSendingVideo()
        stopReceivingVideo()
    }
}
