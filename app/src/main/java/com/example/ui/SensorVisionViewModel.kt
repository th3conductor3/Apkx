package com.example.ui

import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.BuildConfig
import com.example.api.Content
import com.example.api.GeminiApiClient
import com.example.api.GenerateContentRequest
import com.example.api.GenerationConfig
import com.example.api.InlineData
import com.example.api.Part
import com.example.api.PrebuiltVoiceConfig
import com.example.api.SpeechConfig
import com.example.api.VoiceConfig
import com.example.audio.AudioRecorderPlayer
import com.example.device.DeviceDiagnostics
import com.example.device.DeviceInfoProvider
import com.example.sensor.SensorTracker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream

data class ChatMessage(
    val sender: String, // "user" or "ai" or "system"
    val text: String,
    val hasAudio: Boolean = false,
    val audioBase64: String? = null,
    val imageUrl: String? = null // local file URI or base64 if we want to display attachment in chat
)

class SensorVisionViewModel(application: Application) : AndroidViewModel(application) {

    private val context = application.applicationContext

    // Providers
    val sensorTracker = SensorTracker(context)
    val deviceInfoProvider = DeviceInfoProvider(context)
    val audioRecorderPlayer = AudioRecorderPlayer(context)

    // UI States
    private val _isTrackingSensors = MutableStateFlow(true)
    val isTrackingSensors: StateFlow<Boolean> = _isTrackingSensors.asStateFlow()

    private val _isVoiceModeActive = MutableStateFlow(true)
    val isVoiceModeActive: StateFlow<Boolean> = _isVoiceModeActive.asStateFlow()

    private val _isCameraShareActive = MutableStateFlow(false)
    val isCameraShareActive: StateFlow<Boolean> = _isCameraShareActive.asStateFlow()

    private val _isScreenContextShareActive = MutableStateFlow(true)
    val isScreenContextShareActive: StateFlow<Boolean> = _isScreenContextShareActive.asStateFlow()

    private val _isRecordingAudio = MutableStateFlow(false)
    val isRecordingAudio: StateFlow<Boolean> = _isRecordingAudio.asStateFlow()

    private val _isPlayingAudio = MutableStateFlow(false)
    val isPlayingAudio: StateFlow<Boolean> = _isPlayingAudio.asStateFlow()

    private val _isApiCalling = MutableStateFlow(false)
    val isApiCalling: StateFlow<Boolean> = _isApiCalling.asStateFlow()

    private val _errorMessage = MutableStateFlow<String?>(null)
    val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()

    private val _chatMessages = MutableStateFlow<List<ChatMessage>>(
        listOf(
            ChatMessage(
                sender = "ai",
                text = "Welcome to AI Sensor & Vision Space. I have full telemetry access to your phone's diagnostic configurations and live physical sensors. Talk or type to query anything!",
                hasAudio = false
            )
        )
    )
    val chatMessages: StateFlow<List<ChatMessage>> = _chatMessages.asStateFlow()

    // Screen-share context storage (dynamic telemetry)
    private val _deviceStats = MutableStateFlow<DeviceDiagnostics?>(null)
    val deviceStats: StateFlow<DeviceDiagnostics?> = _deviceStats.asStateFlow()

    // Selected Voice for AI response
    val prebuiltVoices = listOf("Puck", "Charon", "Kore", "Fenrir", "Aoede")
    private val _selectedVoice = MutableStateFlow("Puck")
    val selectedVoice: StateFlow<String> = _selectedVoice.asStateFlow()

    // Temporary image holder captured from Camera
    private var capturedImageBase64: String? = null
    private var capturedImageFilePath: String? = null

    init {
        // Start sensor and location feeds
        sensorTracker.startTracking()
        deviceInfoProvider.requestCurrentLocation()
        updateTelemetry()
    }

    override fun onCleared() {
        super.onCleared()
        sensorTracker.stopTracking()
        audioRecorderPlayer.stopPlayback()
    }

    fun toggleSensorTracking() {
        _isTrackingSensors.value = !_isTrackingSensors.value
        if (_isTrackingSensors.value) {
            sensorTracker.startTracking()
        } else {
            sensorTracker.stopTracking()
        }
    }

    fun toggleVoiceMode() {
        _isVoiceModeActive.value = !_isVoiceModeActive.value
        if (!_isVoiceModeActive.value) {
            audioRecorderPlayer.stopPlayback()
            _isPlayingAudio.value = false
        }
    }

