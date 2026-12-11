package com.hangowler.nativebeta

import android.content.Context
import android.media.AudioManager
import android.media.Ringtone
import android.media.RingtoneManager
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import org.json.JSONObject
import org.webrtc.*
import okhttp3.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.util.concurrent.TimeUnit

enum class NativeCallPhase { IDLE, INCOMING, CALLING, CONNECTING, CONNECTED, RECONNECTING, ENDED, FAILED }

object NativeCallRuntime {
    @Volatile var activeCallId: String? = null
    @Volatile private var recentlyHandledCallId: String? = null
    @Volatile private var recentlyHandledAt: Long = 0L

    fun markFinished(callId: String) {
        if (activeCallId == callId) activeCallId = null
        recentlyHandledCallId = callId
        recentlyHandledAt = System.currentTimeMillis()
    }

    fun shouldSuppressNotification(callId: String): Boolean =
        activeCallId == callId ||
            (recentlyHandledCallId == callId && System.currentTimeMillis() - recentlyHandledAt < 45_000L)
}

data class NativeCallRecord(val peerName: String, val media: String, val direction: String, val outcome: String, val endedAt: Long)

data class NativeCallState(
    val phase: NativeCallPhase = NativeCallPhase.IDLE,
    val conversationId: String? = null,
    val peerId: String? = null,
    val peerName: String = "",
    val video: Boolean = false,
    val muted: Boolean = false,
    val speakerOn: Boolean = false,
    val cameraOff: Boolean = false,
    val error: String? = null
)

/**
 * Android WebRTC call engine. Signalling remains on the authenticated HangOwler Worker.
 * UI must request RECORD_AUDIO and CAMERA (video only) before start/accept.
 */
