package com.omniread.app.auto

import android.net.Uri
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaSession
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.SettableFuture
import com.omniread.reader.BookParser
import java.io.File
import java.util.Locale
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Android Auto / Media3 MediaLibraryService (features #9/#21): exposes the OmniRead book and its chapters.
 * Chapters are synthesized to WAV with the on-device Android TextToSpeech engine on demand and played by ExoPlayer
 * (TTS chapters for the "За рулём" mode).
 */
class ReaderMediaService : MediaLibraryService() {
    private var player: ExoPlayer? = null
    private var librarySession: MediaLibrarySession? = null
    private var chapterTitles: List<String> = emptyList()
    private var chapterTexts: List<String> = emptyList()
    private var tts: TextToSpeech? = null
    private val ttsReady = CountDownLatch(1)

    override fun onCreate() {
        super.onCreate()
        runCatching {
            val bytes = assets.open("books/onegin.fb2").use { it.readBytes() }
            val doc = BookParser.parse("onegin.fb2", bytes)
            chapterTitles = doc.chapters.map { it.title.ifBlank { "Глава" } }
            chapterTexts = doc.chapters.map { it.text }
        }
        tts =
            TextToSpeech(this) { status ->
                if (status == TextToSpeech.SUCCESS) {
                    tts?.language = Locale("ru", "RU")
                    ttsReady.countDown()
                }
            }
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
                    val items =
                        when (parentId) {
                            ROOT_ID -> listOf(onegin())
                            BOOK_ID ->
                                chapterTitles.mapIndexed { i, title ->
                                    MediaItem
                                        .Builder()
                                        .setMediaId("chapter:$i")
                                        .setUri(Uri.parse("omniread://tts/chapter/$i"))
                                        .setMediaMetadata(
                                            MediaMetadata
                                                .Builder()
                                                .setTitle((i + 1).toString() + ". " + title)
                                                .setArtist("Евгений Онегин")
                                                .setIsBrowsable(false)
                                                .setIsPlayable(true)
                                                .build(),
                                        ).build()
                                }
                            else -> emptyList()
                        }
                    return Futures.immediateFuture(LibraryResult.ofItemList(items, params))
                }

                override fun onAddMediaItems(
                    mediaSession: MediaSession,
                    controller: MediaSession.ControllerInfo,
                    mediaItems: MutableList<MediaItem>,
                ): ListenableFuture<MutableList<MediaItem>> {
                    val future = SettableFuture.create<MutableList<MediaItem>>()
                    Thread {
                        val resolved = ArrayList<MediaItem>()
                        for (item in mediaItems) {
                            val id = item.mediaId
                            val idx = if (id.startsWith("chapter:")) id.removePrefix("chapter:").toIntOrNull() else null
                            val text = idx?.let { chapterTexts.getOrNull(it) }
                            if (idx != null && text != null) {
                                val wav = File(cacheDir, "tts/chapter_$idx.wav")
                                if (synthesizeToWav(text, wav)) {
                                    resolved +=
                                        item
                                            .buildUpon()
                                            .setUri(Uri.fromFile(wav))
                                            .setMediaMetadata(
                                                (
                                                    item.mediaMetadata
                                                        .buildUpon()
                                                        .setIsPlayable(true)
                                                        .build()
                                                ),
                                            ).build()
                                    continue
                                }
                            }
                            resolved += item
                        }
                        future.set(resolved)
                    }.start()
                    return future
                }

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

    /** Synthesizes chapter text with Android system TTS into a cached WAV file (≤ 30 s wait). */
    private fun synthesizeToWav(
        text: String,
        out: File,
    ): Boolean {
        if (out.isFile && out.length() > 44L) return true
        val engine = tts ?: return false
        if (!runCatching { ttsReady.await(5, TimeUnit.SECONDS) }.getOrDefault(false)) return false
        out.parentFile?.mkdirs()
        val latch = CountDownLatch(1)
        val ok = AtomicBoolean(false)
        engine.setOnUtteranceProgressListener(
            object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) = Unit

                override fun onDone(utteranceId: String?) {
                    ok.set(true)
                    latch.countDown()
                }

                @Deprecated("Deprecated in Java")
                override fun onError(utteranceId: String?) {
                    latch.countDown()
                }

                override fun onError(
                    utteranceId: String?,
                    errorCode: Int,
                ) {
                    latch.countDown()
                }
            },
        )
        val cleaned = text.replace(Regex("\\s+"), " ").trim().take(3800)
        if (cleaned.isEmpty()) return false
        val params = Bundle().apply { putString(TextToSpeech.Engine.KEY_PARAM_UTTERANCE_ID, out.name) }
        val rc = runCatching { engine.synthesizeToFile(cleaned, params, out, out.name) }.getOrDefault(TextToSpeech.ERROR)
        if (rc != TextToSpeech.SUCCESS) return false
        runCatching { latch.await(30, TimeUnit.SECONDS) }
        return ok.get() && out.isFile && out.length() > 44L
    }

    private fun onegin(): MediaItem =
        MediaItem
            .Builder()
            .setMediaId(BOOK_ID)
            .setMediaMetadata(
                MediaMetadata
                    .Builder()
                    .setTitle("Евгений Онегин")
                    .setArtist("А. С. Пушкин")
                    .setIsBrowsable(true)
                    .setIsPlayable(false)
                    .build(),
            ).build()

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession? = librarySession

    override fun onDestroy() {
        librarySession?.release()
        player?.release()
        runCatching { tts?.shutdown() }
        tts = null
        librarySession = null
        player = null
        super.onDestroy()
    }

    companion object {
        const val ROOT_ID = "omniread:root"
        const val BOOK_ID = "omniread:book:onegin"
    }
}