    fun toggleCameraShare() {
        _isCameraShareActive.value = !_isCameraShareActive.value
        if (!_isCameraShareActive.value) {
            capturedImageBase64 = null
            capturedImageFilePath = null
        }
    }

    fun toggleScreenContextShare() {
        _isScreenContextShareActive.value = !_isScreenContextShareActive.value
    }

    fun setVoice(voiceName: String) {
        if (prebuiltVoices.contains(voiceName)) {
            _selectedVoice.value = voiceName
        }
    }

    fun updateTelemetry() {
        viewModelScope.launch(Dispatchers.IO) {
            deviceInfoProvider.requestCurrentLocation()
            _deviceStats.value = deviceInfoProvider.getDiagnostics()
        }
    }

    fun startVoiceRecording() {
        audioRecorderPlayer.stopPlayback()
        _isPlayingAudio.value = false
        _errorMessage.value = null
        try {
            audioRecorderPlayer.startRecording()
            _isRecordingAudio.value = true
        } catch (e: Exception) {
            _errorMessage.value = "Audio Record Error: ${e.message}"
        }
    }

    fun stopVoiceRecordingAndSend() {
        if (!_isRecordingAudio.value) return
        _isRecordingAudio.value = false
        _isApiCalling.value = true
        _errorMessage.value = null

        viewModelScope.launch(Dispatchers.IO) {
            try {
                val audioFile = audioRecorderPlayer.stopRecording()
                if (!audioFile.exists() || audioFile.length() == 0L) {
                    throw Exception("No voice activity detected. Please try recording again.")
                }

                // Encode recorded user voice
                val audioBytes = audioFile.readBytes()
                val audioBase64 = Base64.encodeToString(audioBytes, Base64.NO_WRAP)

                // Dispatch to Gemini request assembler
                processGenerativeRequest(audioBase64, "audio/mp4")
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    _errorMessage.value = e.message ?: "Failed to process audio recording file."
                    _isApiCalling.value = false
                }
            }
        }
    }

    /**
     * Set captured camera image parameters so they get attached to the next speech turn.
     */
    fun setCapturedCameraFrame(filePath: String) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val file = File(filePath)
                if (file.exists()) {
                    // Compress and resize image to fit nicely within token/bandwidth limits
                    val originalBitmap = BitmapFactory.decodeFile(file.absolutePath)
                    val out = ByteArrayOutputStream()
                    
                    // Resize to standard dimensions for ultra-fast processing
                    val maxDimension = 1024
                    val width = originalBitmap.width
                    val height = originalBitmap.height
                    val (newWidth, newHeight) = if (width > height) {
                        val ratio = width.toFloat() / maxDimension
                        Pair(maxDimension, (height / ratio).toInt())
                    } else {
                        val ratio = height.toFloat() / maxDimension
                        Pair((width / ratio).toInt(), maxDimension)
                    }
                    
                    val resizedBitmap = Bitmap.createScaledBitmap(originalBitmap, newWidth, newHeight, true)
                    resizedBitmap.compress(Bitmap.CompressFormat.JPEG, 75, out)
                    
                    capturedImageBase64 = Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
                    capturedImageFilePath = filePath
                }
            } catch (e: Exception) {
                // Ignore or log
            }
        }
    }

    fun sendTextMessage(text: String) {
        if (text.isBlank()) return
        
        val userMsgMessage = ChatMessage(sender = "user", text = text)
        _chatMessages.value = _chatMessages.value + userMsgMessage
        _isApiCalling.value = true
        _errorMessage.value = null

        viewModelScope.launch(Dispatchers.IO) {
            try {
                processGenerativeRequest(userTextPrompt = text)
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    _errorMessage.value = e.message ?: "API transaction failed."
                    _isApiCalling.value = false
                }
            }
        }
    }

    private suspend fun processGenerativeRequest(
        userAudioBase64: String? = null,
        audioMimeType: String? = null,
        userTextPrompt: String? = null
    ) {
        val apiKey = BuildConfig.GEMINI_API_KEY
        if (apiKey.isEmpty() || apiKey == "MY_GEMINI_API_KEY") {
            throw Exception("Gemini API key is not set! Please click 'Secrets' in the Google AI Studio sidebar and paste your valid key into GEMINI_API_KEY.")
        }

        // Gather real-time device configurations
        val stats = deviceInfoProvider.getDiagnostics()
        
        // Gather real-time sensor measurements
        val accel = sensorTracker.accelerometerData.value
        val gyro = sensorTracker.gyroscopeData.value
        val compass = sensorTracker.compassHeading.value
        val light = sensorTracker.lightIntensity.value
        val proximity = sensorTracker.proximityDistance.value

        // Assemble contextual details about current device space
        val activeSensorsDesc = sensorTracker.availableSensors.joinToString(", ")
        val screenContextText = if (_isScreenContextShareActive.value) {
            """
            [DEVICE STATE & HARDWARE TELEMETRY]
            Model: ${stats.manufacturer} ${stats.model} (SDK ${stats.sdkInt})
            Battery Level: ${stats.batteryPct}% (Charging: ${stats.isCharging})
            Internal Storage: Used ${stats.usedStorageGb} GB (Total: ${stats.totalStorageGb} GB, Available: ${stats.freeStorageGb} GB)
            Screen Resolution: ${stats.screenWidthPx}x${stats.screenHeightPx} px (Density: ${stats.screenDensityDpi} dpi)
            Location Coordinates: Lat=${stats.locationLat ?: "Unknown"}, Lon=${stats.locationLon ?: "Unknown"}
            Onboard Hardware CPU: ${stats.cpuAbis}
            Available On-Device Sensors: $activeSensorsDesc
            [LIVE SENSOR DATA FEED]
            - Accelerometer (Raw Force): X = ${"%.3f".format(accel[0])}, Y = ${"%.3f".format(accel[1])}, Z = ${"%.3f".format(accel[2])} m/s²
            - Gyroscope (Rotational Speed): X = ${"%.3f".format(gyro[0])}, Y = ${"%.3f".format(gyro[1])}, Z = ${"%.3f".format(gyro[2])} rad/s
            - Magnetometer (Compass Orientation): Azimuth Heading = ${"%.1f".format(compass)}°
            - Light Sensor (Illuminance): $light Lux
            - Proximity Sensor (Distance): ${if (proximity < 0) "Unavailable" else "$proximity cm"}
            """.trimIndent()
        } else {
            "Screen telemetry and sensor details sharing is disabled by user rules."
        }

        // Assemble Parts
        val promptParts = mutableListOf<Part>()

        // 1. Text Context describing the physical coordinates, battery, and telemetry of the screen
        promptParts.add(Part(text = "The user is interacting in real-time. Here is their system state and active onboard sensor details:\n$screenContextText\n\n"))

        // Define instruction text based on whether user sent text or audio
        if (userTextPrompt != null) {
            promptParts.add(Part(text = "User Question: $userTextPrompt"))
        } else if (userAudioBase64 != null) {
            promptParts.add(Part(text = "Answer the user's spoken voice clip attached below. Tell them about their phone sensors if they describe it."))
            promptParts.add(Part(inlineData = InlineData(mimeType = audioMimeType ?: "audio/mp4", data = userAudioBase64)))
        }

        // 2. Attach captured camera frame if camera sharing is active and we have a captured frame
        val localImageBase64 = capturedImageBase64
        val localImageFilePath = capturedImageFilePath
        if (_isCameraShareActive.value && localImageBase64 != null) {
            promptParts.add(Part(text = "\n[IMAGE FEED FROM REAR CAMERA ATTACHED] See what the user's camera is looking at right now:\n"))
            promptParts.add(Part(inlineData = InlineData(mimeType = "image/jpeg", data = localImageBase64)))
        }

        // Prepare System Instructions to enforce conversational speech tone
        val systemInstruction = Content(
            parts = listOf(
                Part(
                    text = """
                    You are a helpful, responsive Android Device AI companion named "Vision'.
                    The user has enabled real-time hardware telemetry screen context sharing AND video feed sharing.
                    
                    When speaking:
                    1. Keep replies conversational, concise, and focused.
                    2. If they are asking about motion, analyze the raw accelerometer/gyroscope/magnetic compass values!
                    3. If they ask about light/environment, look at the Lux sensor value. If it's very dark (e.g. 0-10 lux), joke or reply accordingly.
                    4. If they shared their camera view, describe what you see in the frame in connection with their current physical orientation or device properties.
                    5. Avoid verbose tech lists unless specifically requested. Speak like a friendly buddy who is embedded inside their hardware.
                    6. Since the user is on a mobile device, keep your speak duration under 15-20 seconds maximum.
                    """.trimIndent()
                )
            )
        )

        // Construct standard conversational contents log to maintain state context
        val contents = listOf(Content(role = "user", parts = promptParts))

        // Set configuration modal based on voice toggle state
        val isVoiceOn = _isVoiceModeActive.value
        val config = GenerationConfig(
            responseModalities = if (isVoiceOn) listOf("AUDIO", "TEXT") else listOf("TEXT"),
            speechConfig = if (isVoiceOn) SpeechConfig(
                voiceConfig = VoiceConfig(
                    prebuiltVoiceConfig = PrebuiltVoiceConfig(voiceName = _selectedVoice.value)
                )
            ) else null,
            temperature = 0.6f
        )

        val request = GenerateContentRequest(
            contents = contents,
            generationConfig = config,
            systemInstruction = systemInstruction
        )

        try {
            val response = GeminiApiClient.service.generateContent(apiKey, request)
            
            // Parse response content
            val candidate = response.candidates?.firstOrNull()
            val responseContent = candidate?.content

            var responseText = ""
            var returnedAudioBase64: String? = null

            responseContent?.parts?.forEach { part ->
                if (part.text != null) {
                    responseText += part.text
                }
                if (part.inlineData != null && part.inlineData.mimeType.contains("audio", true)) {
                    returnedAudioBase64 = part.inlineData.data
                }
            }

            if (responseText.isBlank() && returnedAudioBase64 != null) {
                responseText = "*Audio Response*"
            } else if (responseText.isBlank()) {
                responseText = "[The AI could not formulate a response. Perhaps the API limit was reached or the inputs are blocked.]"
            }

            val finalResponseText = responseText
            val finalAudioBase64 = returnedAudioBase64

            withContext(Dispatchers.Main) {
                // Clear photo buffers to make way for the next capture turn
                if (_isCameraShareActive.value) {
                    capturedImageBase64 = null
                    // Delete local file to save storage
                    localImageFilePath?.let { File(it).delete() }
                    capturedImageFilePath = null
                }

                // If user recorded speech, append a representation to keep history symmetric
                if (userTextPrompt == null) {
                    _chatMessages.value = _chatMessages.value + ChatMessage(
                        sender = "user",
                        text = "🎤 Spoken Voice Command",
                        imageUrl = if (_isCameraShareActive.value && localImageBase64 != null) "camera" else null
                    )
                } else if (_isCameraShareActive.value && localImageBase64 != null) {
                    // Update user last prompt indicating picture was shared
                    val lastMsg = _chatMessages.value.lastOrNull()
                    if (lastMsg != null && lastMsg.sender == "user") {
                        _chatMessages.value = _chatMessages.value.dropLast(1) + lastMsg.copy(imageUrl = "camera")
                    }
                }

                _chatMessages.value = _chatMessages.value + ChatMessage(
                    sender = "ai",
                    text = finalResponseText,
                    hasAudio = finalAudioBase64 != null,
                    audioBase64 = finalAudioBase64
                )

                _isApiCalling.value = false

                // Auto-play the vocal response if voice is active and we have audio output
                if (isVoiceOn && finalAudioBase64 != null) {
                    playBackSpeechResponse(finalAudioBase64)
                }
            }
        } catch (e: Exception) {
            withContext(Dispatchers.Main) {
                _isApiCalling.value = false
                _errorMessage.value = "Gemini API Error: ${e.message}"
            }
        }
    }

    fun playBackSpeechResponse(base64Audio: String) {
        audioRecorderPlayer.playBase64Audio(
            base64Audio = base64Audio,
            listener = object : AudioRecorderPlayer.PlaybackListener {
                override fun onPlaybackStarted() {
                    _isPlayingAudio.value = true
                }

                override fun onPlaybackFinished() {
                    _isPlayingAudio.value = false
                }

                override fun onPlaybackError(error: String) {
                    _isPlayingAudio.value = false
                    _errorMessage.value = error
                }
            }
        )
    }

    fun stopResponsePlayback() {
        audioRecorderPlayer.stopPlayback()
        _isPlayingAudio.value = false
    }

    fun clearChat() {
        _chatMessages.value = listOf(
            ChatMessage(
                sender = "ai",
                text = "Chat history cleared. Live diagnostics & sensors remain synced. How can I help you?",
                hasAudio = false
            )
        )
        audioRecorderPlayer.stopPlayback()
        _isPlayingAudio.value = false
        _errorMessage.value = null
    }
}