class NativeCallEngine(
    context: Context,
    private val api: HangOwlerApi,
    private val scope: CoroutineScope
) {
    private val app = context.applicationContext
    private val _state = MutableStateFlow(NativeCallState())
    val state: StateFlow<NativeCallState> = _state
    private val _remoteVideoTrack = MutableStateFlow<VideoTrack?>(null)
    val remoteVideoTrack: StateFlow<VideoTrack?> = _remoteVideoTrack
    val localVideoTrack: VideoTrack? get() = localVideo
    val eglContext: EglBase.Context? get() = egl?.eglBaseContext
    private val http = OkHttpClient.Builder()
        .pingInterval(25, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()
    private var inbox: WebSocket? = null
    @Volatile private var inboxEnabled = false
    private var ringtone: Ringtone? = null
    private var vibrator: Vibrator? = null
    private var inboxRetry: Job? = null
    private var inboxRetryDelay = 1_000L
    private var destroyed = false
    private var pc: PeerConnection? = null
    private var factory: PeerConnectionFactory? = null
    private var egl: EglBase? = null
    private var localAudio: AudioTrack? = null
    private var localVideo: VideoTrack? = null
    private var capturer: CameraVideoCapturer? = null
    private var cameraEnumerator: CameraEnumerator? = null
    private var activeCameraName: String? = null
    private var cameraHelper: SurfaceTextureHelper? = null
    private var localVideoSource: VideoSource? = null
    private var localStream: MediaStream? = null
    private var pendingOffer: JSONObject? = null
    private var pendingCandidates = mutableListOf<IceCandidate>()
    private var remoteId: String? = null
    private var conversationId: String? = null
    private var callId: String? = null
    private var currentVideo = false
    private var ringTimeout: Job? = null
    private var iceRecoveryJob: Job? = null
    private var callStartedAt: Long = 0L
    private var callConnectedAt: Long? = null
    private var callDirection: String = "outgoing"
    private val _history = MutableStateFlow(loadHistory())
    val history: StateFlow<List<NativeCallRecord>> = _history
    private val _accountHistoryVersion = MutableStateFlow(0)
    val accountHistoryVersion: StateFlow<Int> = _accountHistoryVersion


    private fun loadHistory(): List<NativeCallRecord> {
        val raw = app.getSharedPreferences("hangowler_call_history", Context.MODE_PRIVATE).getString("records", "[]") ?: "[]"
        return runCatching {
            val array = org.json.JSONArray(raw)
            (0 until array.length()).mapNotNull { i ->
                val row = array.optJSONObject(i) ?: return@mapNotNull null
                NativeCallRecord(row.optString("peer"), row.optString("media"), row.optString("direction"), row.optString("outcome"), row.optLong("endedAt"))
            }
        }.getOrDefault(emptyList())
    }

    private fun saveHistory(outcome: String) {
        if (callStartedAt == 0L) return
        val endedAt = System.currentTimeMillis()
        val record = NativeCallRecord(_state.value.peerName.ifBlank { "HangOwler user" },
            if (currentVideo) "Video" else "Audio", callDirection, outcome, endedAt)
        val savedCallId = callId
        val savedConversationId = conversationId
        val savedPeerId = remoteId
        val savedStartedAt = callStartedAt
        val savedConnectedAt = callConnectedAt
        val savedMedia = if (currentVideo) "video" else "audio"
        val savedDirection = callDirection
        val savedError = when (outcome) {
            "No answer" -> "no-answer"
            "Declined" -> "rejected"
            "Busy" -> "busy"
            "Completed" -> null
            else -> "connection-failed"
        }
        if (!savedCallId.isNullOrBlank() && !savedConversationId.isNullOrBlank() && !savedPeerId.isNullOrBlank()) {
            scope.launch {
                val result = api.saveCallHistory(savedCallId, savedConversationId, savedPeerId, savedMedia,
                    savedDirection, savedStartedAt, savedConnectedAt, endedAt, savedError)
                if (result.isSuccess) _accountHistoryVersion.value += 1
                else android.util.Log.w("HangOwlerCalls", "Account call history save failed: ${result.errorMessage}")
            }
        }
        val updated = (listOf(record) + _history.value).take(100)
        _history.value = updated
        val array = org.json.JSONArray()
        updated.forEach { item ->
            array.put(JSONObject().put("peer", item.peerName).put("media", item.media)
                .put("direction", item.direction).put("outcome", item.outcome).put("endedAt", item.endedAt))
        }
        app.getSharedPreferences("hangowler_call_history", Context.MODE_PRIVATE).edit().putString("records", array.toString()).apply()
        callStartedAt = 0L
        callConnectedAt = null
    }

    private fun startRinging() {
        val prefs = HangOwlerNotifications.prefs(app)
        // The "Call alerts" switch in Settings turns incoming-call ringing and vibration off.
        if (!prefs.getBoolean("calls", true)) return
        val mode = HangOwlerNotifications.callSoundMode(app)
        runCatching {
            if (mode != HangOwlerNotifications.SOUND_MUTE && ringtone?.isPlaying != true) {
                val uri = if (mode == HangOwlerNotifications.SOUND_OWL) {
                    HangOwlerNotifications.owlRingUri(app)
                } else {
                    RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
                }
                ringtone = uri?.let { RingtoneManager.getRingtone(app, it) }?.also { tone ->
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                        tone.isLooping = true
                        tone.audioAttributes = android.media.AudioAttributes.Builder()
                            .setUsage(android.media.AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
                            .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build()
                    }
                    tone.play()
                }
            }
        }
        if (!HangOwlerNotifications.vibrationEnabled(app)) return
        runCatching {
            val deviceVibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                app.getSystemService(VibratorManager::class.java)?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                app.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            }
            vibrator = deviceVibrator
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                deviceVibrator?.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 800, 500), 0))
            } else {
                @Suppress("DEPRECATION")
                deviceVibrator?.vibrate(longArrayOf(0, 800, 500), 0)
            }
        }
    }

    private fun cancelIncomingCallNotification() {
        runCatching {
            (app.getSystemService(Context.NOTIFICATION_SERVICE) as android.app.NotificationManager)
                .cancel(callId.hashCode())
        }
    }

    private fun stopRinging() {
        runCatching { ringtone?.stop() }
        ringtone = null
        runCatching { vibrator?.cancel() }
        vibrator = null
    }

    fun startInbox() {
        inboxEnabled = true
        if (destroyed || !inboxEnabled || api.sessionCookieHeader().isNullOrBlank()) return
        if (inbox != null) return
        inboxRetry?.cancel(); inboxRetry = null
        loadPendingCallInvitations()
        val request = Request.Builder().url(api.callInboxUrl())
            .header("Cookie", api.sessionCookieHeader()!!)
            .header("Sec-WebSocket-Protocol", "hangowler").build()
        inbox = http.newWebSocket(request, object : WebSocketListener() {
            override fun onMessage(webSocket: WebSocket, text: String) {
                runCatching {
                    val packet = JSONObject(text)
                    if (packet.optString("kind") == "call-signal") handleSignal(packet)
                }
            }
            override fun onOpen(webSocket: WebSocket, response: Response) { inboxRetryDelay = 1_000L }
            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                if (inbox === webSocket) inbox = null
                scheduleInboxReconnect()
            }
            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                if (inbox === webSocket) inbox = null
                if (_state.value.phase != NativeCallPhase.IDLE) _state.value = _state.value.copy(error = "Call connection interrupted. Reconnecting…")
                scheduleInboxReconnect()
            }
        })
    }

    private fun loadPendingCallInvitations() {
        scope.launch {
            val result = api.pendingCallInvitations()
            if (!result.isSuccess) {
                android.util.Log.w("HangOwlerCalls", "Pending call invitations could not be loaded: ${result.status}")
                return@launch
            }
            val calls = result.json?.optJSONArray("calls") ?: return@launch
            for (index in 0 until calls.length()) {
                val invitation = calls.optJSONObject(index) ?: continue
                handleSignal(invitation)
            }
        }
    }

    fun stopInbox() {
        inboxEnabled = false
        inboxRetry?.cancel()
        inboxRetry = null
        val socket = inbox
        inbox = null
        socket?.close(1000, "Session inactive")
    }

    private fun scheduleInboxReconnect() {
        if (destroyed || !inboxEnabled || api.sessionCookieHeader().isNullOrBlank() || inboxRetry?.isActive == true) return
        inboxRetry = scope.launch {
            delay(inboxRetryDelay)
            inboxRetryDelay = (inboxRetryDelay * 2).coerceAtMost(30_000L)
            startInbox()
        }
    }

    private fun initializeFactory() {
        if (factory != null) return
        PeerConnectionFactory.initialize(
            PeerConnectionFactory.InitializationOptions.builder(app).createInitializationOptions()
        )
        egl = EglBase.create()
        factory = PeerConnectionFactory.builder()
            .setVideoEncoderFactory(DefaultVideoEncoderFactory(egl!!.eglBaseContext, true, true))
            .setVideoDecoderFactory(DefaultVideoDecoderFactory(egl!!.eglBaseContext))
            .createPeerConnectionFactory()
    }

    private fun buildMedia(video: Boolean) {
        initializeFactory()
        val audioSource = factory!!.createAudioSource(MediaConstraints())
        localAudio = factory!!.createAudioTrack("hangowler-audio", audioSource)
        localStream = factory!!.createLocalMediaStream("hangowler-local")
        localStream!!.addTrack(localAudio)
        if (video) {
            val enumerator: CameraEnumerator = if (Camera2Enumerator.isSupported(app)) Camera2Enumerator(app) else Camera1Enumerator(true)
            cameraEnumerator = enumerator
            val names = enumerator.deviceNames
            val front = names.firstOrNull { enumerator.isFrontFacing(it) }
            val chosen = front ?: names.firstOrNull()
            if (chosen != null) {
                activeCameraName = chosen
                capturer = enumerator.createCapturer(chosen, null)
                val source = factory!!.createVideoSource(false)
                localVideoSource = source
                cameraHelper = SurfaceTextureHelper.create("HangOwlerCamera", egl!!.eglBaseContext)
                capturer!!.initialize(cameraHelper, app, source.capturerObserver)
                capturer!!.startCapture(960, 540, 24)
                localVideo = factory!!.createVideoTrack("hangowler-video", source)
                localStream!!.addTrack(localVideo)
            }
        }
        val audioManager = app.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        audioManager.mode = AudioManager.MODE_IN_COMMUNICATION
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val preferredType = if (video) android.media.AudioDeviceInfo.TYPE_BUILTIN_SPEAKER
                else android.media.AudioDeviceInfo.TYPE_BUILTIN_EARPIECE
            val preferredDevice = audioManager.availableCommunicationDevices.firstOrNull { it.type == preferredType }
            if (preferredDevice != null) {
                audioManager.setCommunicationDevice(preferredDevice)
            } else {
                // Let Android choose a connected headset/Bluetooth route when an earpiece
                // or speaker is not exposed by this device.
                audioManager.clearCommunicationDevice()
            }
            _state.value = _state.value.copy(speakerOn = video && preferredDevice != null)
        } else {
            @Suppress("DEPRECATION")
            run { audioManager.isSpeakerphoneOn = video }
            _state.value = _state.value.copy(speakerOn = video)
        }
    }

    private suspend fun buildPeer() {
        initializeFactory()
        val iceServers = mutableListOf(
            PeerConnection.IceServer.builder("stun:stun.cloudflare.com:3478").createIceServer(),
            PeerConnection.IceServer.builder("stun:stun.l.google.com:19302").createIceServer()
        )
        val relay = api.turnIceServers()
        val remoteServers = relay.json?.optJSONArray("iceServers")
        if (relay.isSuccess && remoteServers != null) {
            for (index in 0 until remoteServers.length()) {
                val server = remoteServers.optJSONObject(index) ?: continue
                val rawUrls = server.opt("urls")
                val urls = when (rawUrls) {
                    is String -> listOf(rawUrls)
                    is org.json.JSONArray -> (0 until rawUrls.length()).mapNotNull { rawUrls.optString(it).takeIf { value -> value.isNotBlank() } }
                    else -> emptyList()
                }
                if (urls.isEmpty()) continue
                val builder = PeerConnection.IceServer.builder(urls)
                val username = server.optString("username")
                val credential = server.optString("credential")
                if (username.isNotBlank()) builder.setUsername(username)
                if (credential.isNotBlank()) builder.setPassword(credential)
                iceServers.add(builder.createIceServer())
            }
        } else {
            android.util.Log.w("HangOwlerCalls", "TURN unavailable; using STUN-only connectivity: ${relay.errorMessage}")
        }
        val config = PeerConnection.RTCConfiguration(iceServers).apply { sdpSemantics = PeerConnection.SdpSemantics.UNIFIED_PLAN }
        pc = factory!!.createPeerConnection(config, object : PeerConnection.Observer {
            override fun onSignalingChange(state: PeerConnection.SignalingState) {}
            override fun onIceConnectionChange(state: PeerConnection.IceConnectionState) {
                when (state) {
                    PeerConnection.IceConnectionState.CONNECTED, PeerConnection.IceConnectionState.COMPLETED -> {
                        if (callConnectedAt == null) callConnectedAt = System.currentTimeMillis()
                        iceRecoveryJob?.cancel(); iceRecoveryJob = null
                        _state.value = _state.value.copy(phase = NativeCallPhase.CONNECTED, error = null)
                    }
                    PeerConnection.IceConnectionState.DISCONNECTED -> {
                        _state.value = _state.value.copy(phase = NativeCallPhase.RECONNECTING, error = "Connection interrupted. Trying to reconnect…")
                        iceRecoveryJob?.cancel()
                        iceRecoveryJob = scope.launch {
                            delay(8_000)
                            if (_state.value.phase == NativeCallPhase.RECONNECTING) {
                                fail("The call connection could not recover. Please try again.")
                            }
                        }
                    }
                    PeerConnection.IceConnectionState.FAILED ->
                        fail("Call connection failed. Please try again.")
                    else -> Unit
                }
            }
            override fun onIceConnectionReceivingChange(receiving: Boolean) {}
            override fun onIceGatheringChange(state: PeerConnection.IceGatheringState) {}
            override fun onIceCandidate(candidate: IceCandidate) {
                val signal = JSONObject().put("type", "ice-candidate").put("callId", callId)
                    .put("candidate", JSONObject().put("candidate", candidate.sdp)
                        .put("sdpMid", candidate.sdpMid).put("sdpMLineIndex", candidate.sdpMLineIndex))
                sendSignal(signal)
            }
            override fun onIceCandidatesRemoved(candidates: Array<IceCandidate>) {}
            override fun onAddStream(stream: MediaStream) {
                _remoteVideoTrack.value = stream.videoTracks.firstOrNull()
            }
            override fun onRemoveStream(stream: MediaStream) {
                _remoteVideoTrack.value = null
            }
            override fun onDataChannel(channel: DataChannel) {}
            override fun onRenegotiationNeeded() {}
            override fun onAddTrack(receiver: RtpReceiver, streams: Array<MediaStream>) {
                (receiver.track() as? VideoTrack)?.let { _remoteVideoTrack.value = it }
            }
            override fun onTrack(transceiver: RtpTransceiver) {
                (transceiver.receiver.track() as? VideoTrack)?.let { _remoteVideoTrack.value = it }
            }
        })
        localStream?.audioTracks?.forEach { pc?.addTrack(it, listOf("hangowler-local")) }
        localStream?.videoTracks?.forEach { pc?.addTrack(it, listOf("hangowler-local")) }
    }

    fun prepareOutgoing(video: Boolean) {
        currentVideo = video
        _state.value = _state.value.copy(video = video)
    }

    fun startCall(conversation: String, peer: String, name: String, video: Boolean) {
        if (_state.value.phase !in listOf(NativeCallPhase.IDLE, NativeCallPhase.ENDED, NativeCallPhase.FAILED)) return
        conversationId = conversation; remoteId = peer; currentVideo = video; callId = java.util.UUID.randomUUID().toString()
        NativeCallRuntime.activeCallId = callId
        if (!NativeCallForegroundService.start(app, callId.orEmpty(), name, video)) {
            fail("Android could not start the call service. Please try the call again.")
            return
        }
        callStartedAt = System.currentTimeMillis(); callConnectedAt = null; callDirection = "outgoing"
        _state.value = NativeCallState(NativeCallPhase.CALLING, conversation, peer, name, video)
        scope.launch {
            try {
                buildMedia(video); buildPeer()
                pc?.createOffer(object : SdpObserver {
                    override fun onCreateSuccess(desc: SessionDescription) {
                        pc?.setLocalDescription(object : SdpObserver {
                            override fun onSetSuccess() {
                                sendSignal(JSONObject().put("type", "offer").put("callId", callId)
                                    .put("sdp", desc.description).put("media", if (video) "video" else "audio"))
                                ringTimeout = scope.launch { delay(45_000); if (_state.value.phase == NativeCallPhase.CALLING) endCall() }
                            }
                            override fun onSetFailure(error: String) { fail(error) }
                            override fun onCreateSuccess(desc: SessionDescription) {}
                            override fun onCreateFailure(error: String) {}
                        }, desc)
                    }
                    override fun onSetSuccess() {}
                    override fun onCreateFailure(error: String) { fail(error) }
                    override fun onSetFailure(error: String) { fail(error) }
                }, MediaConstraints())
            } catch (e: Exception) { fail(e.message ?: "Unable to access call media.") }
        }
    }

    fun accept() {
        // Only the first acceptance of an incoming call may initialize media. This
        // also makes rapid/double taps harmless while Android permissions and WebRTC
        // callbacks are completing.
        if (_state.value.phase != NativeCallPhase.INCOMING) return
        val offer = pendingOffer ?: return
        // Acceptance must cancel the unanswered-call timer immediately. Media and
        // WebRTC setup are asynchronous and can legitimately take several seconds.
        // Leaving the timer active could reject a call while the callee is accepting.
        ringTimeout?.cancel()
        ringTimeout = null
        cancelIncomingCallNotification()
        stopRinging()
        // Move out of INCOMING synchronously so a second tap cannot create another
        // peer connection or media capture session for the same call.
        _state.value = _state.value.copy(phase = NativeCallPhase.CONNECTING)
        currentVideo = offer.optString("media") == "video"
        NativeCallRuntime.activeCallId = callId
        if (!NativeCallForegroundService.start(app, callId.orEmpty(), _state.value.peerName, currentVideo)) {
            fail("Android could not start the call service. Please try the call again.")
            return
        }
        scope.launch {
            try {
                buildMedia(currentVideo); buildPeer()
                pc?.setRemoteDescription(object : SdpObserver {
                    override fun onSetSuccess() {
                        flushCandidates()
                        pc?.createAnswer(object : SdpObserver {
                            override fun onCreateSuccess(desc: SessionDescription) {
                                pc?.setLocalDescription(object : SdpObserver {
                                    override fun onSetSuccess() {
                                        sendSignal(JSONObject().put("type", "answer").put("callId", callId).put("sdp", desc.description))
                                        _state.value = _state.value.copy(phase = NativeCallPhase.CONNECTING)
                                    }
                                    override fun onSetFailure(error: String) { fail(error) }
                                    override fun onCreateSuccess(desc: SessionDescription) {}
                                    override fun onCreateFailure(error: String) {}
                                }, desc)
                            }
                            override fun onSetSuccess() {}
                            override fun onCreateFailure(error: String) { fail(error) }
                            override fun onSetFailure(error: String) { fail(error) }
                        }, MediaConstraints())
                    }
                    override fun onSetFailure(error: String) { fail("Could not apply the incoming offer: $error") }
                    override fun onCreateSuccess(desc: SessionDescription) {}
                    override fun onCreateFailure(error: String) {}
                }, SessionDescription(SessionDescription.Type.OFFER, offer.optString("sdp")))
                pendingOffer = null
            } catch (e: Exception) { fail(e.message ?: "Unable to accept call.") }
        }
    }

    private fun handleSignal(packet: JSONObject) {
        val signal = packet.optJSONObject("signal") ?: return
        val type = signal.optString("type")
        if (type == "offer") {
            val incomingCallId = signal.optString("callId")
            // The same offer can arrive through both the live WebSocket and the
            // pending-invitation replay. Ignore it throughout acceptance/connection,
            // not only while the UI still shows the incoming-call screen; otherwise
            // the replay can be answered with "busy" while the call is being accepted.
            if (incomingCallId.isNotBlank() && callId == incomingCallId &&
                packet.optString("conversationId") == conversationId &&
                packet.optString("senderId") == remoteId) return
            if (_state.value.phase !in listOf(NativeCallPhase.IDLE, NativeCallPhase.ENDED, NativeCallPhase.FAILED)) {
                scope.launch {
                    api.sendCallSignal(
                        packet.optString("conversationId"),
                        packet.optString("senderId"),
                        JSONObject().put("type", "busy").put("callId", incomingCallId)
                    )
                }
                return
            }
            conversationId = packet.optString("conversationId")
            remoteId = packet.optString("senderId")
            callId = signal.optString("callId")
            pendingOffer = signal
            NativeCallRuntime.activeCallId = callId
            callStartedAt = System.currentTimeMillis(); callConnectedAt = null; callDirection = "incoming"
            currentVideo = signal.optString("media") == "video"
            _state.value = NativeCallState(NativeCallPhase.INCOMING, conversationId, remoteId,
                packet.optString("senderName", "HangOwler user"), currentVideo)
            startRinging()
            ringTimeout?.cancel()
            ringTimeout = scope.launch {
                delay(45_000)
                if (_state.value.phase == NativeCallPhase.INCOMING && pendingOffer != null) {
                    sendSignal(JSONObject().put("type", "reject").put("callId", callId))
                    saveHistory("No answer")
                    finish(NativeCallPhase.ENDED, "Missed call")
                }
            }
            return
        }
        // Signals from an earlier call between the same two users can arrive late
        // over the WebSocket or pending-invitation replay. Match the call ID as well
        // as the conversation and sender before mutating the active peer connection.
        if (packet.optString("conversationId") != conversationId ||
            packet.optString("senderId") != remoteId ||
            signal.optString("callId") != callId) return
        when (type) {
            "answer" -> {
                pc?.setRemoteDescription(object : SdpObserver {
                    override fun onSetSuccess() {
                        flushCandidates()
                        _state.value = _state.value.copy(phase = NativeCallPhase.CONNECTING)
                    }
                    override fun onSetFailure(error: String) { fail("Could not apply the remote answer: $error") }
                    override fun onCreateSuccess(desc: SessionDescription) {}
                    override fun onCreateFailure(error: String) {}
                }, SessionDescription(SessionDescription.Type.ANSWER, signal.optString("sdp")))
            }
            "ice-candidate" -> {
                if (signal.optString("callId") != callId) return
                val item = signal.optJSONObject("candidate") ?: return
                val candidate = IceCandidate(item.optString("sdpMid"), item.optInt("sdpMLineIndex"), item.optString("candidate"))
                if (pc?.remoteDescription != null) pc?.addIceCandidate(candidate) else pendingCandidates.add(candidate)
            }
            "reject", "hangup", "busy" -> {
                val outcome = when (type) {
                    "reject" -> "Declined"
                    "busy" -> "Busy"
                    else -> if (callConnectedAt != null) "Completed" else "No answer"
                }
                saveHistory(outcome)
                finish(NativeCallPhase.ENDED, if (type == "busy") "The person is busy." else null)
            }
        }
    }

    private fun flushCandidates() { pendingCandidates.forEach { pc?.addIceCandidate(it) }; pendingCandidates.clear() }
    private fun observer() = object : SdpObserver {
        override fun onCreateSuccess(desc: SessionDescription) {}
        override fun onSetSuccess() {}
        override fun onCreateFailure(error: String) { fail(error) }
        override fun onSetFailure(error: String) { fail(error) }
    }

    private fun sendSignal(signal: JSONObject) {
        val conversation = conversationId ?: return
        val target = remoteId ?: return
        scope.launch { val result = api.sendCallSignal(conversation, target, signal); if (!result.isSuccess) fail(result.errorMessage) }
    }

    fun toggleMute() {
        val next = !_state.value.muted
        localAudio?.setEnabled(!next)
        _state.value = _state.value.copy(muted = next)
    }
    fun toggleSpeaker() {
        val manager = app.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val next = !_state.value.speakerOn
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val devices = manager.availableCommunicationDevices
                val target = if (next) {
                    devices.firstOrNull { it.type == android.media.AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
                } else {
                    devices.firstOrNull { it.type == android.media.AudioDeviceInfo.TYPE_BUILTIN_EARPIECE }
                        ?: devices.firstOrNull { it.type != android.media.AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
                }
                if (target == null || !manager.setCommunicationDevice(target)) {
                    _state.value = _state.value.copy(error = "Speaker routing isn't available on this device.")
                    return
                }
            } else {
                @Suppress("DEPRECATION")
                run { manager.isSpeakerphoneOn = next }
            }
            _state.value = _state.value.copy(speakerOn = next, error = null)
        } catch (failure: Exception) {
            _state.value = _state.value.copy(error = "Speaker routing isn't available on this device.")
        }
    }
    fun toggleCamera() {
        val next = !_state.value.cameraOff
        localVideo?.setEnabled(!next)
        _state.value = _state.value.copy(cameraOff = next)
    }
    fun switchCamera() {
        val camera = capturer ?: return
        val enumerator = cameraEnumerator ?: return
        val currentName = activeCameraName ?: return
        val names = enumerator.deviceNames
        val currentIsFront = enumerator.isFrontFacing(currentName)
        val alternate = names.firstOrNull { it != currentName && enumerator.isFrontFacing(it) != currentIsFront }
            ?: names.firstOrNull { it != currentName }
        if (alternate == null) {
            _state.value = _state.value.copy(error = "No second camera is available on this device.")
            return
        }
        camera.switchCamera(object : CameraVideoCapturer.CameraSwitchHandler {
            override fun onCameraSwitchDone(isFrontCamera: Boolean) {
                activeCameraName = names.firstOrNull { enumerator.isFrontFacing(it) == isFrontCamera && it != currentName } ?: alternate
                _state.value = _state.value.copy(error = null)
            }
            override fun onCameraSwitchError(errorDescription: String) {
                // Some Android camera drivers cannot switch in-place. Recreate the capturer
                // against the existing source as a fallback, without renegotiating the call.
                scope.launch(Dispatchers.IO) {
                    runCatching {
                        camera.stopCapture()
                        camera.dispose()
                        val replacement = enumerator.createCapturer(alternate, null)
                            ?: throw IllegalStateException("The alternate camera could not be opened.")
                        val helper = cameraHelper ?: throw IllegalStateException("Camera resources are unavailable.")
                        val source = localVideoSource ?: throw IllegalStateException("Video source is unavailable.")
                        replacement.initialize(helper, app, source.capturerObserver)
                        replacement.startCapture(960, 540, 24)
                        capturer = replacement
                        activeCameraName = alternate
                    }.onFailure {
                        _state.value = _state.value.copy(error = "Could not switch camera: " + (it.message ?: errorDescription))
                    }.onSuccess {
                        _state.value = _state.value.copy(error = null)
                    }
                }
            }
        })
    }
    fun reject() { cancelIncomingCallNotification(); stopRinging(); sendSignal(JSONObject().put("type", "reject").put("callId", callId)); saveHistory("Declined"); finish(NativeCallPhase.ENDED, null) }
    fun endCall() {
        sendSignal(JSONObject().put("type", "hangup").put("callId", callId))
        // A call is completed only after ICE connected; hanging up while calling or
        // connecting is a missed/unanswered call, not a successful conversation.
        saveHistory(if (callConnectedAt != null) "Completed" else "No answer")
        finish(NativeCallPhase.ENDED, null)
    }
    private fun fail(message: String) { saveHistory("Failed"); finish(NativeCallPhase.FAILED, message) }
    private fun finish(phase: NativeCallPhase, message: String?) {
        cancelIncomingCallNotification()
        stopRinging()
        ringTimeout?.cancel(); ringTimeout = null
        iceRecoveryJob?.cancel(); iceRecoveryJob = null
        runCatching { capturer?.stopCapture() }; runCatching { capturer?.dispose() }
        localAudio?.dispose(); localVideo?.dispose()
        pc?.close(); pc?.dispose(); pc = null
        localVideoSource?.dispose(); localVideoSource = null
        cameraHelper?.dispose(); cameraHelper = null
        _remoteVideoTrack.value = null
        localStream = null; localAudio = null; localVideo = null; capturer = null
        cameraEnumerator = null; activeCameraName = null
        pendingCandidates.clear(); pendingOffer = null
        callId?.takeIf { it.isNotBlank() }?.let { NativeCallRuntime.markFinished(it) }
        NativeCallForegroundService.stop(app)
        (app.getSystemService(Context.AUDIO_SERVICE) as AudioManager).apply {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) clearCommunicationDevice()
            @Suppress("DEPRECATION")
            run { isSpeakerphoneOn = false }
            mode = AudioManager.MODE_NORMAL
        }
        _state.value = NativeCallState(phase = phase, error = message)
        if (phase == NativeCallPhase.ENDED) scope.launch { delay(1500); if (_state.value.phase == NativeCallPhase.ENDED) _state.value = NativeCallState() }
    }
    fun destroy() {
        destroyed = true
        inboxEnabled = false
        inboxRetry?.cancel(); inboxRetry = null
        inbox?.close(1000, "App closed"); inbox = null
        finish(NativeCallPhase.IDLE, null)
        factory?.dispose(); factory = null; egl?.release(); egl = null
        http.dispatcher.executorService.shutdown()
    }
}
