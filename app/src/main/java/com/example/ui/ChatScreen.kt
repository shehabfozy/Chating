package com.example.ui

import android.graphics.Bitmap
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.lifecycle.LifecycleOwner
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.google.accompanist.permissions.ExperimentalPermissionsApi
import com.google.accompanist.permissions.rememberMultiplePermissionsState
import kotlinx.coroutines.launch

// Color Scheme Design Token Values
private val DarkSlateBg = Color(0xFF121824)
private val CardSurface = Color(0xFF1E293B)
private val NeonCyan = Color(0xFF06B6D4)
private val NeonCyanDark = Color(0xFF0891B2)
private val AccentTeal = Color(0xFF14B8A6)
private val DarkGreyBubble = Color(0xFF334155)
private val LightText = Color(0xFFF8FAFC)
private val MutedText = Color(0xFF94A3B8)

@OptIn(ExperimentalPermissionsApi::class)
@Composable
fun ChatScreen(
    viewModel: ChatViewModel,
    modifier: Modifier = Modifier,
    lifecycleOwner: LifecycleOwner
) {
    val context = LocalContext.current
    val isConnected by viewModel.isConnected.collectAsStateWithLifecycle()

    // Setup permission state for Camera & Microphone
    val permissionsState = rememberMultiplePermissionsState(
        permissions = listOf(
            android.Manifest.permission.CAMERA,
            android.Manifest.permission.RECORD_AUDIO
        )
    )

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(DarkSlateBg)
    ) {
        // Subtle decorative radial background gradient
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.radialGradient(
                        colors = listOf(Color(0xFF0F172A), DarkSlateBg),
                        radius = 2000f
                    )
                )
        )

        AnimatedContent(
            targetState = isConnected,
            transitionSpec = {
                fadeIn(animationSpec = tween(300)) togetherWith fadeOut(animationSpec = tween(300))
            },
            label = "ScreenTransition"
        ) { connected ->
            if (connected) {
                // Main Active Chat Screen
                ChatRoomView(
                    viewModel = viewModel,
                    lifecycleOwner = lifecycleOwner,
                    hasPermissions = permissionsState.allPermissionsGranted,
                    onRequestPermissions = {
                        permissionsState.launchMultiplePermissionRequest()
                    }
                )
            } else {
                // App Landing Dashboard
                LandingDashboardView(
                    viewModel = viewModel,
                    onDirectConnect = { ip -> viewModel.joinRoom(ip) }
                )
            }
        }
    }
}

