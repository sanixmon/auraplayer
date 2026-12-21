package com.auraplayer.app.di

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import com.auraplayer.app.data.backup.AndroidBackupFileIo
import com.auraplayer.app.data.backup.AuraBackupManager
import com.auraplayer.app.data.local.db.AuraDatabase
import com.auraplayer.app.data.local.db.RoomPlaylistStoreAdapter
import com.auraplayer.app.data.local.db.RoomTrackStoreAdapter
import com.auraplayer.app.data.local.db.RoomWatchedFolderStoreAdapter
import com.auraplayer.app.data.local.prefs.VisualizerPreferencesDataSource
import com.auraplayer.app.data.repository.MusicRepository
import com.auraplayer.app.data.repository.PlaylistRepository
import com.auraplayer.app.data.scanner.AndroidLocalAudioScanner
import com.auraplayer.app.data.updater.AndroidAppUpdateManager
import com.auraplayer.app.data.updater.AppUpdateManager
import com.auraplayer.app.playback.AndroidPlaybackController
import com.auraplayer.app.playback.PlaybackController
import com.auraplayer.app.playback.VisualizerBus
import okio.Path.Companion.toPath
import java.io.File

class AppContainer(context: Context) : AuraAppContainer {
    private val appContext = context.applicationContext

    private val database: AuraDatabase by lazy {
        Room.databaseBuilder(
            appContext,
            AuraDatabase::class.java,
            "aura_player.db"
        ).fallbackToDestructiveMigration().build()
    }

    private val trackStore by lazy { RoomTrackStoreAdapter(database.trackDao()) }
    private val playlistStore by lazy { RoomPlaylistStoreAdapter(database.playlistDao()) }
    private val watchedFolderStore by lazy { RoomWatchedFolderStoreAdapter(database.watchedFolderDao()) }

    private val preferencesDataStore by lazy {
        PreferenceDataStoreFactory.createWithPath(
            produceFile = {
                File(appContext.filesDir, "datastore/aura_visualizer_prefs.preferences_pb")
                    .apply { parentFile?.mkdirs() }
                    .absolutePath
                    .toPath()
            }
        )
    }

    override val visualizerBus: VisualizerBus by lazy { VisualizerBus() }

    override val visualizerPreferences: VisualizerPreferencesDataSource by lazy {
        VisualizerPreferencesDataSource(preferencesDataStore)
    }

    override val musicRepository: MusicRepository by lazy {
        MusicRepository(
            trackStore = trackStore,
            watchedFolderStore = watchedFolderStore,
            scanner = AndroidLocalAudioScanner(appContext)
        )
    }

    override val playlistRepository: PlaylistRepository by lazy {
        PlaylistRepository(playlistStore = playlistStore)
    }

    override val backupManager: AuraBackupManager by lazy {
        AuraBackupManager(
            fileIo = AndroidBackupFileIo(appContext),
            trackStore = trackStore,
            playlistStore = playlistStore,
            visualizerPreferences = visualizerPreferences
        )
    }

    override val playbackController: PlaybackController by lazy {
        AndroidPlaybackController(appContext)
    }

    override val appUpdateManager: AppUpdateManager by lazy {
        AndroidAppUpdateManager(appContext)
    }
}
