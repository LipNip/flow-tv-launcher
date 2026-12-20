package com.flowtv.launcher.ui

import android.content.Context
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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * Live Flow TV background streaming controller backed by a SINGLE Media3 ExoPlayer instance
 * (safe for Amlogic T972 Android 9 decoder limits on 2 GB RAM!).
 *
 * Uses a snapshot crossfade layer (`snapshotView`) so switching clips or channels
 * fades silk-smoothly with zero black flash and zero double-decoder memory pressure.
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
    private var player: ExoPlayer? = null
    private var channels: List<FlowChannel> = emptyList()
    private var currentPlaylist: List<FlowVideo> = emptyList()
    private var playlistIndex = 0
    private var userPaused = false
    private var consecutiveErrors = 0
    private var activeChannelSlug: String = prefs.activeFlowSlug
    private var activeChannelName: String = repo.getCachedChannelName(activeChannelSlug)
    private var isResumed = false
    private var onFirstFrame: (() -> Unit)? = null

    fun onRenderedFirstFrameCallback(cb: () -> Unit) {
        onFirstFrame = cb
    }

    fun getActiveSlug(): String = activeChannelSlug
    fun getActiveName(): String = activeChannelName
    fun isPaused(): Boolean = userPaused
    fun getChannels(): List<FlowChannel> = channels

    fun start() {
        isResumed = true
        ensurePlayer()
        if (currentPlaylist.isEmpty()) {
            scope.launch {
                onStateChanged(activeChannelName, userPaused, null)
                channels = repo.getChannels()
                if (channels.isNotEmpty() && channels.none { it.slug == activeChannelSlug }) {
                    activeChannelSlug = channels.first().slug
                    prefs.activeFlowSlug = activeChannelSlug
                }
                loadChannel(activeChannelSlug, autoAdvanceOnShuffle = false)
            }
        } else if (!userPaused) {
            player?.playWhenReady = true
        }
    }

    fun pause() {
        isResumed = false
        player?.playWhenReady = false
    }

    fun release() {
        isResumed = false
        player?.release()
        player = null
        playerView.player = null
    }

    fun selectChannel(slug: String) {
        activeChannelSlug = slug
        prefs.activeFlowSlug = slug
        prefs.markFlowSlugSeen(slug)
        prefs.flowShuffleAll = false
        scope.launch {
            loadChannel(slug, autoAdvanceOnShuffle = false)
        }
    }

    fun enableShuffleAll() {
        prefs.flowShuffleAll = true
        scope.launch {
            if (channels.isEmpty()) channels = repo.getChannels()
            val pick = channels.randomOrNull() ?: return@launch
            activeChannelSlug = pick.slug
            loadChannel(pick.slug, autoAdvanceOnShuffle = true)
        }
    }

    fun togglePause() {
        userPaused = !userPaused
        player?.playWhenReady = !userPaused && isResumed
        onStateChanged(activeChannelName, userPaused, if (userPaused) "Flow TV на паузі" else null)
    }

    fun nextVideo() {
        if (prefs.flowShuffleAll && channels.isNotEmpty()) {
            val other = channels.filter { it.slug != activeChannelSlug }.randomOrNull() ?: channels.random()
            activeChannelSlug = other.slug
            scope.launch { loadChannel(other.slug, autoAdvanceOnShuffle = true) }
            return
        }
        if (currentPlaylist.isEmpty()) {
            scope.launch { loadChannel(activeChannelSlug, autoAdvanceOnShuffle = false) }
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

    private suspend fun loadChannel(slug: String, autoAdvanceOnShuffle: Boolean) {
        activeChannelName = repo.getCachedChannelName(slug)
        onStateChanged(activeChannelName, userPaused, null)
        val list = repo.getChannelVideos(slug, activeChannelName)
        if (list.isEmpty()) {
            consecutiveErrors++
            if (consecutiveErrors <= 3 && channels.isNotEmpty()) {
                val fallback = channels.filter { it.slug != slug }.randomOrNull()
                if (fallback != null && !autoAdvanceOnShuffle) {
                    activeChannelSlug = fallback.slug
                    loadChannel(fallback.slug, autoAdvanceOnShuffle = true)
                    return
                }
            }
            onStateChanged(activeChannelName, userPaused, "Немає мережі · Flow TV")
            return
        }
        consecutiveErrors = 0
        currentPlaylist = list.shuffled()
        playlistIndex = 0
        prefs.markFlowSlugSeen(slug)
        playVideo(currentPlaylist[0])
    }

    private fun playVideo(video: FlowVideo) {
        captureSnapshotForCrossfade()
        activeChannelName = video.channelName
        onStateChanged(activeChannelName, userPaused, null)

        // Pre-show crisp poster during stream buffer if available
        if (snapshotView.drawable == null && !video.posterUrl.isNullOrBlank()) {
            snapshotView.visibility = View.VISIBLE
            snapshotView.alpha = 1f
            imageLoader.loadInto(video.posterUrl, snapshotView, 1280)
        }

        val exo = ensurePlayer()
        val item = MediaItem.fromUri(video.url)
        exo.setMediaItem(item)
        exo.volume = 0f // ambient wallpaper — always silent
        exo.prepare()
        exo.playWhenReady = !userPaused && isResumed
    }

    private fun captureSnapshotForCrossfade() {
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

    private fun ensurePlayer(): ExoPlayer {
        player?.let { return it }

        // Tuned compact buffers for 2 GB RAM Android 9 projector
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
                        consecutiveErrors = 0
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
                        if (consecutiveErrors < 5) {
                            nextVideo()
                        } else {
                            onStateChanged(activeChannelName, userPaused, "Помилка стріму Flow TV")
                        }
                    }
                })
            }

        playerView.player = exo
        player = exo
        return exo
    }
}
