package com.example.ui

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import com.example.device.DeviceDiagnostics
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.io.File
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import kotlin.math.cos
import kotlin.math.sin

// --- Custom Theme Color Constants (Cyber Obsidian & Neon Matrix) ---
val ObsidianBg = Color(0xFF07080A)
val SurfaceDark = Color(0xFF0F1115)
val AccentElectricBlue = Color(0xFF00E5FF)
val AccentNeonGreen = Color(0xFF39FF14)
val AccentWarningGold = Color(0xFFFFD54F)
val BorderDark = Color(0xFF1B2028)
val TextGray = Color(0xFFA0A5B2)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SensorVisionApp(viewModel: SensorVisionViewModel) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    // Observe State Flow properties
    val isTrackingSensors by viewModel.isTrackingSensors.collectAsStateWithLifecycle()
    val isVoiceModeActive by viewModel.isVoiceModeActive.collectAsStateWithLifecycle()
    val isCameraShareActive by viewModel.isCameraShareActive.collectAsStateWithLifecycle()
    val isScreenContextByAI by viewModel.isScreenContextShareActive.collectAsStateWithLifecycle()
    val isRecording by viewModel.isRecordingAudio.collectAsStateWithLifecycle()
    val isPlaying by viewModel.isPlayingAudio.collectAsStateWithLifecycle()
    val isApiCalling by viewModel.isApiCalling.collectAsStateWithLifecycle()
    val errorMessage by viewModel.errorMessage.collectAsStateWithLifecycle()
    val chatMessages by viewModel.chatMessages.collectAsStateWithLifecycle()
    val deviceStats by viewModel.deviceStats.collectAsStateWithLifecycle()
    val selectedVoice by viewModel.selectedVoice.collectAsStateWithLifecycle()

    // Real-time sensor state
    val sensorList = viewModel.sensorTracker.availableSensors
    val accelValues by viewModel.sensorTracker.accelerometerData.collectAsStateWithLifecycle()
    val gyroValues by viewModel.sensorTracker.gyroscopeData.collectAsStateWithLifecycle()
    val compassHeading by viewModel.sensorTracker.compassHeading.collectAsStateWithLifecycle()
    val luxBytes by viewModel.sensorTracker.lightIntensity.collectAsStateWithLifecycle()
    val proximityDist by viewModel.sensorTracker.proximityDistance.collectAsStateWithLifecycle()

    // Handle Required Permissions
    var permissionsGranted by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        )
    }

    val launcher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        permissionsGranted = results.values.all { it }
        if (permissionsGranted) {
            viewModel.updateTelemetry()
        }
    }

    LaunchedEffect(Unit) {
        if (!permissionsGranted) {
            launcher.launch(
                arrayOf(
                    Manifest.permission.RECORD_AUDIO,
                    Manifest.permission.CAMERA,
                    Manifest.permission.ACCESS_FINE_LOCATION
                )
            )
        } else {
            viewModel.updateTelemetry()
        }
    }

    // Capture executor object
    val cameraExecutor = remember { Executors.newSingleThreadExecutor() }
    var imageCapture: ImageCapture? by remember { mutableStateOf(null) }
    var hasSnappedNotification by remember { mutableStateOf(false) }

    DisposableEffect(Unit) {
        onDispose {
            cameraExecutor.shutdown()
        }
    }

    // Scroll chat list automatically
    val listState = rememberLazyListState()
    LaunchedEffect(chatMessages.size, isApiCalling) {
        if (chatMessages.isNotEmpty()) {
            listState.animateScrollToItem(chatMessages.size - 1)
        }
    }

    // Screen content
    Scaffold(
        modifier = Modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Hub,
                            contentDescription = "AI Space Hub",
                            tint = AccentElectricBlue
                        )
                        Text(
                            text = "AI SENSOR & VISION",
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 18.sp,
                            color = Color.White
                        )
                    }
                },
                actions = {
                    IconButton(
                        onClick = { viewModel.updateTelemetry() },
                        modifier = Modifier.testTag("refresh_diag_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Sync,
                            contentDescription = "Refresh diagnostics",
                            tint = AccentElectricBlue
                        )
                    }
                    IconButton(
                        onClick = { viewModel.clearChat() },
                        modifier = Modifier.testTag("clear_chat_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.DeleteSweep,
                            contentDescription = "Clear Chat",
                            tint = Color.Red
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = ObsidianBg,
                    titleContentColor = Color.White
                )
            )
        },
        containerColor = ObsidianBg
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(ObsidianBg)
        ) {
            // Error overlay
            errorMessage?.let { error ->
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                        .testTag("error_card"),
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF3E1E1E)),
                    border = BorderStroke(1.dp, Color.Red),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Warning,
                            contentDescription = "Error",
                            tint = Color.Red
                        )
                        Text(
                            text = error,
                            color = Color.White,
                            fontSize = 12.sp,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                }
            }

            // Top Telemetry Panel (Device stats + Toggle Switches)
            TelemetryDashboard(
                deviceDiagnostics = deviceStats,
                isTrackingSensors = isTrackingSensors,
                isVoiceModeActive = isVoiceModeActive,
                isCameraShareActive = isCameraShareActive,
                isScreenContextActive = isScreenContextByAI,
                onToggleSensors = { viewModel.toggleSensorTracking() },
                onToggleVoice = { viewModel.toggleVoiceMode() },
                onToggleCamera = { viewModel.toggleCameraShare() },
                onToggleScreenContext = { viewModel.toggleScreenContextShare() }
            )

            HorizontalDivider(color = BorderDark, thickness = 1.dp)

            // Dynamic screen splitting based on whether Camera/Sensors are active
            Box(modifier = Modifier.weight(1f)) {
                Column(modifier = Modifier.fillMaxSize()) {
                    // Sub-Grid of Live Sensors (only displayed if sensor tracking is active)
                    if (isTrackingSensors) {
                        SensorGridSection(
                            accel = accelValues,
                            gyro = gyroValues,
                            compass = compassHeading,
                            lux = luxBytes,
                            proximity = proximityDist
                        )
                    }

                    // Shared Video Feed View (overlaid CameraX or dynamic viewfinder display)
                    if (isCameraShareActive) {
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(220.dp)
                                .padding(horizontal = 16.dp, vertical = 8.dp)
                                .testTag("camera_viewer_card"),
                            colors = CardDefaults.cardColors(containerColor = SurfaceDark),
                            border = BorderStroke(1.dp, BorderDark),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Box(modifier = Modifier.fillMaxSize()) {
                                if (permissionsGranted) {
                                    CameraViewfinder(
                                        onImageCaptureReady = { capture ->
                                            imageCapture = capture
                                        }
                                    )
                                } else {
                                    Box(
                                        modifier = Modifier.fillMaxSize(),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = "Camera Permission Required",
                                            color = TextGray,
                                            fontFamily = FontFamily.Monospace
                                        )
                                    }
                                }

                                // Interactive Scan Overlays
                                Canvas(modifier = Modifier.fillMaxSize()) {
                                    // Cyan glowing scanner lines
                                    val strokeWidth = 3f
                                    drawLine(
                                        color = AccentElectricBlue.copy(alpha = 0.4f),
                                        start = Offset(0f, size.height / 2),
                                        end = Offset(size.width, size.height / 2),
                                        strokeWidth = strokeWidth
                                    )
                                }

                                // Snap / Send Camera Frame button
                                Column(
                                    modifier = Modifier
                                        .align(Alignment.BottomEnd)
                                        .padding(12.dp),
                                    horizontalAlignment = Alignment.End,
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    if (hasSnappedNotification) {
                                        Text(
                                            text = "Attached Snapshot ✓",
                                            color = AccentNeonGreen,
                                            fontSize = 11.sp,
                                            fontFamily = FontFamily.Monospace,
                                            modifier = Modifier
                                                .background(
                                                    Color.Black.copy(alpha = 0.6f),
                                                    RoundedCornerShape(4.dp)
                                                )
                                                .padding(horizontal = 8.dp, vertical = 2.dp)
                                        )
                                    }

                                    FloatingActionButton(
                                        onClick = {
                                            val ic = imageCapture
                                            if (ic != null) {
                                                val tempFile = File(context.cacheDir, "temp_frame.jpg")
                                                val options = ImageCapture.OutputFileOptions.Builder(tempFile).build()
                                                ic.takePicture(
                                                    options,
                                                    cameraExecutor,
                                                    object : ImageCapture.OnImageSavedCallback {
                                                        override fun onImageSaved(outputFileResults: ImageCapture.OutputFileResults) {
                                                            viewModel.setCapturedCameraFrame(tempFile.absolutePath)
                                                            hasSnappedNotification = true
                                                            // Clear checkmark after 3 seconds
                                                            Executors.newSingleThreadScheduledExecutor().schedule({
                                                                hasSnappedNotification = false
                                                            }, 3, java.util.concurrent.TimeUnit.SECONDS)
                                                        }

                                                        override fun onError(exception: ImageCaptureException) {
                                                            // Fail silently or update state
                                                        }
                                                    }
                                                )
                                            }
                                        },
                                        containerColor = AccentElectricBlue,
                                        contentColor = Color.Black,
                                        modifier = Modifier
                                            .size(54.dp)
                                            .testTag("snap_frame_button")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Camera,
                                            contentDescription = "Snap camera frame"
                                        )
                                    }
                                }

                                // Custom mini stats overlay
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.TopStart)
                                        .padding(12.dp)
                                        .background(
                                            Color.Black.copy(alpha = 0.7f),
                                            RoundedCornerShape(4.dp)
                                        )
                                        .padding(6.dp)
                                ) {
                                    Text(
                                        text = "LIVE EYE SCAN: ${"%.1f".format(luxBytes)} UX",
                                        color = AccentElectricBlue,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        fontFamily = FontFamily.Monospace
                                    )
                                }
                            }
                        }
                    }

                    // Chat Log panel containing historical conversation message cards
                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 4.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(chatMessages) { message ->
                            ChatBubble(
                                message = message,
                                onReplaySpeech = { base64 -> viewModel.playBackSpeechResponse(base64) },
                                activePlaybackKey = isPlaying
                            )
                        }
                    }
                }
            }

            HorizontalDivider(color = BorderDark, thickness = 1.dp)

            // Voice Speech & Text Input Control Panel
            SpeechControlDashboard(
                isVoiceOn = isVoiceModeActive,
                selectedVoice = selectedVoice,
                allVoices = viewModel.prebuiltVoices,
                isRecording = isRecording,
                isProcessing = isApiCalling,
                onSelectVoice = { viewModel.setVoice(it) },
                onSendTextMessage = { viewModel.sendTextMessage(it) },
                onStartSpeech = { viewModel.startVoiceRecording() },
                onStopSpeech = { viewModel.stopVoiceRecordingAndSend() },
                onCancelPlayback = { viewModel.stopResponsePlayback() },
                isPlaying = isPlaying
            )
        }
    }
}

