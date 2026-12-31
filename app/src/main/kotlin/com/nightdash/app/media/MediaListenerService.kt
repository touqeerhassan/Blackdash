package com.nightdash.app.media

import android.service.notification.NotificationListenerService

/**
 * Lightweight NotificationListenerService required by Android to read active
 * MediaSessions from Bluetooth, Spotify, VLC, YouTube Music, or CarPlay apps.
 */
class MediaListenerService : NotificationListenerService()
