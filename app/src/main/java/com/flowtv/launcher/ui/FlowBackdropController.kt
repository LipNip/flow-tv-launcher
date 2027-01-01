package com.flowtv.launcher.ui

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.TextureView
import android.view.View
import android.widget.ImageView
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import com.flowtv.launcher.data.FlowChannel
import com.flowtv.launcher.data.FlowTvRepository
import com.flowtv.launcher.data.FlowVideo
import com.flowtv.launcher.data.PrefsStore
import com.flowtv.launcher.data.Strings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * Live Flow TV background streaming controller backed by a SINGLE Media3 ExoPlayer instance
 * (safe for Amlogic T972 Android 9 decoder limits on 2 GB RAM!).
 *
 * Key reliability guarantees on cold boot / wake from sleep:
 *  - Always remembers and restores the user's exact selected channel (`prefs.activeFlowSlug`).
 *  - Shows the saved channel's cached thumbnail immediately while Wi-Fi / MP4 buffers (no black frame).
 *  - Never silently replaces the user's channel with a random one on transient network errors.
 *  - Listens to ConnectivityManager.NetworkCallback + retries with capped backoff until Wi-Fi is up.
 *  - Recovers cleanly if ExoPlayer ended/idled/errored while the projector was asleep or backgrounded.
 */