// --- Inner Telemetry Dashboard Widget ---
@Composable
fun TelemetryDashboard(
    deviceDiagnostics: DeviceDiagnostics?,
    isTrackingSensors: Boolean,
    isVoiceModeActive: Boolean,
    isCameraShareActive: Boolean,
    isScreenContextActive: Boolean,
    onToggleSensors: () -> Unit,
    onToggleVoice: () -> Unit,
    onToggleCamera: () -> Unit,
    onToggleScreenContext: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(16.dp)
            .testTag("telemetry_dashboard_card"),
        colors = CardDefaults.cardColors(containerColor = SurfaceDark),
        border = BorderStroke(1.dp, BorderDark),
        shape = RoundedCornerShape(12.dp)
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            // Live details block
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = deviceDiagnostics?.let { "${it.manufacturer} ${it.model}" } ?: "Loading specs...",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        fontFamily = FontFamily.Monospace
                    )
                    Text(
                        text = deviceDiagnostics?.let { "Android ${it.androidVersion} | Battery: ${it.batteryPct}%" } ?: "Querying telemetry...",
                        fontSize = 11.sp,
                        color = AccentElectricBlue,
                        fontFamily = FontFamily.Monospace
                    )
                }

                deviceDiagnostics?.let { stats ->
                    // Battery indicator layout
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = if (stats.isCharging) Icons.Default.BatteryChargingFull else Icons.Default.Battery4Bar,
                            contentDescription = "Battery charge status",
                            tint = if (stats.batteryPct > 20) AccentNeonGreen else Color.Red,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "${stats.batteryPct}%",
                            fontSize = 12.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                    }
                }
            }

            // Storage and location quick indicators
            deviceDiagnostics?.let { stats ->
                val storagePct = (stats.usedStorageGb / stats.totalStorageGb).toFloat()
                Column(modifier = Modifier.padding(vertical = 4.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Internal Storage (Used / Free)",
                            fontSize = 10.sp,
                            color = TextGray,
                            fontFamily = FontFamily.Monospace
                        )
                        Text(
                            text = "${stats.usedStorageGb}G / ${stats.freeStorageGb}G",
                            fontSize = 10.sp,
                            color = AccentElectricBlue,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                    Spacer(modifier = Modifier.height(3.dp))
                    LinearProgressIndicator(
                        progress = { storagePct },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(4.dp)
                            .clip(CircleShape),
                        color = AccentElectricBlue,
                        trackColor = BorderDark
                    )
                }

                stats.locationLat?.let { lat ->
                    Text(
                        text = "GPS Coordinate Sync: Lat = ${"%.4f".format(lat)}, Lon = ${"%.4f".format(stats.locationLon)}",
                        fontSize = 9.sp,
                        color = TextGray,
                        fontFamily = FontFamily.Monospace,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))
            HorizontalDivider(color = BorderDark, thickness = 0.5.dp)
            Spacer(modifier = Modifier.height(8.dp))

            // Control Toggles Grid
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                // Sensor Switch
                ToggleAssistChip(
                    label = "Sensors",
                    active = isTrackingSensors,
                    activeColor = AccentWarningGold,
                    onClick = onToggleSensors,
                    tag = "sensors_chip"
                )

                // Voice Response Switch
                ToggleAssistChip(
                    label = "Voice Out",
                    active = isVoiceModeActive,
                    activeColor = AccentNeonGreen,
                    onClick = onToggleVoice,
                    tag = "voice_chip"
                )

                // Camera Switch
                ToggleAssistChip(
                    label = "Video Share",
                    active = isCameraShareActive,
                    activeColor = AccentElectricBlue,
                    onClick = onToggleCamera,
                    tag = "camera_chip"
                )

                // Screen Context Switch
                ToggleAssistChip(
                    label = "Sync Stats",
                    active = isScreenContextActive,
                    activeColor = AccentElectricBlue,
                    onClick = onToggleScreenContext,
                    tag = "sync_chip"
                )
            }
        }
    }
}

