package com.nightdash.app.apps

/**
 * Represents one launchable app entry (or the built-in Launcher Settings tile).
 */
data class AppItem(
    val packageName: String,
    val activityName: String,
    val label: String,
    val versionKey: String,
    val isBuiltInSettings: Boolean = false
)
