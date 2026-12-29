package com.omniread.app.auto

import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaSession
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture

/**
 * Android Auto / Media3 MediaLibraryService (features #9/#21): exposes the OmniRead shelf as a browsable
 * media tree ("Дорога / За рулём"). Playback is backed by ExoPlayer; TTS chapters can be attached by the full flavor.
 */
class ReaderMediaService : MediaLibraryService() {
    private var player: ExoPlayer? = null
    private var librarySession: MediaLibrarySession? = null

    override fun onCreate() {
        super.onCreate()
        val exo = ExoPlayer.Builder(this).build()
        player = exo
        val callback =
            object : MediaLibrarySession.Callback {
                override fun onGetLibraryRoot(
                    session: MediaLibrarySession,
                    browser: MediaSession.ControllerInfo,
                    params: LibraryParams?,
                ): ListenableFuture<LibraryResult<MediaItem>> =
                    Futures.immediateFuture(
                        LibraryResult.ofItem(
                            MediaItem
                                .Builder()
                                .setMediaId(ROOT_ID)
                                .setMediaMetadata(
                                    MediaMetadata
                                        .Builder()
                                        .setTitle("OmniRead")
                                        .setIsBrowsable(true)
                                        .setIsPlayable(false)
                                        .build(),
                                ).build(),
                            params,
                        ),
                    )

                override fun onGetChildren(
                    session: MediaLibrarySession,
                    browser: MediaSession.ControllerInfo,
                    parentId: String,
                    page: Int,
                    pageSize: Int,
                    params: LibraryParams?,
                ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> {
                    val items = if (parentId == ROOT_ID) listOf(onegin()) else emptyList()
                    return Futures.immediateFuture(LibraryResult.ofItemList(items, params))
                }

                override fun onAddMediaItems(
                    mediaSession: MediaSession,
                    controller: MediaSession.ControllerInfo,
                    mediaItems: MutableList<MediaItem>,
                ): ListenableFuture<MutableList<MediaItem>> = Futures.immediateFuture(mediaItems)

                override fun onPlaybackResumption(
                    mediaSession: MediaSession,
                    controller: MediaSession.ControllerInfo,
                ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> =
                    Futures.immediateFuture(
                        MediaSession.MediaItemsWithStartPosition(listOf(onegin()), 0, 0L),
                    )
            }
        librarySession = MediaLibrarySession.Builder(this, exo, callback).setId("OmniReadLibrary").build()
    }

    private fun onegin(): MediaItem =
        MediaItem
            .Builder()
            .setMediaId("onegin")
            .setMediaMetadata(
                MediaMetadata
                    .Builder()
                    .setTitle("Евгений Онегин")
                    .setArtist("А. С. Пушкин")
                    .setIsBrowsable(false)
                    .setIsPlayable(true)
                    .build(),
            ).build()

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession? = librarySession

    override fun onDestroy() {
        librarySession?.release()
        player?.release()
        librarySession = null
        player = null
        super.onDestroy()
    }

    companion object {
        const val ROOT_ID = "omniread:root"
    }
}