@Composable
fun ToggleAssistChip(
    label: String,
    active: Boolean,
    activeColor: Color,
    onClick: () -> Unit,
    tag: String
) {
    Surface(
        modifier = Modifier
            .clickable { onClick() }
            .border(
                width = 1.dp,
                color = if (active) activeColor.copy(alpha = 0.7f) else BorderDark,
                shape = RoundedCornerShape(8.dp)
            )
            .testTag(tag),
        shape = RoundedCornerShape(8.dp),
        color = if (active) activeColor.copy(alpha = 0.15f) else SurfaceDark
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(if (active) activeColor else TextGray)
            )
            Text(
                text = label,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace,
                color = if (active) Color.White else TextGray
            )
        }
    }
}

// --- Live Active Sensor Panel Grid (Custom Canvas Draw blocks) ---
@Composable
fun SensorGridSection(
    accel: FloatArray,
    gyro: FloatArray,
    compass: Float,
    lux: Float,
    proximity: Float
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Accelerometer Orb Card
            Card(
                modifier = Modifier
                    .weight(1f)
                    .height(130.dp),
                colors = CardDefaults.cardColors(containerColor = SurfaceDark),
                border = BorderStroke(1.dp, BorderDark)
            ) {
                Column(modifier = Modifier.padding(8.dp)) {
                    Text(
                        text = "FORCE (ACCEL)",
                        fontSize = 9.sp,
                        color = AccentWarningGold,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    
                    // Ball simulation canvas sliding based on raw accel tilts
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                    ) {
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val center = Offset(size.width / 2, size.height / 2)
                            val maxRadius = size.width.coerceAtMost(size.height) / 2 - 8
                            
                            // Draw boundary
                            drawCircle(
                                color = BorderDark,
                                center = center,
                                radius = maxRadius,
                                style = Stroke(width = 1.dp.toPx())
                            )
                            
                            // Calculate shifted position of ball
                            // Screen: X maps to -accel[0], Y maps to accel[1]
                            val targetX = center.x + (-accel[0] / 9.8f) * maxRadius
                            val targetY = center.y + (accel[1] / 9.8f) * maxRadius
                            
                            // Constrain inside circle boundary
                            val orbOffset = Offset(
                                targetX.coerceIn(center.x - maxRadius, center.x + maxRadius),
                                targetY.coerceIn(center.y - maxRadius, center.y + maxRadius)
                            )
                            
                            // Draw orb shadow / glow lines
                            drawCircle(
                                color = AccentWarningGold.copy(alpha = 0.2f),
                                center = orbOffset,
                                radius = 12.dp.toPx()
                            )
                            drawCircle(
                                color = AccentWarningGold,
                                center = orbOffset,
                                radius = 6.dp.toPx()
                            )
                        }
                    }
                    
                    Text(
                        text = "X:${"%.1f".format(accel[0])} Y:${"%.1f".format(accel[1])} Z:${"%.1f".format(accel[2])}",
                        fontSize = 9.sp,
                        color = Color.White,
                        fontFamily = FontFamily.Monospace,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            // Gyroscope Rotational sweep card
            Card(
                modifier = Modifier
                    .weight(1f)
                    .height(130.dp),
                colors = CardDefaults.cardColors(containerColor = SurfaceDark),
                border = BorderStroke(1.dp, BorderDark)
            ) {
                Column(modifier = Modifier.padding(8.dp)) {
                    Text(
                        text = "ROTATION (GYRO)",
                        fontSize = 9.sp,
                        color = AccentElectricBlue,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace
                    )
                    Spacer(modifier = Modifier.height(4.dp))

                    // Concentric spinning sweep indicator
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                    ) {
                        // Dynamic infinite rotation animation based on gyro magnitude
                        val gyroMagnitude = kotlin.math.sqrt(gyro[0]*gyro[0] + gyro[1]*gyro[1] + gyro[2]*gyro[2])
                        val infiniteTransition = rememberInfiniteTransition()
                        val angle by infiniteTransition.animateFloat(
                            initialValue = 0f,
                            targetValue = 360f,
                            animationSpec = infiniteRepeatable(
                                animation = twinPeriod(gyroMagnitude),
                                repeatMode = RepeatMode.Restart
                            )
                        )

                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val center = Offset(size.width / 2, size.height / 2)
                            val radius = size.width.coerceAtMost(size.height) / 2.5f

                            // Concentric static circles
                            drawCircle(
                                color = BorderDark,
                                center = center,
                                radius = radius,
                                style = Stroke(width = 1.dp.toPx())
                            )
                            drawCircle(
                                color = BorderDark,
                                center = center,
                                radius = radius / 2,
                                style = Stroke(width = 0.5.dp.toPx())
                            )

                            // Rotating line indicating speed
                            rotate(angle, center) {
                                drawLine(
                                    color = AccentElectricBlue,
                                    start = center,
                                    end = Offset(center.x, center.y - radius),
                                    strokeWidth = 2.dp.toPx()
                                )
                                drawCircle(
                                    color = AccentElectricBlue,
                                    center = Offset(center.x, center.y - radius),
                                    radius = 3.dp.toPx()
                                )
                            }
                        }
                    }

                    Text(
                        text = "R:${"%.1f".format(gyro[0])} P:${"%.1f".format(gyro[1])} Y:${"%.1f".format(gyro[2])}",
                        fontSize = 9.sp,
                        color = Color.White,
                        fontFamily = FontFamily.Monospace,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            // Magnetic Compass card
            Card(
                modifier = Modifier
                    .weight(1f)
                    .height(130.dp),
                colors = CardDefaults.cardColors(containerColor = SurfaceDark),
                border = BorderStroke(1.dp, BorderDark)
            ) {
                Column(modifier = Modifier.padding(8.dp)) {
                    Text(
                        text = "COMPASS HEADING",
                        fontSize = 9.sp,
                        color = AccentNeonGreen,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace
                    )
                    Spacer(modifier = Modifier.height(4.dp))

                    // Compass dial illustration
                    Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val center = Offset(size.width / 2, size.height / 2)
                            val radius = size.width.coerceAtMost(size.height) / 2.2f

                            // Draw ring
                            drawCircle(
                                color = BorderDark,
                                center = center,
                                radius = radius,
                                style = Stroke(width = 1.dp.toPx())
                            )

                            // Rotate relative to current heading azimuth
                            rotate(-compass, center) {
                                // Draw North marker pointer
                                val arrowPath = androidx.compose.ui.graphics.Path().apply {
                                    moveTo(center.x, center.y - radius + 4)
                                    lineTo(center.x - 6, center.y - radius + 18)
                                    lineTo(center.x + 6, center.y - radius + 18)
                                    close()
                                }
                                drawPath(arrowPath, color = Color.Red)

                                // Draw South pointer
                                val southPath = androidx.compose.ui.graphics.Path().apply {
                                    moveTo(center.x, center.y + radius - 4)
                                    lineTo(center.x - 6, center.y + radius - 18)
                                    lineTo(center.x + 6, center.y + radius - 18)
                                    close()
                                }
                                drawPath(southPath, color = AccentNeonGreen)
                            }

                            // Heading value text
                            drawCircle(
                                color = SurfaceDark,
                                center = center,
                                radius = 8.dp.toPx()
                            )
                        }
                    }

                    Text(
                        text = "${"%.0f".format(compass)}° ${getCardinalDirection(compass)}",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        fontFamily = FontFamily.Monospace,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }
}

// Map compass headings cleanly
fun getCardinalDirection(angle: Float): String {
    return when (angle) {
        in 337.5f..360f, in 0f..22.5f -> "N"
        in 22.5f..67.5f -> "NE"
        in 67.5f..112.5f -> "E"
        in 112.5f..157.5f -> "SE"
        in 157.5f..202.5f -> "S"
        in 202.5f..247.5f -> "SW"
        in 247.5f..292.5f -> "W"
        in 292.5f..337.5f -> "NW"
        else -> "N"
    }
}

// Adjust rotation speed depending on sensor readings
private fun twinPeriod(magnitude: Float): DurationBasedAnimationSpec<Float> {
    val duration = if (magnitude < 0.1f) 10000 else (3000 / magnitude.coerceAtLeast(0.5f)).toInt().coerceIn(150, 5000)
    return tween(durationMillis = duration, easing = LinearEasing)
}

// --- Historical Chat Conversation Messages Bubble cards ---
@Composable
fun ChatBubble(
    message: ChatMessage,
    onReplaySpeech: (String) -> Unit,
    activePlaybackKey: Boolean
) {
    val isUser = message.sender == "user"
    val align = if (isUser) Alignment.End else Alignment.Start
    val bg = if (isUser) AccentNeonGreen.copy(alpha = 0.12f) else SurfaceDark
    val borderCol = if (isUser) AccentNeonGreen.copy(alpha = 0.4f) else BorderDark

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag(if (isUser) "user_message_bubble" else "ai_message_bubble"),
        horizontalAlignment = align
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(0.85f),
            horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start,
            verticalAlignment = Alignment.Top
        ) {
            if (!isUser) {
                Icon(
                    imageVector = Icons.Default.SmartToy,
                    contentDescription = "AI Companion",
                    tint = AccentElectricBlue,
                    modifier = Modifier
                        .padding(end = 8.dp, top = 4.dp)
                        .size(18.dp)
                )
            }

            Card(
                colors = CardDefaults.cardColors(containerColor = bg),
                border = BorderStroke(1.dp, borderCol),
                shape = RoundedCornerShape(
                    topStart = 12.dp,
                    topEnd = 12.dp,
                    bottomStart = if (isUser) 12.dp else 2.dp,
                    bottomEnd = if (isUser) 2.dp else 12.dp
                )
            ) {
                Column(modifier = Modifier.padding(10.dp)) {
                    // Title label indicator
                    Text(
                        text = if (isUser) "COMMAND CENTER" else "CORE COMPANION",
                        fontSize = 8.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        color = if (isUser) AccentNeonGreen else AccentElectricBlue,
                        modifier = Modifier.padding(bottom = 4.dp)
                    )

                    // Display attached labels
                    message.imageUrl?.let { tag ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier
                                .background(Color.Black.copy(alpha = 0.5f), RoundedCornerShape(4.dp))
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                                .padding(bottom = 6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.PhotoCamera,
                                contentDescription = "Camera Snapped",
                                tint = AccentElectricBlue,
                                modifier = Modifier.size(12.dp)
                            )
                            Text(
                                text = "CAMERA FRAME ATTACHED",
                                fontSize = 8.sp,
                                color = AccentElectricBlue,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    Text(
                        text = message.text,
                        color = Color.White,
                        fontSize = 13.sp,
                        fontFamily = FontFamily.Monospace
                    )

                    // Replay voice speaker widget
                    if (message.hasAudio && message.audioBase64 != null) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Surface(
                            modifier = Modifier
                                .clickable { onReplaySpeech(message.audioBase64) }
                                .border(1.dp, AccentElectricBlue.copy(alpha = 0.5f), RoundedCornerShape(6.dp)),
                            shape = RoundedCornerShape(6.dp),
                            color = AccentElectricBlue.copy(alpha = 0.1f)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = if (activePlaybackKey) Icons.Default.VolumeUp else Icons.Default.VolumeMute,
                                    contentDescription = "Speak response",
                                    tint = AccentElectricBlue,
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = if (activePlaybackKey) "PLAYING VOICE..." else "REPLAY VOICE ANSWER",
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = AccentElectricBlue,
                                    fontFamily = FontFamily.Monospace
                                )
                            }
                        }
                    }
                }
            }

            if (isUser) {
                Icon(
                    imageVector = Icons.Filled.Person,
                    contentDescription = "User Command",
                    tint = AccentNeonGreen,
                    modifier = Modifier
                        .padding(start = 8.dp, top = 4.dp)
                        .size(18.dp)
                )
            }
        }
    }
}

