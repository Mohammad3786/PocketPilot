package com.pocketpilot.core.cast

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import androidx.mediarouter.media.MediaRouteSelector
import androidx.mediarouter.media.MediaRouter
import com.google.android.gms.cast.CastMediaControlIntent
import com.google.android.gms.cast.CastStatusCodes
import com.google.android.gms.cast.MediaError
import com.google.android.gms.cast.MediaInfo
import com.google.android.gms.cast.MediaLoadRequestData
import com.google.android.gms.cast.MediaMetadata
import com.google.android.gms.cast.MediaSeekOptions
import com.google.android.gms.cast.MediaStatus
import com.google.android.gms.cast.framework.CastContext
import com.google.android.gms.cast.framework.CastSession
import com.google.android.gms.cast.framework.SessionManagerListener
import com.google.android.gms.cast.framework.media.RemoteMediaClient
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.io.InputStream
import java.net.InetAddress
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Local Google Cast Default Media Receiver controller backed by [SingleFileHttpServer].
 *
 * Security invariants:
 * - No local HTTP server runs until the user casts a validated local media item.
 * - Unsupported formats are rejected before any server is started.
 * - The server serves ONLY that single `ContentResolver` URI via a random token URL.
 * - The server shuts down immediately on stop, disconnect, session end, error, or media switch.
 * - URLs, tokens, file names, and content URIs are never logged.
 */
