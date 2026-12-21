package com.auraplayer.app.data.artwork

import com.auraplayer.app.data.model.Track

data class TrackArtworkRequest(
    val trackUri: String,
    val albumArtUri: String?
)

fun Track.toArtworkRequest(): TrackArtworkRequest = TrackArtworkRequest(
    trackUri = uri,
    albumArtUri = albumArtUri
)