// --- Speech and Voice Control Console Dashboard ---
@Composable
fun SpeechControlDashboard(
    isVoiceOn: Boolean,
    selectedVoice: String,
    allVoices: List<String>,
    isRecording: Boolean,
    isProcessing: Boolean,
    onSelectVoice: (String) -> Unit,
    onSendTextMessage: (String) -> Unit,
    onStartSpeech: () -> Unit,
    onStopSpeech: () -> Unit,
    onCancelPlayback: () -> Unit,
    isPlaying: Boolean
) {
    var textInputText by remember { mutableStateOf("") }
    var showVoicesMenu by remember { mutableStateOf(false) }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("speech_control_panel"),
        color = SurfaceDark
    ) {
        Column(
            modifier = Modifier
                .navigationBarsPadding()
                .padding(16.dp)
        ) {
            // Processing visual loading bar or audio state wave
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(40.dp),
                contentAlignment = Alignment.Center
            ) {
                if (isProcessing) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        CircularProgressIndicator(
                            color = AccentElectricBlue,
                            modifier = Modifier.size(14.dp),
                            strokeWidth = 2.dp
                        )
                        Text(
                            text = "AI SPEECH ENGINE RESPONDING...",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = AccentElectricBlue,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                } else if (isPlaying) {
                    // Pulsing audio speaking waveform
                    Row(
                        modifier = Modifier.clickable { onCancelPlayback() },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.VolumeDown,
                            contentDescription = "Mute AI",
                            tint = AccentElectricBlue,
                            modifier = Modifier.size(16.dp)
                        )
                        SimpleSoundwaveAnimation()
                        Text(
                            text = "SPEAKING. TAP CONTROLLER TO MUTE",
                            fontSize = 10.sp,
                            color = TextGray,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                } else if (isRecording) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(10.dp)
                                .clip(CircleShape)
                                .background(Color.Red)
                        )
                        Text(
                            text = "MICROPHONE ACTIVE: CONVERSATION MODE",
                            color = Color.Red,
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Voice model choice row selector
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = "VOICE ENGINE: ",
                                fontSize = 10.sp,
                                color = TextGray,
                                fontFamily = FontFamily.Monospace
                            )
                            Box {
                                Text(
                                    text = "$selectedVoice ▾",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (isVoiceOn) AccentNeonGreen else TextGray,
                                    fontFamily = FontFamily.Monospace,
                                    modifier = Modifier
                                        .clickable { if (isVoiceOn) showVoicesMenu = true }
                                        .border(
                                            1.dp,
                                            if (isVoiceOn) AccentNeonGreen.copy(alpha = 0.5f) else BorderDark,
                                            RoundedCornerShape(4.dp)
                                        )
                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                        .testTag("voice_dropdown_anchor")
                                )
                                DropdownMenu(
                                    expanded = showVoicesMenu,
                                    onDismissRequest = { showVoicesMenu = false },
                                    modifier = Modifier.background(SurfaceDark)
                                ) {
                                    allVoices.forEach { voice ->
                                        DropdownMenuItem(
                                            text = {
                                                Text(
                                                    text = voice,
                                                    fontFamily = FontFamily.Monospace,
                                                    color = Color.White,
                                                    fontSize = 12.sp
                                                )
                                            },
                                            onClick = {
                                                onSelectVoice(voice)
                                                showVoicesMenu = false
                                            }
                                        )
                                    }
                                }
                            }
                        }

                        // Help hint
                        Text(
                            text = "Hold Button to Speak | Free Tier 2.5",
                            fontSize = 9.sp,
                            color = TextGray,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(4.dp))

            // Text Input field + Mic Hold action button row
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Main Speak Record controller button (Requires hold gestures or tap-to-record toggle)
                Button(
                    onClick = {}, // Handled by pointer input or click fallback triggers
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (isRecording) Color.Red else AccentNeonGreen,
                        contentColor = Color.Black
                    ),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .weight(0.45f)
                        .height(52.dp)
                        .testTag("hold_to_talk_button")
                        .clickable(enabled = !isProcessing) {
                            if (isRecording) onStopSpeech() else onStartSpeech()
                        }
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = if (isRecording) Icons.Default.StopCircle else Icons.Default.Mic,
                            contentDescription = "Speak Micro Indicator"
                        )
                        Text(
                            text = if (isRecording) "TAP TO SEND" else "SPEAK TO AI",
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp
                        )
                    }
                }

                // Keyboard message entries
                TextField(
                    value = textInputText,
                    onValueChange = { textInputText = it },
                    placeholder = {
                        Text(
                            "Type instructions...",
                            fontFamily = FontFamily.Monospace,
                            fontSize = 12.sp,
                            color = TextGray
                        )
                    },
                    modifier = Modifier
                        .weight(0.55f)
                        .height(52.dp)
                        .border(1.dp, BorderDark, RoundedCornerShape(10.dp))
                        .testTag("text_input_field"),
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = ObsidianBg,
                        unfocusedContainerColor = ObsidianBg,
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White,
                        disabledTextColor = TextGray,
                        cursorColor = AccentElectricBlue,
                        focusedIndicatorColor = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent
                    ),
                    shape = RoundedCornerShape(10.dp),
                    trailingIcon = {
                        IconButton(
                            onClick = {
                                if (textInputText.isNotBlank()) {
                                    onSendTextMessage(textInputText)
                                    textInputText = ""
                                }
                            },
                            enabled = !isProcessing && textInputText.isNotBlank(),
                            modifier = Modifier.testTag("send_text_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Send,
                                contentDescription = "Send",
                                tint = if (textInputText.isNotBlank()) AccentElectricBlue else TextGray
                            )
                        }
                    }
                )
            }
        }
    }
}

