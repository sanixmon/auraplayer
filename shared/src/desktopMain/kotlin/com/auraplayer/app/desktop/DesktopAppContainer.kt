package com.auraplayer.app.desktop

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.auraplayer.app.data.backup.AuraBackupManager
import com.auraplayer.app.data.local.prefs.VisualizerPreferencesDataSource
import com.auraplayer.app.data.repository.MusicRepository
import com.auraplayer.app.data.repository.PlaylistRepository
import com.auraplayer.app.data.updater.AppUpdateManager
import com.auraplayer.app.di.AuraAppContainer
import com.auraplayer.app.playback.PlaybackController
import com.auraplayer.app.playback.VisualizerBus
import okio.Path.Companion.toPath

class DesktopAppContainer : AuraAppContainer {
    private val database: DesktopSqliteDatabase by lazy { DesktopSqliteDatabase() }

    private val preferencesDataStore by lazy {
        PreferenceDataStoreFactory.createWithPath(
            produceFile = { DesktopPaths.preferencesFile().absolutePath.toPath() }
        )
    }

    override val visualizerBus: VisualizerBus by lazy { VisualizerBus() }

    override val visualizerPreferences: VisualizerPreferencesDataSource by lazy {
        VisualizerPreferencesDataSource(preferencesDataStore)
    }

    override val musicRepository: MusicRepository by lazy {
        MusicRepository(
            trackStore = database,
            watchedFolderStore = database,
            scanner = DesktopAudioScanner()
        )
    }

    override val playlistRepository: PlaylistRepository by lazy {
        PlaylistRepository(playlistStore = database)
    }

    override val backupManager: AuraBackupManager by lazy {
        AuraBackupManager(
            fileIo = DesktopBackupFileIo(),
            trackStore = database,
            playlistStore = database,
            visualizerPreferences = visualizerPreferences
        )
    }

    override val playbackController: PlaybackController by lazy {
        DesktopPlaybackController(visualizerBus = visualizerBus)
    }

    override val appUpdateManager: AppUpdateManager by lazy {
        DesktopAppUpdateManager(onBeforeSelfRestart = ::close)
    }

    fun close() {
        playbackController.release()
        database.close()
    }
}