@Singleton
class GoogleCastMediaController @Inject constructor(
    @ApplicationContext private val context: Context,
) : MediaCastController {

    private val mainHandler = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _sessionState = MutableStateFlow<CastSessionState>(CastSessionState.Idle)
    override val sessionState: StateFlow<CastSessionState> = _sessionState.asStateFlow()

    private val _discoveredDevices = MutableStateFlow<List<CastDeviceInfo>>(emptyList())
    override val discoveredDevices: StateFlow<List<CastDeviceInfo>> = _discoveredDevices.asStateFlow()

    private val _selectedDevice = MutableStateFlow<CastDeviceInfo?>(null)
    override val selectedDevice: StateFlow<CastDeviceInfo?> = _selectedDevice.asStateFlow()

    private val _isServerRunning = MutableStateFlow(false)
    override val isServerRunning: StateFlow<Boolean> = _isServerRunning.asStateFlow()

    private val routeSelector: MediaRouteSelector by lazy {
        MediaRouteSelector.Builder()
            .addControlCategory(
                CastMediaControlIntent.categoryForCast(
                    CastMediaControlIntent.DEFAULT_MEDIA_RECEIVER_APPLICATION_ID,
                ),
            )
            .build()
    }

    private var castContext: CastContext? = null
    private var mediaRouter: MediaRouter? = null
    private var sessionListenerRegistered = false
    private var isDiscovering = false

    @Volatile
    private var activeSession: CastSession? = null

    @Volatile
    private var attachedMediaClient: RemoteMediaClient? = null

    @Volatile
    private var activeServer: SingleFileHttpServer? = null

    @Volatile
    private var activeMediaKind: CastMediaKind? = null

    @Volatile
    private var activeMediaTitle: String = ""

    @Volatile
    private var hasSeenActivePlayback: Boolean = false

    private val mediaGeneration = AtomicLong(0L)
    private var pollingJob: Job? = null

    private val mediaRouterCallback = object : MediaRouter.Callback() {
        override fun onRouteAdded(router: MediaRouter, route: MediaRouter.RouteInfo) {
            refreshDiscoveredDevices(router)
        }

        override fun onRouteRemoved(router: MediaRouter, route: MediaRouter.RouteInfo) {
            refreshDiscoveredDevices(router)
        }

        override fun onRouteChanged(router: MediaRouter, route: MediaRouter.RouteInfo) {
            refreshDiscoveredDevices(router)
        }

        override fun onRouteUnselected(router: MediaRouter, route: MediaRouter.RouteInfo, reason: Int) {
            if (activeSession?.isConnected != true) {
                _selectedDevice.value = null
            }
            refreshDiscoveredDevices(router)
        }
    }

    private val sessionManagerListener = object : SessionManagerListener<CastSession> {
        override fun onSessionStarting(session: CastSession) {
            val name = session.castDevice?.friendlyName ?: _selectedDevice.value?.name ?: "Cast TV"
            _sessionState.value = CastSessionState.Connecting(name)
        }

        override fun onSessionStarted(session: CastSession, sessionId: String) {
            attachSession(session)
        }

        override fun onSessionStartFailed(session: CastSession, error: Int) {
            shutdownServerAndResetPlayback()
            activeSession = null
            _selectedDevice.value = null
            _sessionState.value = CastSessionState.Error(
                reason = "Could not connect to the Cast TV.",
                nextStep = "Make sure your phone and TV are on the same home Wi-Fi network, then try again.",
            )
            mediaRouter?.let(::refreshDiscoveredDevices)
        }

        override fun onSessionEnding(session: CastSession) {
            shutdownServerAndResetPlayback()
        }

        override fun onSessionEnded(session: CastSession, error: Int) {
            detachMediaClient()
            shutdownServerAndResetPlayback()
            activeSession = null
            _selectedDevice.value = null
            _sessionState.value = if (error == CastStatusCodes.SUCCESS) {
                CastSessionState.Idle
            } else {
                CastSessionState.Error(
                    reason = "Connection to the Cast TV ended.",
                    nextStep = "Reconnect to your TV on the same home Wi-Fi network and try again.",
                )
            }
            mediaRouter?.let(::refreshDiscoveredDevices)
        }

        override fun onSessionResuming(session: CastSession, sessionId: String) {
            val name = session.castDevice?.friendlyName ?: "Cast TV"
            _sessionState.value = CastSessionState.Connecting(name)
        }

        override fun onSessionResumed(session: CastSession, wasSuspended: Boolean) {
            attachSession(session)
        }

        override fun onSessionResumeFailed(session: CastSession, error: Int) {
            detachMediaClient()
            shutdownServerAndResetPlayback()
            activeSession = null
            _selectedDevice.value = null
            _sessionState.value = CastSessionState.Idle
        }

        override fun onSessionSuspended(session: CastSession, reason: Int) {
            shutdownServerAndResetPlayback()
        }
    }

    private val remoteMediaCallback = object : RemoteMediaClient.Callback() {
        override fun onStatusUpdated() {
            val client = attachedMediaClient ?: return
            val status = client.mediaStatus ?: return
            handleMediaStatusUpdate(client, status)
        }

        override fun onMediaError(mediaError: MediaError) {
            shutdownServerAndResetPlayback()
            _sessionState.value = CastSessionState.Error(
                reason = "Format not supported by this TV.",
                nextStep = "Try an MP4 (H.264) video, MP3/M4A/WAV/FLAC audio file, or JPG/PNG/WebP photo instead.",
            )
        }
    }

    override fun startDeviceDiscovery() {
        runOnMainAsync {
            if (!ensureCastInitialized()) return@runOnMainAsync
            val router = mediaRouter ?: return@runOnMainAsync
            if (!isDiscovering) {
                router.addCallback(
                    routeSelector,
                    mediaRouterCallback,
                    MediaRouter.CALLBACK_FLAG_REQUEST_DISCOVERY,
                )
                isDiscovering = true
            }
            refreshDiscoveredDevices(router)
        }
    }

    override fun stopDeviceDiscovery() {
        runOnMainAsync {
            if (isDiscovering) {
                mediaRouter?.removeCallback(mediaRouterCallback)
                isDiscovering = false
            }
        }
    }

    override fun selectDevice(deviceId: String): Result<Unit> {
        return runOnMainBlocking {
            if (!ensureCastInitialized()) {
                return@runOnMainBlocking Result.failure(
                    IllegalStateException("Google Play Services is required for Google Cast."),
                )
            }
            val router = mediaRouter ?: return@runOnMainBlocking Result.failure(
                IllegalStateException("Cast device discovery is unavailable."),
            )
            val route = router.routes.firstOrNull {
                it.matchesSelector(routeSelector) && !it.isDefault && it.id == deviceId
            } ?: return@runOnMainBlocking Result.failure(
                IllegalArgumentException("Cast device is no longer available."),
            )

            _selectedDevice.value = CastDeviceInfo(
                id = route.id,
                name = route.name,
                description = route.description.orEmpty(),
                isConnected = false,
            )
            _sessionState.value = CastSessionState.Connecting(route.name)
            router.selectRoute(route)
            Result.success(Unit)
        }
    }

    override fun disconnectDevice() {
        runOnMainAsync {
            shutdownServerAndResetPlayback()
            detachMediaClient()
            val ctx = castContext
            val router = mediaRouter
            if (ctx != null) {
                runCatching { ctx.sessionManager.endCurrentSession(true) }
            }
            if (router != null && router.selectedRoute.matchesSelector(routeSelector)) {
                runCatching { router.unselect(MediaRouter.UNSELECT_REASON_STOPPED) }
            }
            activeSession = null
            _selectedDevice.value = null
            _sessionState.value = CastSessionState.Idle
            router?.let(::refreshDiscoveredDevices)
        }
    }

    override suspend fun castLocalMedia(uriString: String): Result<Unit> {
        val session = withContext(Dispatchers.Main.immediate) {
            if (!ensureCastInitialized()) return@withContext null
            activeSession ?: castContext?.sessionManager?.currentCastSession?.also(::attachSession)
        }

        if (session == null || !session.isConnected) {
            val currentState = _sessionState.value
            if (currentState !is CastSessionState.Error) {
                _sessionState.value = CastSessionState.Error(
                    reason = "Select a Cast TV first.",
                    nextStep = "Choose a TV on your home Wi-Fi network before picking media to cast.",
                )
            }
            return Result.failure(IllegalStateException("Select a Cast TV first."))
        }

        val remoteClient = withContext(Dispatchers.Main.immediate) { session.remoteMediaClient }
            ?: return Result.failure(IllegalStateException("Select a Cast TV first."))

        // Stop any previous server immediately when switching media.
        val generation = mediaGeneration.incrementAndGet()
        shutdownServerAndResetPlayback(keepGeneration = true)

        val uri = runCatching { Uri.parse(uriString) }.getOrNull()
        if (uri == null || uri.scheme != ContentResolver.SCHEME_CONTENT) {
            _sessionState.value = CastSessionState.Error(
                reason = "Could not open the selected file.",
                nextStep = "Pick a photo, video, or audio file using the Android file picker.",
            )
            return Result.failure(IllegalArgumentException("Only Android content URIs are supported."))
        }

        val metadataInfo = withContext(Dispatchers.IO) { queryMediaMetadata(uri) }
        val validation = CastFormatValidator.validate(metadataInfo.rawMimeType, metadataInfo.displayName)
        val kind = validation.getOrElse { error ->
            val formatError = error as? UnsupportedCastFormatException
            _sessionState.value = CastSessionState.Error(
                reason = formatError?.reason ?: "Format not supported for casting.",
                nextStep = formatError?.nextStep
                    ?: "Choose an MP4/WebM video, MP3/M4A/WAV/FLAC audio file, or JPG/PNG/WebP/GIF photo.",
            )
            return Result.failure(error)
        }

        val normalizedMimeType = CastFormatValidator.normalizeMimeType(
            metadataInfo.rawMimeType,
            metadataInfo.displayName,
        ) ?: return Result.failure(IllegalStateException("Format not supported for casting."))
        val safeExtension = CastFormatValidator.safeExtensionFor(normalizedMimeType)
        val title = metadataInfo.displayName?.takeIf { it.isNotBlank() } ?: defaultTitleFor(kind)

        val lanIpv4 = withContext(Dispatchers.IO) { SingleFileHttpServer.resolveLanIpv4Address() }
        if (lanIpv4 == null) {
            _sessionState.value = CastSessionState.Error(
                reason = "Phone is not connected to a local Wi-Fi network.",
                nextStep = "Connect your phone to the same home Wi-Fi network as your TV, then try again.",
            )
            return Result.failure(IllegalStateException("Local Wi-Fi IPv4 address unavailable."))
        }

        val source = LocalMediaSource(
            mimeType = normalizedMimeType,
            contentLength = metadataInfo.sizeBytes,
            openStream = { openContentStream(uri) },
            openStreamAt = { offset -> openContentStreamAt(uri, offset) },
        )

        val server = SingleFileHttpServer(
            mediaSource = source,
            safeExtension = safeExtension,
        )

        val mediaUrl = try {
            withContext(Dispatchers.IO) {
                val bindAddress = InetAddress.getByName(lanIpv4)
                server.start(bindAddress)
                server.mediaUrl(lanIpv4)
            }
        } catch (ex: Exception) {
            server.stop()
            _isServerRunning.value = false
            _sessionState.value = CastSessionState.Error(
                reason = "Could not start local media sharing.",
                nextStep = "Check your home Wi-Fi connection and try again.",
            )
            return Result.failure(ex)
        }

        // Abort cleanly if stop()/disconnect()/another cast occurred while starting.
        if (mediaGeneration.get() != generation || activeSession?.isConnected != true) {
            server.stop()
            _isServerRunning.value = false
            return Result.failure(IllegalStateException("Casting was cancelled."))
        }

        activeServer = server
        _isServerRunning.value = true
        activeMediaKind = kind
        activeMediaTitle = title
        hasSeenActivePlayback = false
        _sessionState.value = CastSessionState.Preparing(title)

        val castMetadataType = when (kind) {
            CastMediaKind.PHOTO -> MediaMetadata.MEDIA_TYPE_PHOTO
            CastMediaKind.VIDEO -> MediaMetadata.MEDIA_TYPE_MOVIE
            CastMediaKind.AUDIO -> MediaMetadata.MEDIA_TYPE_MUSIC_TRACK
        }
        val mediaMetadata = MediaMetadata(castMetadataType).apply {
            putString(MediaMetadata.KEY_TITLE, title)
        }
        val mediaInfo = MediaInfo.Builder(mediaUrl)
            .setStreamType(MediaInfo.STREAM_TYPE_BUFFERED)
            .setContentType(normalizedMimeType)
            .setMetadata(mediaMetadata)
            .build()
        val requestData = MediaLoadRequestData.Builder()
            .setMediaInfo(mediaInfo)
            .setAutoplay(true)
            .build()

        return withContext(Dispatchers.Main.immediate) {
            try {
                attachMediaClient(remoteClient)
                remoteClient.load(requestData).setResultCallback { result ->
                    if (mediaGeneration.get() != generation) return@setResultCallback
                    if (!result.status.isSuccess) {
                        shutdownServerAndResetPlayback()
                        _sessionState.value = CastSessionState.Error(
                            reason = "Format not supported by this TV.",
                            nextStep = "Try an MP4 (H.264) video, MP3/M4A/WAV/FLAC audio file, or JPG/PNG/WebP photo instead.",
                        )
                    } else if (kind == CastMediaKind.PHOTO) {
                        // Photos have no timeline playback; keep server alive until stop/switch/disconnect.
                        _sessionState.value = CastSessionState.Playing(
                            title = title,
                            kind = CastMediaKind.PHOTO,
                            isPaused = false,
                        )
                    }
                }
                Result.success(Unit)
            } catch (ex: Exception) {
                shutdownServerAndResetPlayback()
                _sessionState.value = CastSessionState.Error(
                    reason = "Could not send media to the TV.",
                    nextStep = "Make sure the TV is still connected on your home Wi-Fi, then try again.",
                )
                Result.failure(ex)
            }
        }
    }

    override suspend fun togglePlayPause(): Result<Unit> {
        val state = _sessionState.value
        if (state !is CastSessionState.Playing) {
            return Result.failure(IllegalStateException("Nothing is currently playing."))
        }
        if (state.kind == CastMediaKind.PHOTO) {
            return Result.failure(UnsupportedOperationException("Photos can't be paused or resumed."))
        }

        return withContext(Dispatchers.Main.immediate) {
            val client = activeSession?.remoteMediaClient
                ?: return@withContext Result.failure(IllegalStateException("Select a Cast TV first."))
            if (state.isPaused) {
                client.play()
            } else {
                client.pause()
            }
            Result.success(Unit)
        }
    }

    override suspend fun seekTo(positionMs: Long): Result<Unit> {
        val state = _sessionState.value
        if (state !is CastSessionState.Playing) {
            return Result.failure(IllegalStateException("Nothing is currently playing."))
        }
        if (state.kind == CastMediaKind.PHOTO) {
            return Result.failure(UnsupportedOperationException("Photos can't be scrubbed."))
        }

        val clamped = if (state.durationMs > 0L) {
            positionMs.coerceIn(0L, state.durationMs)
        } else {
            positionMs.coerceAtLeast(0L)
        }

        return withContext(Dispatchers.Main.immediate) {
            val client = activeSession?.remoteMediaClient
                ?: return@withContext Result.failure(IllegalStateException("Select a Cast TV first."))
            val options = MediaSeekOptions.Builder()
                .setPosition(clamped)
                .build()
            client.seek(options)
            Result.success(Unit)
        }
    }

    override suspend fun stop() {
        shutdownServerAndResetPlayback()
        withContext(Dispatchers.Main.immediate) {
            runCatching { activeSession?.remoteMediaClient?.stop() }
            val session = activeSession
            _sessionState.value = if (session != null && session.isConnected) {
                CastSessionState.Connected(session.castDevice?.friendlyName ?: "Cast TV")
            } else {
                CastSessionState.Idle
            }
        }
    }

    private fun ensureCastInitialized(): Boolean {
        if (castContext != null && mediaRouter != null) {
            return true
        }

        val gmsStatus = try {
            GoogleApiAvailability.getInstance().isGooglePlayServicesAvailable(context)
        } catch (_: Exception) {
            ConnectionResult.SERVICE_MISSING
        }

        if (gmsStatus != ConnectionResult.SUCCESS) {
            _sessionState.value = CastSessionState.Error(
                reason = "Google Play Services is required for Google Cast.",
                nextStep = "Use the system screen-mirroring button below instead.",
            )
            return false
        }

        return try {
            val ctx = CastContext.getSharedInstance(context)
            val router = MediaRouter.getInstance(context)
            castContext = ctx
            mediaRouter = router
            if (!sessionListenerRegistered) {
                ctx.sessionManager.addSessionManagerListener(
                    sessionManagerListener,
                    CastSession::class.java,
                )
                sessionListenerRegistered = true
            }
            ctx.sessionManager.currentCastSession?.takeIf { it.isConnected }?.let(::attachSession)
            true
        } catch (_: Exception) {
            _sessionState.value = CastSessionState.Error(
                reason = "Google Play Services is required for Google Cast.",
                nextStep = "Use the system screen-mirroring button below instead.",
            )
            false
        }
    }

    private fun attachSession(session: CastSession) {
        activeSession = session
        session.remoteMediaClient?.let(::attachMediaClient)
        val deviceName = session.castDevice?.friendlyName ?: _selectedDevice.value?.name ?: "Cast TV"
        val currentRouteId = mediaRouter?.selectedRoute?.id ?: session.castDevice?.deviceId.orEmpty()
        _selectedDevice.value = CastDeviceInfo(
            id = currentRouteId,
            name = deviceName,
            description = session.castDevice?.modelName.orEmpty(),
            isConnected = true,
        )
        if (_sessionState.value !is CastSessionState.Playing &&
            _sessionState.value !is CastSessionState.Preparing
        ) {
            _sessionState.value = CastSessionState.Connected(deviceName)
        }
        mediaRouter?.let(::refreshDiscoveredDevices)
    }

    private fun attachMediaClient(client: RemoteMediaClient) {
        if (attachedMediaClient === client) return
        attachedMediaClient?.unregisterCallback(remoteMediaCallback)
        attachedMediaClient = client
        client.registerCallback(remoteMediaCallback)
    }

    private fun detachMediaClient() {
        attachedMediaClient?.unregisterCallback(remoteMediaCallback)
        attachedMediaClient = null
    }

    private fun handleMediaStatusUpdate(client: RemoteMediaClient, status: MediaStatus) {
        val kind = activeMediaKind ?: return
        val title = activeMediaTitle.ifBlank { defaultTitleFor(kind) }
        val durationMs = status.mediaInfo?.streamDuration?.takeIf { it > 0L } ?: 0L
        val positionMs = client.approximateStreamPosition.coerceAtLeast(0L)

        when (status.playerState) {
            MediaStatus.PLAYER_STATE_PLAYING -> {
                hasSeenActivePlayback = true
                _sessionState.value = CastSessionState.Playing(
                    title = title,
                    kind = kind,
                    isPaused = false,
                    positionMs = positionMs,
                    durationMs = durationMs,
                )
                if (kind != CastMediaKind.PHOTO) {
                    startPositionPolling(client)
                } else {
                    stopPositionPolling()
                }
            }

            MediaStatus.PLAYER_STATE_PAUSED -> {
                hasSeenActivePlayback = true
                stopPositionPolling()
                _sessionState.value = CastSessionState.Playing(
                    title = title,
                    kind = kind,
                    isPaused = true,
                    positionMs = positionMs,
                    durationMs = durationMs,
                )
            }

            MediaStatus.PLAYER_STATE_BUFFERING,
            MediaStatus.PLAYER_STATE_LOADING,
            -> {
                hasSeenActivePlayback = true
                stopPositionPolling()
                _sessionState.value = CastSessionState.Preparing(title)
            }

            MediaStatus.PLAYER_STATE_IDLE -> {
                stopPositionPolling()
                when (status.idleReason) {
                    MediaStatus.IDLE_REASON_ERROR -> {
                        shutdownServerAndResetPlayback()
                        _sessionState.value = CastSessionState.Error(
                            reason = "Format not supported by this TV.",
                            nextStep = "Try an MP4 (H.264) video, MP3/M4A/WAV/FLAC audio file, or JPG/PNG/WebP photo instead.",
                        )
                    }

                    MediaStatus.IDLE_REASON_FINISHED -> {
                        if (kind == CastMediaKind.PHOTO) {
                            // Keep photos on screen and server alive until Stop / switch / disconnect.
                            _sessionState.value = CastSessionState.Playing(
                                title = title,
                                kind = CastMediaKind.PHOTO,
                                isPaused = false,
                            )
                        } else if (hasSeenActivePlayback) {
                            shutdownServerAndResetPlayback()
                            setConnectedOrIdle()
                        }
                    }

                    MediaStatus.IDLE_REASON_CANCELED,
                    MediaStatus.IDLE_REASON_INTERRUPTED,
                    -> {
                        if (hasSeenActivePlayback) {
                            shutdownServerAndResetPlayback()
                            setConnectedOrIdle()
                        }
                    }
                }
            }
        }
    }

    private fun startPositionPolling(client: RemoteMediaClient) {
        if (pollingJob?.isActive == true) return
        pollingJob = scope.launch(Dispatchers.Main.immediate) {
            while (isActive) {
                delay(POSITION_POLL_INTERVAL_MS)
                val current = _sessionState.value
                if (current !is CastSessionState.Playing || current.isPaused || current.kind == CastMediaKind.PHOTO) {
                    break
                }
                if (attachedMediaClient !== client) break
                val positionMs = client.approximateStreamPosition.coerceAtLeast(0L)
                val durationMs = client.mediaStatus?.mediaInfo?.streamDuration?.takeIf { it > 0L }
                    ?: current.durationMs
                _sessionState.value = current.copy(
                    positionMs = positionMs,
                    durationMs = durationMs,
                )
            }
        }
    }

    private fun stopPositionPolling() {
        pollingJob?.cancel()
        pollingJob = null
    }

    private fun shutdownServerAndResetPlayback(keepGeneration: Boolean = false) {
        if (!keepGeneration) {
            mediaGeneration.incrementAndGet()
        }
        stopPositionPolling()
        val server = activeServer
        activeServer = null
        server?.stop()
        _isServerRunning.value = false
        activeMediaKind = null
        activeMediaTitle = ""
        hasSeenActivePlayback = false
    }

    private fun setConnectedOrIdle() {
        val session = activeSession
        _sessionState.value = if (session != null && session.isConnected) {
            CastSessionState.Connected(session.castDevice?.friendlyName ?: "Cast TV")
        } else {
            CastSessionState.Idle
        }
    }

    private fun refreshDiscoveredDevices(router: MediaRouter) {
        val connectedId = _selectedDevice.value?.takeIf { it.isConnected }?.id
        val devices = router.routes
            .filter { it.matchesSelector(routeSelector) && !it.isDefault }
            .map { route ->
                CastDeviceInfo(
                    id = route.id,
                    name = route.name,
                    description = route.description.orEmpty(),
                    isConnected = route.isSelected && activeSession?.isConnected == true ||
                        (connectedId != null && route.id == connectedId),
                )
            }
        _discoveredDevices.value = devices
    }

    private fun queryMediaMetadata(uri: Uri): LocalMediaMetadata {
        val resolver = context.contentResolver
        val rawMimeType = runCatching { resolver.getType(uri) }.getOrNull()
        var displayName: String? = null
        var sizeBytes: Long? = null

        runCatching {
            resolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                null,
                null,
                null,
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (nameIndex >= 0 && !cursor.isNull(nameIndex)) {
                        displayName = cursor.getString(nameIndex)
                    }
                    val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (sizeIndex >= 0 && !cursor.isNull(sizeIndex)) {
                        val size = cursor.getLong(sizeIndex)
                        if (size >= 0L) sizeBytes = size
                    }
                }
            }
        }

        if (sizeBytes == null) {
            runCatching {
                resolver.openAssetFileDescriptor(uri, "r")?.use { afd ->
                    if (afd.length >= 0L) {
                        sizeBytes = afd.length
                    }
                }
            }
        }

        return LocalMediaMetadata(
            displayName = displayName,
            sizeBytes = sizeBytes,
            rawMimeType = rawMimeType,
        )
    }

    private fun openContentStream(uri: Uri): InputStream {
        return context.contentResolver.openInputStream(uri)
            ?: throw IOException("Unable to open selected media stream.")
    }

    private fun openContentStreamAt(uri: Uri, offset: Long): InputStream {
        val pfd = runCatching { context.contentResolver.openFileDescriptor(uri, "r") }.getOrNull()
        if (pfd != null) {
            val stream = ParcelFileDescriptor.AutoCloseInputStream(pfd)
            try {
                stream.channel.position(offset)
                return stream
            } catch (_: IOException) {
                runCatching { stream.close() }
            } catch (ex: Throwable) {
                runCatching { stream.close() }
                throw ex
            }
        }
        val fallback = openContentStream(uri)
        try {
            SingleFileHttpServer.skipFully(fallback, offset)
            return fallback
        } catch (ex: Throwable) {
            runCatching { fallback.close() }
            throw ex
        }
    }

    private fun defaultTitleFor(kind: CastMediaKind): String = when (kind) {
        CastMediaKind.PHOTO -> "Local Photo"
        CastMediaKind.VIDEO -> "Local Video"
        CastMediaKind.AUDIO -> "Local Audio"
    }

    private fun runOnMainAsync(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            block()
        } else {
            mainHandler.post(block)
        }
    }

    private fun <T> runOnMainBlocking(block: () -> T): T {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            return block()
        }
        val latch = CountDownLatch(1)
        var result: Result<T>? = null
        mainHandler.post {
            result = runCatching(block)
            latch.countDown()
        }
        val completed = latch.await(MAIN_THREAD_CALL_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        if (!completed) {
            throw IllegalStateException("Cast request timed out on the main thread.")
        }
        return checkNotNull(result).getOrThrow()
    }

    private data class LocalMediaMetadata(
        val displayName: String?,
        val sizeBytes: Long?,
        val rawMimeType: String?,
    )

    companion object {
        private const val POSITION_POLL_INTERVAL_MS = 1_000L
        private const val MAIN_THREAD_CALL_TIMEOUT_SECONDS = 3L
    }
}
