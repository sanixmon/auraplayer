package com.auraplayer.app.data.artwork

import android.content.Context
import coil3.ImageLoader
import coil3.decode.DataSource
import coil3.decode.ImageSource
import coil3.fetch.FetchResult
import coil3.fetch.Fetcher
import coil3.fetch.SourceFetchResult
import coil3.key.Keyer
import coil3.request.Options
import com.auraplayer.app.platform.extractAndroidArtworkBytes
import okio.Buffer
import okio.FileSystem

class AndroidTrackArtworkKeyer : Keyer<TrackArtworkRequest> {
    override fun key(data: TrackArtworkRequest, options: Options): String {
        return "aura_art:${data.trackUri}|${data.albumArtUri.orEmpty()}"
    }
}

class AndroidTrackArtworkFetcher(
    private val context: Context,
    private val data: TrackArtworkRequest
) : Fetcher {

    override suspend fun fetch(): FetchResult? {
        val bytes = extractAndroidArtworkBytes(
            context = context,
            trackUri = data.trackUri,
            albumArtUri = data.albumArtUri
        ) ?: return null

        return SourceFetchResult(
            source = ImageSource(
                source = Buffer().write(bytes),
                fileSystem = FileSystem.SYSTEM
            ),
            mimeType = null,
            dataSource = DataSource.DISK
        )
    }

    class Factory(private val context: Context) : Fetcher.Factory<TrackArtworkRequest> {
        override fun create(
            data: TrackArtworkRequest,
            options: Options,
            imageLoader: ImageLoader
        ): Fetcher = AndroidTrackArtworkFetcher(context.applicationContext, data)
    }
}