@Composable
fun LandingDashboardView(
    viewModel: ChatViewModel,
    onDirectConnect: (String) -> Unit
) {
    val nickname by viewModel.nickname.collectAsStateWithLifecycle()
    val localIp by viewModel.localIp.collectAsStateWithLifecycle()
    val discoveredRooms by viewModel.discoveredRooms.collectAsStateWithLifecycle()

    var manualIp by remember { mutableStateOf("") }
    var tempNickname by remember { mutableStateOf(nickname) }
    val keyboardController = LocalSoftwareKeyboardController.current

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        item {
            Spacer(modifier = Modifier.height(20.dp))
            // Beautiful Hero App Title with design polish
            Text(
                text = "⚡ COMMLINK LAN",
                fontSize = 28.sp,
                fontWeight = FontWeight.ExtraBold,
                color = NeonCyan,
                fontFamily = FontFamily.SansSerif,
                modifier = Modifier.testTag("app_title")
            )
            Text(
                text = "دردشه نصيه وصوتيه وفيديو محليه",
                fontSize = 14.sp,
                color = MutedText,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 4.dp)
            )
            Spacer(modifier = Modifier.height(16.dp))
        }

        // Profile Setup Card
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = CardSurface),
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Text(
                        text = "الملف الشخصي (Profile)",
                        fontWeight = FontWeight.Bold,
                        color = LightText,
                        fontSize = 16.sp
                    )

                    OutlinedTextField(
                        value = tempNickname,
                        onValueChange = {
                            tempNickname = it
                            viewModel.updateNickname(it)
                        },
                        label = { Text("الاسم المستعار (Nickname)", color = MutedText) },
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = NeonCyan,
                            unfocusedBorderColor = DarkGreyBubble,
                            focusedTextColor = LightText,
                            unfocusedTextColor = LightText
                        ),
                        singleLine = true,
                        leadingIcon = {
                            Icon(Icons.Default.Person, contentDescription = null, tint = NeonCyan)
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("nickname_input"),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { keyboardController?.hide() })
                    )

                    // Network IP info box
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(DarkSlateBg)
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column {
                            Text("عنوان IP الخاص بك", color = MutedText, fontSize = 12.sp)
                            Text(localIp, color = NeonCyan, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                        }
                        IconButton(
                            onClick = { viewModel.refreshIp() },
                            modifier = Modifier
                                .background(CardSurface, CircleShape)
                                .size(36.dp)
                        ) {
                            Icon(
                                Icons.Default.Refresh,
                                contentDescription = "تحديث",
                                tint = NeonCyan,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        }

        // Host & Direct Connect card
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = CardSurface),
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Text(
                        text = "انشاء غرفه أو اتصال مباشر",
                        fontWeight = FontWeight.Bold,
                        color = LightText,
                        fontSize = 16.sp
                    )

                    // HOST ROOM BUTTON
                    Button(
                        onClick = {
                            keyboardController?.hide()
                            viewModel.hostRoom()
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = NeonCyan),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("host_room_button")
                    ) {
                        Icon(Icons.Default.CellTower, contentDescription = null, tint = DarkSlateBg)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("بدء بث وغرفه دردشه محليه (Host)", color = DarkSlateBg, fontWeight = FontWeight.Bold)
                    }

                    HorizontalDivider(color = DarkSlateBg, thickness = 1.dp)

                    // DIRECT IP CONNECT
                    OutlinedTextField(
                        value = manualIp,
                        onValueChange = { manualIp = it },
                        label = { Text("عنوان IP المضيف يدويًا", color = MutedText) },
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = AccentTeal,
                            unfocusedBorderColor = DarkGreyBubble,
                            focusedTextColor = LightText,
                            unfocusedTextColor = LightText
                        ),
                        placeholder = { Text("مثال: 192.168.1.5", color = DarkGreyBubble) },
                        singleLine = true,
                        leadingIcon = {
                            Icon(Icons.Default.Lan, contentDescription = null, tint = AccentTeal)
                        },
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Number,
                            imeAction = ImeAction.Go
                        ),
                        keyboardActions = KeyboardActions(onDone = {
                            if (manualIp.isNotBlank()) {
                                onDirectConnect(manualIp.trim())
                                keyboardController?.hide()
                            }
                        }),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("manual_ip_input")
                    )

                    Button(
                        onClick = {
                            if (manualIp.isNotBlank()) {
                                onDirectConnect(manualIp.trim())
                                keyboardController?.hide()
                            }
                        },
                        enabled = manualIp.isNotBlank(),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = AccentTeal,
                            disabledContainerColor = DarkGreyBubble
                        ),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(44.dp)
                            .testTag("direct_connect_button")
                    ) {
                        Text("اتصال مباشر بالـ IP", color = LightText, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        // Available LAN Rooms (NSD)
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Default.Search, contentDescription = null, tint = NeonCyan, modifier = Modifier.size(20.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "الغرف المتاحه على الشبكه",
                    fontWeight = FontWeight.Bold,
                    color = LightText,
                    fontSize = 18.sp
                )
            }
        }

        if (discoveredRooms.isEmpty()) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = DarkSlateBg),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, CardSurface, RoundedCornerShape(16.dp))
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(32.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        CircularProgressIndicator(
                            color = NeonCyan,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(28.dp)
                        )
                        Text(
                            text = "جاري البحث التلقائي عن غرف نشطه في شبكتك المحلية Wi-Fi...",
                            color = MutedText,
                            fontSize = 12.sp,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        } else {
            items(discoveredRooms) { room ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = CardSurface),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { viewModel.joinRoom(room.hostAddress) }
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .background(NeonCyan.copy(alpha = 0.1f), CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Default.Forum, contentDescription = null, tint = NeonCyan)
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Column {
                                Text(room.name, color = LightText, fontWeight = FontWeight.Bold)
                                Text(room.hostAddress, color = MutedText, fontSize = 12.sp)
                            }
                        }

                        Button(
                            onClick = { viewModel.joinRoom(room.hostAddress) },
                            colors = ButtonDefaults.buttonColors(containerColor = NeonCyan),
                            shape = RoundedCornerShape(8.dp),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                        ) {
                            Text("انضمام", color = DarkSlateBg, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        }
                    }
                }
            }
        }

        item {
            Spacer(modifier = Modifier.height(40.dp))
        }
    }
}

