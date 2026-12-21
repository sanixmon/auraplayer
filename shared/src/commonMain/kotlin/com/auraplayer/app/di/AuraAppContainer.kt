package com.auraplayer.app.di

import com.auraplayer.app.data.backup.AuraBackupManager
import com.auraplayer.app.data.local.prefs.VisualizerPreferencesDataSource
import com.auraplayer.app.data.repository.MusicRepository
import com.auraplayer.app.data.repository.PlaylistRepository
import com.auraplayer.app.data.updater.AppUpdateManager
import com.auraplayer.app.playback.PlaybackController
import com.auraplayer.app.playback.VisualizerBus

interface AuraAppContainer {
    val visualizerBus: VisualizerBus
    val visualizerPreferences: VisualizerPreferencesDataSource
    val musicRepository: MusicRepository
    val playlistRepository: PlaylistRepository
    val backupManager: AuraBackupManager
    val playbackController: PlaybackController
    val appUpdateManager: AppUpdateManager
}
