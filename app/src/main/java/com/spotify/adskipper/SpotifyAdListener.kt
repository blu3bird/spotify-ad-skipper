package com.spotify.adskipper

import android.app.Notification
import android.content.ComponentName
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Background NotificationListenerService that monitors Spotify notifications
 * and triggers the ad skip sequence when advertisements are detected.
 *
 * This service passively listens for Spotify notifications, detects advertisements
 * by checking the notification title, and executes an asynchronous sequence to
 * force-stop and relaunch Spotify. Playback resumes naturally after relaunch.
 */
class SpotifyAdListener : NotificationListenerService() {
    private companion object {
        const val TAG = "SpotifyAdListener"
        const val SPOTIFY_PACKAGE = "com.spotify.music"
    }

    // Coroutine scope with SupervisorJob to prevent child failures from cancelling the scope
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    // Flag to prevent concurrent ad skip sequences
    private val isAdSkipInProgress = AtomicBoolean(false)

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        if (!AdSkipPreferences.isServiceEnabled(this)) return

        // Filter for Spotify notifications only (most efficient check first)
        if (sbn.packageName != SPOTIFY_PACKAGE) return

        // Extract notification
        val notification = sbn.notification ?: return

        // DEBUG: Log all notification details
        val title = notification.extras?.getCharSequence(Notification.EXTRA_TITLE)?.toString()
        val text = notification.extras?.getCharSequence(Notification.EXTRA_TEXT)?.toString()
        val ticker = notification.tickerText?.toString()
        Log.d(TAG, "Spotify notification - Title: '$title', Text: '$text', Ticker: '$ticker'")

        // Check if this is an advertisement
        if (isAdvertisement(notification)) {
            // Spotify can remote-control other devices if the ad is playing on a remote deviced there is nothing we can do about it
            if (spotifySession()?.playbackInfo?.playbackType == MediaController.PlaybackInfo.PLAYBACK_TYPE_REMOTE) return

            // Prevent concurrent ad skip sequences
            if (!isAdSkipInProgress.compareAndSet(false, true)) {
                Log.d(TAG, "Ad skip already in progress, skipping duplicate")
                return
            }

            Log.d(TAG, "Advertisement detected, executing skip sequence")

            // Execute ad skip sequence asynchronously (DO NOT block main thread)
            scope.launch {
                try {
                    executeAdSkipSequence(sbn.postTime)
                } finally {
                    isAdSkipInProgress.set(false)
                    Log.d(TAG, "Ad skip flag reset, ready for next ad")
                }
            }
        }
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        // Optional: Handle notification removal if needed in future
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        Log.d(TAG, "Notification listener connected")
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        Log.w(TAG, "Notification listener disconnected")
    }

    /**
     * Checks if a notification is an advertisement.
     *
     * Checks multiple fields to ensure no ads slip through:
     * - Ticker text (most reliable indicator)
     * - Title field
     * - Text/description field
     * - Sub-text field
     *
     * @param notification The notification to check
     * @return true if the notification is an advertisement, false otherwise
     */
    private fun isAdvertisement(notification: Notification): Boolean {
        val keyword = AdSkipPreferences.getKeyword(this)

        val extras = notification.extras ?: return false

        // Check ticker text (most reliable)
        val ticker = notification.tickerText?.toString()
        if (ticker?.contains(keyword, ignoreCase = true) == true) {
            return true
        }

        // Check title
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()
        if (title?.contains(keyword, ignoreCase = true) == true) {
            return true
        }

        // Check text/description
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()
        if (text?.contains(keyword, ignoreCase = true) == true) {
            return true
        }

        // Check sub-text
        val subText = extras.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString()
        if (subText?.contains(keyword, ignoreCase = true) == true) {
            return true
        }

        // Check info text
        val infoText = extras.getCharSequence(Notification.EXTRA_INFO_TEXT)?.toString()
        if (infoText?.contains(keyword, ignoreCase = true) == true) {
            return true
        }

        return false
    }

    private val sessionManager by lazy { getSystemService(MediaSessionManager::class.java) }
    private val listenerComponent by lazy { ComponentName(this, SpotifyAdListener::class.java) }

    private fun spotifySession(): MediaController? =
        try {
            sessionManager
                .getActiveSessions(listenerComponent)
                .firstOrNull { it.packageName == SPOTIFY_PACKAGE }
        } catch (e: SecurityException) {
            null
        }

    /** Polls cond; returns true if it became true before the timeout. */
    private suspend inline fun waitUntil(
        timeoutMs: Long,
        pollMs: Long = 50,
        crossinline cond: () -> Boolean,
    ): Boolean =
        withTimeoutOrNull(timeoutMs) {
            while (!cond()) delay(pollMs)
            true
        } ?: false

    /**
     * Executes the ad skip sequence. Must be executed asynchronously.
     */
    private suspend fun executeAdSkipSequence(notificationPostTime: Long) {
        // Step 1: Record current foreground app
        val foregroundTaskId =
            when (val result = ShizukuController.getForegroundTaskId()) {
                is Result.Success -> {
                    result.value
                }

                is Result.Error -> {
                    Log.w(TAG, "Could not capture foreground task, focus will not be restored", result.exception)
                    null
                }
            }

        // Step 2: After starting to play the ad Spotify will advance the queue to the next song
        // if we were to kill Spotify before that happens it would resume playing the ad, not the next song
        // 200 milliseconds is just an educated guess - I have no idea how long it actually takes Spotify to advance the queue...
        // but the notification is usally already 200ms old by the time we get to this step, so this is a noop in 9/10 skips
        delay(maxOf(0, 200 - System.currentTimeMillis() - notificationPostTime))

        // Step 3: Force stop Spotify
        when (val result = ShizukuController.forceStopSpotify()) {
            is Result.Error -> {
                Log.e(TAG, "Foce stopping Spotify failed", result.exception)
                return
            }

            is Result.Success -> {
                Log.d(TAG, "Spotify task forcefully stopped")
            }
        }

        // Step 4: Wait for Spotify to terminate
        waitUntil(timeoutMs = 2000) { spotifySession() == null }

        // Step 5: Relaunch Spotify
        when (val result = SpotifyController.relaunchSpotify(applicationContext)) {
            is Result.Error -> {
                Log.e(TAG, "Relaunch failed", result.exception)
                return
            }

            is Result.Success -> {
                Log.d(TAG, "Spotify relaunched")
            }
        }

        // Step 6: Restore previous foreground app
        if (foregroundTaskId != null) {
            when (val result = ShizukuController.restoreForegroundTask(foregroundTaskId)) {
                is Result.Error -> Log.w(TAG, "Could not restore previous foreground app", result.exception)
                is Result.Success -> Log.d(TAG, "Restored previous foreground app")
            }
        }

        // Step 7: Send play intent
        for (attempt in 1..10) {
            Log.d(TAG, "Sending play intent, try #$attempt...")
            val session = spotifySession()
            if (session != null) {
                session.transportControls.play()
            } else {
                SpotifyController.play(applicationContext)
            }

            val playing =
                waitUntil(timeoutMs = 1000) {
                    spotifySession()?.playbackState?.state == PlaybackState.STATE_PLAYING
                }
            if (playing) break
        }

        AdSkipStats.recordSkip(applicationContext)

        Log.d(TAG, "Ad skip sequence complete")
    }

    override fun onDestroy() {
        // Cancel all pending coroutines to prevent resource leaks
        scope.cancel()
        super.onDestroy()
        Log.d(TAG, "Service destroyed, coroutines cancelled")
    }
}