class FlowBackdropController(
    private val context: Context,
    private val playerView: PlayerView,
    private val snapshotView: ImageView,
    private val repo: FlowTvRepository,
    private val prefs: PrefsStore,
    private val imageLoader: ImageLoader,
    private val scope: CoroutineScope,
    private val onStateChanged: (channelName: String, isPaused: Boolean, statusText: String?) -> Unit
) {
    private val handler = Handler(Looper.getMainLooper())
    private val connectivityManager =
        context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager

    private var player: ExoPlayer? = null
    private var channels: List<FlowChannel> = emptyList()
    private var currentPlaylist: List<FlowVideo> = emptyList()
    private var playlistIndex = 0
    private var userPaused = false
    private var consecutiveErrors = 0
    private var retryAttempt = 0
    private var activeChannelSlug: String = prefs.activeFlowSlug
    private var activeChannelName: String = repo.getCachedChannelName(activeChannelSlug)
    private var isResumed = false
    private var hasRenderedFrame = false
    private var waitingForNetworkOrRetry = false
    private var loadJob: Job? = null
    private var networkCallbackRegistered = false
    private var onFirstFrame: (() -> Unit)? = null
    private var onNetworkRestored: (() -> Unit)? = null

    private val retryRunnable = Runnable {
        if (!isResumed || userPaused) return@Runnable
        if (currentPlaylist.isEmpty() || !hasRenderedFrame) {
            startLoadForActiveChannel(showErrorToast = false)
        }
    }

    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            handler.post {
                onNetworkRestored?.invoke()
                if (!isResumed || userPaused) return@post
                if (waitingForNetworkOrRetry || currentPlaylist.isEmpty() || !hasRenderedFrame) {
                    retryAttempt = 0
                    consecutiveErrors = 0
                    handler.removeCallbacks(retryRunnable)
                    startLoadForActiveChannel(showErrorToast = false)
                }
            }
        }
    }

    fun onRenderedFirstFrameCallback(cb: () -> Unit) {
        onFirstFrame = cb
    }

    fun onNetworkRestoredCallback(cb: () -> Unit) {
        onNetworkRestored = cb
    }

    fun getActiveSlug(): String = activeChannelSlug
    fun getActiveName(): String = activeChannelName
    fun isPaused(): Boolean = userPaused
    fun getChannels(): List<FlowChannel> = channels

    fun start() {
        isResumed = true
        registerNetworkCallback()
        val exo = ensurePlayer()

        // Always sync to the persisted channel when starting fresh
        if (currentPlaylist.isEmpty()) {
            activeChannelSlug = prefs.activeFlowSlug
            activeChannelName = repo.getCachedChannelName(activeChannelSlug)
            showSavedChannelPosterIfNeeded()
            onStateChanged(activeChannelName, userPaused, null)
            startLoadForActiveChannel(showErrorToast = false)
            return
        }

        // Recover cleanly if ExoPlayer went idle, ended, or hit an error while sleeping / backgrounded
        if (!userPaused) {
            val state = exo.playbackState
            if (exo.playerError != null || state == Player.STATE_IDLE || state == Player.STATE_ENDED) {
                playVideo(currentPlaylist[playlistIndex.coerceIn(currentPlaylist.indices)])
            } else {
                exo.playWhenReady = true
            }
        }
    }

    fun pause() {
        isResumed = false
        handler.removeCallbacks(retryRunnable)
        player?.playWhenReady = false
    }

    fun release() {
        isResumed = false
        handler.removeCallbacks(retryRunnable)
        loadJob?.cancel()
        unregisterNetworkCallback()
        player?.release()
        player = null
        playerView.player = null
    }

    fun selectChannel(slug: String) {
        activeChannelSlug = slug
        prefs.activeFlowSlug = slug
        prefs.markFlowSlugSeen(slug)
        prefs.flowShuffleAll = false
        retryAttempt = 0
        consecutiveErrors = 0
        hasRenderedFrame = false
        handler.removeCallbacks(retryRunnable)
        showSavedChannelPosterIfNeeded()
        startLoadForActiveChannel(showErrorToast = true)
    }

    fun enableShuffleAll() {
        prefs.flowShuffleAll = true
        retryAttempt = 0
        consecutiveErrors = 0
        handler.removeCallbacks(retryRunnable)
        loadJob?.cancel()
        loadJob = scope.launch {
            if (channels.isEmpty()) channels = repo.getChannels()
            val pick = channels.randomOrNull() ?: run {
                scheduleRetry()
                return@launch
            }
            activeChannelSlug = pick.slug
            loadChannel(pick.slug, showErrorToast = true)
        }
    }

    fun togglePause() {
        userPaused = !userPaused
        player?.playWhenReady = !userPaused && isResumed
        onStateChanged(activeChannelName, userPaused, if (userPaused) Strings.flowPaused else null)
    }

    fun nextVideo() {
        retryAttempt = 0
        consecutiveErrors = 0
        handler.removeCallbacks(retryRunnable)
        if (prefs.flowShuffleAll && channels.isNotEmpty()) {
            val other = channels.filter { it.slug != activeChannelSlug }.randomOrNull() ?: channels.random()
            activeChannelSlug = other.slug
            startLoadForActiveChannel(showErrorToast = true)
            return
        }
        if (currentPlaylist.isEmpty()) {
            startLoadForActiveChannel(showErrorToast = true)
            return
        }
        playlistIndex = (playlistIndex + 1) % currentPlaylist.size
        playVideo(currentPlaylist[playlistIndex])
    }

    suspend fun refreshChannels(): List<FlowChannel> {
        val loaded = repo.getChannels(forceRefresh = true)
        if (loaded.isNotEmpty()) channels = loaded
        return channels
    }

    private fun startLoadForActiveChannel(showErrorToast: Boolean) {
        loadJob?.cancel()
        loadJob = scope.launch {
            val fetched = repo.getChannels()
            if (fetched.isNotEmpty()) {
                channels = fetched
                // Only fall back if the saved slug genuinely no longer exists on a live channel list
                if (channels.none { it.slug == activeChannelSlug }) {
                    activeChannelSlug = channels.first().slug
                    prefs.activeFlowSlug = activeChannelSlug
                }
            }
            showSavedChannelPosterIfNeeded()
            loadChannel(activeChannelSlug, showErrorToast = showErrorToast)
        }
    }

    private suspend fun loadChannel(slug: String, showErrorToast: Boolean) {
        activeChannelName = repo.getCachedChannelName(slug)
        onStateChanged(activeChannelName, userPaused, null)

        val list = repo.getChannelVideos(slug, activeChannelName)
        if (list.isEmpty()) {
            waitingForNetworkOrRetry = true
            consecutiveErrors++
            showSavedChannelPosterIfNeeded()
            if (showErrorToast || retryAttempt == 1) {
                onStateChanged(activeChannelName, userPaused, Strings.flowNoNet)
            }
            scheduleRetry()
            return
        }

        waitingForNetworkOrRetry = false
        consecutiveErrors = 0
        retryAttempt = 0
        handler.removeCallbacks(retryRunnable)
        currentPlaylist = list.shuffled()
        playlistIndex = 0
        prefs.markFlowSlugSeen(slug)
        playVideo(currentPlaylist[0])
    }

    private fun scheduleRetry() {
        if (!isResumed || userPaused) return
        val delaysMs = longArrayOf(2_000L, 3_000L, 5_000L, 8_000L, 12_000L, 15_000L)
        val delay = delaysMs[retryAttempt.coerceAtMost(delaysMs.lastIndex)]
        retryAttempt++
        handler.removeCallbacks(retryRunnable)
        handler.postDelayed(retryRunnable, delay)
    }

    private fun showSavedChannelPosterIfNeeded() {
        if (hasRenderedFrame && snapshotView.visibility != View.VISIBLE) return
        val cachedThumb = channels.firstOrNull { it.slug == activeChannelSlug }?.thumbnailUrl
            ?: repo.getCachedChannelThumb(activeChannelSlug)
        if (!cachedThumb.isNullOrBlank()) {
            snapshotView.visibility = View.VISIBLE
            snapshotView.alpha = 1f
            imageLoader.loadInto(cachedThumb, snapshotView, 1280)
        }
    }

    private fun playVideo(video: FlowVideo) {
        captureSnapshotForCrossfade()
        activeChannelName = video.channelName
        onStateChanged(activeChannelName, userPaused, null)

        // Show crisp poster immediately during stream buffer so there is never a black frame
        if (snapshotView.drawable == null && !video.posterUrl.isNullOrBlank()) {
            snapshotView.visibility = View.VISIBLE
            snapshotView.alpha = 1f
            imageLoader.loadInto(video.posterUrl, snapshotView, 1280)
        } else if (snapshotView.drawable == null) {
            showSavedChannelPosterIfNeeded()
        }

        val exo = ensurePlayer()
        val item = MediaItem.fromUri(video.url)
        exo.setMediaItem(item)
        exo.volume = 0f // ambient wallpaper — always silent
        exo.prepare()
        exo.playWhenReady = !userPaused && isResumed
    }

    private fun captureSnapshotForCrossfade() {
        if (!hasRenderedFrame) return
        val tv = playerView.videoSurfaceView as? TextureView
        val snap = runCatching { tv?.getBitmap(640, 360) }.getOrNull()
        if (snap != null) {
            snapshotView.setImageBitmap(snap)
            snapshotView.alpha = 1f
            snapshotView.visibility = View.VISIBLE
        }
    }

    private fun revealVideo() {
        if (snapshotView.visibility == View.VISIBLE) {
            snapshotView.animate().cancel()
            snapshotView.animate()
                .alpha(0f)
                .setDuration(680L)
                .withEndAction {
                    snapshotView.visibility = View.GONE
                    snapshotView.setImageDrawable(null)
                }
                .start()
        }
    }

    private fun registerNetworkCallback() {
        val cm = connectivityManager ?: return
        if (networkCallbackRegistered) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            runCatching {
                cm.registerDefaultNetworkCallback(networkCallback)
                networkCallbackRegistered = true
            }
        }
    }

    private fun unregisterNetworkCallback() {
        val cm = connectivityManager ?: return
        if (!networkCallbackRegistered) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            runCatching {
                cm.unregisterNetworkCallback(networkCallback)
            }
        }
        networkCallbackRegistered = false
    }

    private fun ensurePlayer(): ExoPlayer {
        player?.let { return it }

        // Tuned compact buffers for 2 GB RAM Android 7.0+ TVs/projectors
        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                /* minBufferMs */ 2500,
                /* maxBufferMs */ 10000,
                /* bufferForPlaybackMs */ 800,
                /* bufferForPlaybackAfterRebufferMs */ 1500
            )
            .build()

        val exo = ExoPlayer.Builder(context)
            .setLoadControl(loadControl)
            .build().apply {
                volume = 0f
                repeatMode = Player.REPEAT_MODE_OFF
                addListener(object : Player.Listener {
                    override fun onRenderedFirstFrame() {
                        hasRenderedFrame = true
                        waitingForNetworkOrRetry = false
                        consecutiveErrors = 0
                        retryAttempt = 0
                        handler.removeCallbacks(retryRunnable)
                        revealVideo()
                        onFirstFrame?.invoke()
                    }

                    override fun onVideoSizeChanged(videoSize: VideoSize) {
                        // Gently zoom slightly on ultra-wide 2.39:1 Veo clips so no thick black bars appear
                        val ratio = if (videoSize.height > 0) videoSize.width.toFloat() / videoSize.height else 1.78f
                        val scale = if (ratio > 1.95f) 1.24f else 1.06f
                        playerView.scaleX = scale
                        playerView.scaleY = scale
                    }

                    override fun onPlaybackStateChanged(state: Int) {
                        if (state == Player.STATE_ENDED) {
                            nextVideo()
                        }
                    }

                    override fun onPlayerError(error: PlaybackException) {
                        consecutiveErrors++
                        waitingForNetworkOrRetry = true
                        if (consecutiveErrors < 5 && currentPlaylist.size > 1) {
                            nextVideo()
                        } else {
                            showSavedChannelPosterIfNeeded()
                            onStateChanged(activeChannelName, userPaused, Strings.flowErr)
                            scheduleRetry()
                        }
                    }
                })
            }

        playerView.player = exo
        player = exo
        return exo
    }
}