@Composable
fun ChatRoomView(
    viewModel: ChatViewModel,
    lifecycleOwner: LifecycleOwner,
    hasPermissions: Boolean,
    onRequestPermissions: () -> Unit
) {
    val context = LocalContext.current
    val activeRoomName by viewModel.activeRoomName.collectAsStateWithLifecycle()
    val connectedUsers by viewModel.connectedUsers.collectAsStateWithLifecycle()
    val messages by viewModel.messages.collectAsStateWithLifecycle()

    val isAudioActive by viewModel.isAudioActive.collectAsStateWithLifecycle()
    val isVideoActive by viewModel.isVideoActive.collectAsStateWithLifecycle()

    val localVideoBitmap by viewModel.localVideoBitmap.collectAsStateWithLifecycle()
    val remoteVideoBitmap by viewModel.remoteVideoBitmap.collectAsStateWithLifecycle()

    var typedMessage by remember { mutableStateOf("") }
    val listState = rememberLazyListState()
    val coroutineScope = rememberCoroutineScope()

    // Autoscroll to bottom when new messages arrive
    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.size - 1)
        }
    }

    Scaffold(
        containerColor = Color.Transparent,
        topBar = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(CardSurface)
                    .statusBarsPadding()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { viewModel.leaveRoom() }) {
                            Icon(Icons.Default.ArrowBack, contentDescription = "خروج", tint = LightText)
                        }
                        Spacer(modifier = Modifier.width(4.dp))
                        Column {
                            Text(
                                text = activeRoomName ?: "غرفة الدردشة",
                                color = LightText,
                                fontWeight = FontWeight.Bold,
                                fontSize = 18.sp
                            )
                            Text(
                                text = "المتصلون: ${connectedUsers.size}",
                                color = NeonCyan,
                                fontSize = 12.sp
                            )
                        }
                    }

                    // Media Status Indicators (Pills)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (isAudioActive) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(AccentTeal.copy(alpha = 0.2f))
                                    .border(1.dp, AccentTeal, RoundedCornerShape(8.dp))
                                    .padding(horizontal = 8.dp, vertical = 4.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Default.Mic, contentDescription = null, tint = AccentTeal, modifier = Modifier.size(14.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("صوت نشط", color = AccentTeal, fontSize = 11.sp)
                                }
                            }
                        }
                        if (isVideoActive) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(NeonCyan.copy(alpha = 0.2f))
                                    .border(1.dp, NeonCyan, RoundedCornerShape(8.dp))
                                    .padding(horizontal = 8.dp, vertical = 4.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Default.Videocam, contentDescription = null, tint = NeonCyan, modifier = Modifier.size(14.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("فيديو نشط", color = NeonCyan, fontSize = 11.sp)
                                }
                            }
                        }
                    }
                }

                // Show connected users names chip row
                if (connectedUsers.isNotEmpty()) {
                    LazyRow(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 8.dp, start = 16.dp, end = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        connectedUsers.forEach { user ->
                            item {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(DarkSlateBg)
                                        .padding(horizontal = 10.dp, vertical = 4.dp)
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Box(
                                            modifier = Modifier
                                                .size(6.dp)
                                                .background(NeonCyan, CircleShape)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(user, color = LightText, fontSize = 11.sp)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            // Live Video Feed Container (Picture in Picture style overlay if video is active)
            if (localVideoBitmap != null || remoteVideoBitmap != null) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(200.dp)
                        .background(DarkSlateBg)
                        .padding(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxSize(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        // Remote Stream
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .clip(RoundedCornerShape(14.dp))
                                .background(CardSurface)
                                .border(1.dp, DarkGreyBubble, RoundedCornerShape(14.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            if (remoteVideoBitmap != null) {
                                Image(
                                    bitmap = remoteVideoBitmap!!.asImageBitmap(),
                                    contentDescription = "الطرف الآخر",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                                Text(
                                    "البث المباشر للطرف الآخر",
                                    color = LightText,
                                    fontSize = 11.sp,
                                    modifier = Modifier
                                        .align(Alignment.BottomStart)
                                        .background(Color.Black.copy(alpha = 0.5f))
                                        .padding(4.dp)
                                )
                            } else {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Icon(Icons.Default.VideocamOff, contentDescription = null, tint = MutedText)
                                    Text("انتظار فيديو الطرف الآخر...", color = MutedText, fontSize = 11.sp)
                                }
                            }
                        }

                        // Local Preview Stream
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .clip(RoundedCornerShape(14.dp))
                                .background(CardSurface)
                                .border(1.dp, NeonCyan, RoundedCornerShape(14.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            if (localVideoBitmap != null) {
                                Image(
                                    bitmap = localVideoBitmap!!.asImageBitmap(),
                                    contentDescription = "الكاميرا الخاصة بك",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                                Text(
                                    "أنت (المعاينة)",
                                    color = NeonCyan,
                                    fontSize = 11.sp,
                                    modifier = Modifier
                                        .align(Alignment.BottomStart)
                                        .background(Color.Black.copy(alpha = 0.5f))
                                        .padding(4.dp)
                                )
                            } else {
                                Text("الكاميرا مغلقة", color = MutedText, fontSize = 11.sp)
                            }
                        }
                    }
                }
            }

            // Message list area
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                item { Spacer(modifier = Modifier.height(10.dp)) }

                items(messages) { msg ->
                    if (msg.isSystem) {
                        // System log/info text design
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "⚙️ ${msg.message}",
                                fontSize = 12.sp,
                                color = MutedText,
                                textAlign = TextAlign.Center,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(CardSurface.copy(alpha = 0.4f))
                                    .padding(horizontal = 12.dp, vertical = 6.dp)
                            )
                        }
                    } else {
                        // Regular chat bubbles (Me vs Others)
                        val bubbleColor = if (msg.isMe) NeonCyanDark else CardSurface
                        val alignment = if (msg.isMe) Alignment.End else Alignment.Start
                        val cornerShape = if (msg.isMe) {
                            RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp, bottomStart = 16.dp, bottomEnd = 0.dp)
                        } else {
                            RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp, bottomStart = 0.dp, bottomEnd = 16.dp)
                        }

                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalAlignment = alignment
                        ) {
                            Text(
                                text = msg.sender,
                                color = if (msg.isMe) NeonCyan else MutedText,
                                fontSize = 11.sp,
                                modifier = Modifier.padding(bottom = 2.dp, start = 4.dp, end = 4.dp)
                            )
                            Box(
                                modifier = Modifier
                                    .clip(cornerShape)
                                    .background(bubbleColor)
                                    .padding(horizontal = 14.dp, vertical = 10.dp)
                                    .widthIn(max = 280.dp)
                            ) {
                                Text(
                                    text = msg.message,
                                    color = LightText,
                                    fontSize = 15.sp,
                                    lineHeight = 20.sp
                                )
                            }
                        }
                    }
                }

                item { Spacer(modifier = Modifier.height(10.dp)) }
            }

            // Media Call Quick bar and Send tools
            Card(
                colors = CardDefaults.cardColors(containerColor = CardSurface),
                shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    // Quick toggles for Audio & Video
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        // Mic call toggle
                        Button(
                            onClick = {
                                if (hasPermissions) {
                                    viewModel.toggleAudio()
                                } else {
                                    onRequestPermissions()
                                }
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (isAudioActive) AccentTeal else DarkGreyBubble
                            ),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(44.dp)
                        ) {
                            Icon(
                                if (isAudioActive) Icons.Default.Mic else Icons.Default.MicOff,
                                contentDescription = null,
                                tint = LightText,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(if (isAudioActive) "كتم الصوت" else "تحدث (صوت)", color = LightText, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                        }

                        // Video camera stream toggle
                        Button(
                            onClick = {
                                if (hasPermissions) {
                                    viewModel.toggleVideo(context, lifecycleOwner)
                                } else {
                                    onRequestPermissions()
                                }
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (isVideoActive) NeonCyan else DarkGreyBubble
                            ),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(44.dp)
                        ) {
                            Icon(
                                if (isVideoActive) Icons.Default.Videocam else Icons.Default.VideocamOff,
                                contentDescription = null,
                                tint = if (isVideoActive) DarkSlateBg else LightText,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = if (isVideoActive) "إغلاق الكاميرا" else "افتح الكاميرا",
                                color = if (isVideoActive) DarkSlateBg else LightText,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    // Text keyboard message input bar
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = typedMessage,
                            onValueChange = { typedMessage = it },
                            placeholder = { Text("اكتب رسالة...", color = MutedText) },
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = NeonCyan,
                                unfocusedBorderColor = DarkGreyBubble,
                                focusedTextColor = LightText,
                                unfocusedTextColor = LightText
                            ),
                            singleLine = false,
                            maxLines = 3,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("chat_input_field"),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                            keyboardActions = KeyboardActions(onSend = {
                                if (typedMessage.isNotBlank()) {
                                    viewModel.sendMessage(typedMessage.trim())
                                    typedMessage = ""
                                }
                            })
                        )

                        IconButton(
                            onClick = {
                                if (typedMessage.isNotBlank()) {
                                    viewModel.sendMessage(typedMessage.trim())
                                    typedMessage = ""
                                }
                            },
                            enabled = typedMessage.isNotBlank(),
                            modifier = Modifier
                                .background(
                                    if (typedMessage.isNotBlank()) NeonCyan else DarkGreyBubble,
                                    CircleShape
                                )
                                .size(48.dp)
                                .testTag("send_message_button")
                        ) {
                            Icon(
                                Icons.Rounded.Send,
                                contentDescription = "إرسال",
                                tint = if (typedMessage.isNotBlank()) DarkSlateBg else MutedText,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}