// Waveforms speaking
@Composable
fun SimpleSoundwaveAnimation() {
    val duration = 800
    val infiniteTransition = rememberInfiniteTransition()

    val scale1 by infiniteTransition.animateFloat(
        initialValue = 0.2f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = duration, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        )
    )

    val scale2 by infiniteTransition.animateFloat(
        initialValue = 0.4f,
        targetValue = 0.9f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = duration - 150, easing = LinearOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        )
    )

    val scale3 by infiniteTransition.animateFloat(
        initialValue = 0.1f,
        targetValue = 1.1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = duration + 100, easing = FastOutLinearInEasing),
            repeatMode = RepeatMode.Reverse
        )
    )

    Row(
        modifier = Modifier.height(20.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(modifier = Modifier.size(3.dp, 16.dp * scale1).clip(CircleShape).background(AccentElectricBlue))
        Box(modifier = Modifier.size(3.dp, 16.dp * scale2).clip(CircleShape).background(AccentElectricBlue))
        Box(modifier = Modifier.size(3.dp, 16.dp * scale3).clip(CircleShape).background(AccentElectricBlue))
        Box(modifier = Modifier.size(3.dp, 16.dp * scale1).clip(CircleShape).background(AccentElectricBlue))
    }
}

// --- Dynamic Camera Preview Viewfinder using CameraX PreviewView ---
@SuppressLint("ClickableViewAccessibility")
@Composable
fun CameraViewfinder(
    modifier: Modifier = Modifier,
    onImageCaptureReady: (ImageCapture) -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    val previewView = remember { PreviewView(context) }
    val cameraProviderFuture = remember { ProcessCameraProvider.getInstance(context) }

    LaunchedEffect(cameraProviderFuture) {
        val cameraProvider = cameraProviderFuture.get()
        val preview = Preview.Builder().build().also {
            it.surfaceProvider = previewView.surfaceProvider
        }

        val capture = ImageCapture.Builder()
            .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
            .build()

        onImageCaptureReady(capture)

        val cameraSelector = CameraSelector.DEFAULT_BACK_CAMERA

        try {
            cameraProvider.unbindAll()
            cameraProvider.bindToLifecycle(
                lifecycleOwner,
                cameraSelector,
                preview,
                capture
            )
        } catch (exc: Exception) {
            // Failed to bind camera
        }
    }

    AndroidView(
        factory = { previewView },
        modifier = modifier.fillMaxSize()
    )
}
