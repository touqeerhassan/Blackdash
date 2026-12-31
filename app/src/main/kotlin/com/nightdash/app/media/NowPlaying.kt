package com.nightdash.app.media

import android.content.ComponentName
import android.content.Context
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.view.KeyEvent

/**
 * Tracks active media session via NotificationListener access and exposes
 * previous / play-pause / next transport controls with media-key fallback
 * for vendor radio or Bluetooth apps that do not publish a MediaSession.
 */
class NowPlaying(
    private val context: Context,
    private val onStateChanged: (State) -> Unit
) {
    data class State(
        val title: String,
        val subtitle: String,
        val isPlaying: Boolean,
        val progress: Float, // 0..1
        val hasSession: Boolean
    ) {
        companion object {
            val EMPTY = State(
                title = "Nothing playing",
                subtitle = "Bluetooth or media app",
                isPlaying = false,
                progress = 0f,
                hasSession = false
            )
        }
    }

    private val handler = Handler(Looper.getMainLooper())
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private val sessionManager = context.getSystemService(Context.MEDIA_SESSION_SERVICE) as? MediaSessionManager
    private val listenerComponent = ComponentName(context, MediaListenerService::class.java)

    private var activeController: MediaController? = null
    private var listening = false
    private var lastDurationMs = 0L

    private val sessionsListener = MediaSessionManager.OnActiveSessionsChangedListener { controllers ->
        bindController(controllers?.firstOrNull())
    }

    private val controllerCallback = object : MediaController.Callback() {
        override fun onMetadataChanged(metadata: MediaMetadata?) = pushState()
        override fun onPlaybackStateChanged(state: PlaybackState?) = pushState()
        override fun onSessionDestroyed() {
            activeController = null
            pushState()
        }
    }

    private val progressTick = object : Runnable {
        override fun run() {
            val c = activeController
            val playing = c?.playbackState?.state == PlaybackState.STATE_PLAYING
            if (listening && playing && lastDurationMs > 0L) {
                pushState()
                handler.postDelayed(this, 1_000L)
            }
        }
    }

    fun hasNotificationAccess(): Boolean {
        val flat = Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners")
            ?: return false
        return flat.contains(listenerComponent.flattenToString()) || flat.contains(context.packageName)
    }

    fun start() {
        if (listening) return
        listening = true
        if (!hasNotificationAccess() || sessionManager == null) {
            onStateChanged(State.EMPTY)
            return
        }
        try {
            sessionManager.addOnActiveSessionsChangedListener(sessionsListener, listenerComponent, handler)
            val current = sessionManager.getActiveSessions(listenerComponent)
            bindController(current.firstOrNull())
        } catch (_: SecurityException) {
            onStateChanged(State.EMPTY)
        } catch (_: Exception) {
            onStateChanged(State.EMPTY)
        }
    }

    fun stop() {
        listening = false
        handler.removeCallbacks(progressTick)
        activeController?.unregisterCallback(controllerCallback)
        activeController = null
        try {
            sessionManager?.removeOnActiveSessionsChangedListener(sessionsListener)
        } catch (_: Exception) {
        }
    }

    fun togglePlayPause() {
        val c = activeController
        if (c != null) {
            val playing = c.playbackState?.state == PlaybackState.STATE_PLAYING
            if (playing) c.transportControls.pause() else c.transportControls.play()
        } else {
            dispatchMediaKey(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
        }
    }

    fun skipPrevious() {
        val c = activeController
        if (c != null) {
            c.transportControls.skipToPrevious()
        } else {
            dispatchMediaKey(KeyEvent.KEYCODE_MEDIA_PREVIOUS)
        }
    }

    fun skipNext() {
        val c = activeController
        if (c != null) {
            c.transportControls.skipToNext()
        } else {
            dispatchMediaKey(KeyEvent.KEYCODE_MEDIA_NEXT)
        }
    }

    private fun bindController(next: MediaController?) {
        if (activeController?.sessionToken == next?.sessionToken) {
            pushState()
            return
        }
        activeController?.unregisterCallback(controllerCallback)
        activeController = next
        activeController?.registerCallback(controllerCallback, handler)
        pushState()
    }

    private fun pushState() {
        val c = activeController
        if (c == null) {
            lastDurationMs = 0L
            handler.removeCallbacks(progressTick)
            onStateChanged(State.EMPTY)
            return
        }
        val meta = c.metadata
        val title = meta?.getString(MediaMetadata.METADATA_KEY_TITLE)
            ?.ifBlank { null }
            ?: "Playing"
        val artist = meta?.getString(MediaMetadata.METADATA_KEY_ARTIST)
            ?.ifBlank { null }
            ?: c.packageName.substringAfterLast('.')
        val state = c.playbackState
        val isPlaying = state?.state == PlaybackState.STATE_PLAYING
        val duration = meta?.getLong(MediaMetadata.METADATA_KEY_DURATION) ?: 0L
        lastDurationMs = duration
        val pos = if (state != null && duration > 0L) {
            val elapsed = if (isPlaying) {
                ((SystemClock.elapsedRealtime() - state.lastPositionUpdateTime) * state.playbackSpeed).toLong()
            } else {
                0L
            }
            ((state.position + elapsed).toFloat() / duration.toFloat()).coerceIn(0f, 1f)
        } else {
            0f
        }
        onStateChanged(State(title, artist, isPlaying, pos, hasSession = true))
        handler.removeCallbacks(progressTick)
        if (listening && isPlaying && duration > 0L) {
            handler.postDelayed(progressTick, 1_000L)
        }
    }

    private fun dispatchMediaKey(keyCode: Int) {
        val am = audioManager ?: return
        val now = SystemClock.uptimeMillis()
        try {
            am.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, keyCode, 0))
            am.dispatchMediaKeyEvent(KeyEvent(now, now + 10, KeyEvent.ACTION_UP, keyCode, 0))
        } catch (_: Exception) {
        }
    }
}
