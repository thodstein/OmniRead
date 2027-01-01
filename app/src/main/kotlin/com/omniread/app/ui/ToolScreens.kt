package com.omniread.app.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.webkit.WebView
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.fragment.app.FragmentActivity
import com.omniread.ai.AssistantService
import com.omniread.ai.PromptBuilder
import com.omniread.ai.SpoilerGuard
import com.omniread.app.nativebridge.NativeBridge
import com.omniread.app.nativebridge.NativeVecBridge
import com.omniread.app.nativebridge.NativeVecIndex
import com.omniread.app.reader.BookRepository
import com.omniread.app.reader.HiddenShelfDb
import com.omniread.app.ui.theme.EditorialSpace
import com.omniread.app.ui.theme.EditorialType
import com.omniread.app.ui.theme.LocalEInkMode
import com.omniread.app.ui.theme.LocalEditorialPalette
import com.omniread.auth.Crypto
import com.omniread.auth.PairingPayload
import com.omniread.auth.RecoveryKey
import com.omniread.catalog.InpxIndex
import com.omniread.catalog.InpxRecord
import com.omniread.catalog.LegadoRuleEngine
import com.omniread.catalog.LegadoSearchResult
import com.omniread.catalog.LegadoSourceParser
import com.omniread.catalog.OpdsParser
import com.omniread.database.AnkiExporter
import com.omniread.database.BackupBook
import com.omniread.database.BackupNote
import com.omniread.database.BackupProgress
import com.omniread.database.BackupReader
import com.omniread.database.BackupSnapshot
import com.omniread.database.BackupWriter
import com.omniread.database.FlashCard
import com.omniread.database.ObsidianExporter
import com.omniread.hidden.HiddenBook
import com.omniread.quote.CardThemes
import com.omniread.quote.QuoteCardRequest
import com.omniread.quote.QuoteCardStudio
import com.omniread.reader.BookParser
import com.omniread.reader.BookWriter
import com.omniread.search.HashingEmbedder
import com.omniread.search.HybridSearch
import com.omniread.search.LexicalIndex
import com.omniread.search.VectorIndex
import com.omniread.stt.AudioToBookExporter
import com.omniread.stt.TranscriptSegment
import com.omniread.stt.VoiceCommandMatcher
import com.omniread.translate.DictionaryEntry
import com.omniread.translate.DictionaryStore
import com.omniread.translate.DictionaryTranslator
import com.omniread.translate.HttpPost
import com.omniread.translate.HttpResponse
import com.omniread.translate.LibreTranslateClient
import com.omniread.translate.TranslationRequest
import com.omniread.translate.VocabBuilder
import com.omniread.tts.AudioExport
import com.omniread.tts.DialogueParser
import com.omniread.tts.TtsRuleEngine
import com.omniread.tts.TtsRules
import com.omniread.tts.VoiceCatalog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

private val tools =
    listOf(
        "search" to "Поиск",
        "dict" to "Словарь",
        "assistant" to "Ассистент",
        "quotes" to "Цитаты",
        "export" to "Экспорт",
        "omniid" to "OmniID",
        "catalog" to "Каталог",
        "hidden" to "Скрытая полка",
        "voice" to "Речь (TTS)",
        "stt" to "STT и команды",
        "translate" to "Перевод",
    )

@Composable
fun ToolsScreen(repo: BookRepository) {
    val p = LocalEditorialPalette.current
    var tool by rememberSaveable { mutableStateOf("search") }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Column(Modifier.fillMaxWidth().padding(horizontal = EditorialSpace.page, vertical = EditorialSpace.gutter)) {
            Text("ИНСТРУМЕНТЫ · ЯДРА API", style = EditorialType.label, color = p.accent)
            Spacer(Modifier.height(4.dp))
            Text("Инструменты", style = EditorialType.display, color = p.ink, modifier = Modifier.semantics { heading() })
            Spacer(Modifier.height(6.dp))
            Text(
                "Поиск, словарь, ассистент, Quote Cards, экспорт, OmniID и каталог — на реальных Kotlin/JVM-ядрах OmniRead.",
                style = EditorialType.body.copy(fontSize = 15.sp),
                color = p.inkSoft,
            )
        }
        HorizontalDivider(thickness = 1.dp, color = p.rule)
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = EditorialSpace.page, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            tools.forEach { (id, label) ->
                FilterChip(selected = tool == id, onClick = { tool = id }, label = { Text(label, style = EditorialType.caption) })
            }
        }
        HorizontalDivider(thickness = 1.dp, color = p.rule)
        Box(Modifier.fillMaxWidth().padding(horizontal = EditorialSpace.page, vertical = 14.dp)) {
            when (tool) {
                "search" -> SearchPanel(repo)
                "dict" -> DictionaryPanel(repo)
                "assistant" -> AssistantPanel(repo)
                "quotes" -> QuotesPanel(repo)
                "export" -> ExportPanel(repo)
                "omniid" -> OmniIdPanel()
                "catalog" -> CatalogPanel(repo)
                "hidden" -> HiddenShelfPanel()
                "voice" -> VoicePanel(repo)
                "stt" -> SttPanel()
                "translate" -> TranslatePanel()
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun MonoBox(text: String) {
    val p = LocalEditorialPalette.current
    val eink = LocalEInkMode.current
    Text(
        text,
        style = EditorialType.mono,
        color = p.ink,
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(if (eink) RoundedCornerShape(0.dp) else RoundedCornerShape(6.dp))
                .background(p.surfaceAlt)
                .border(1.dp, p.rule)
                .padding(12.dp),
    )
}

@Composable
private fun PanelCaption(text: String) {
    Text(text, style = EditorialType.caption, color = LocalEditorialPalette.current.inkSoft)
}

@Composable
private fun SearchPanel(repo: BookRepository) {
    val p = LocalEditorialPalette.current
    val context = LocalContext.current
    val book = remember { runCatching { repo.load("onegin.fb2") }.getOrNull() }
    val embedder = remember { HashingEmbedder(128) }
    val nativeEmbedder = remember { HashingEmbedder(64) }
    val engine =
        remember {
            val hybrid = HybridSearch(VectorIndex(embedder), LexicalIndex())
            book?.chapters?.forEachIndexed { i, ch -> hybrid.upsert("ch$i", ch.title + "\n" + ch.text) }
            hybrid
        }
    val nativeIndex =
        remember {
            runCatching {
                val idx = NativeVecIndex.open(java.io.File(context.filesDir, "vec_index.db"), 64)
                if (idx != null && idx.isOpen && idx.count() == 0) {
                    book?.chapters?.forEachIndexed { i, ch -> idx.upsert(i, nativeEmbedder.embed(ch.title + "\n" + ch.text)) }
                }
                idx
            }.getOrNull()
        }
    DisposableEffect(Unit) { onDispose { nativeIndex?.close() } }
    var query by remember { mutableStateOf("мороз солнце чудесный") }
    val results = remember(query) { runCatching { engine.search(query, 3) }.getOrElse { emptyList() } }
    val nativeResults =
        remember(query) { runCatching { nativeIndex?.search(nativeEmbedder.embed(query), 3).orEmpty() }.getOrDefault(emptyList()) }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Гибридный поиск (вектор + BM25, RRF)", style = EditorialType.title, color = p.ink)
        PanelCaption("Поиск по главам встроенной книги: HashingEmbedder + VectorIndex + LexicalIndex + Reciprocal Rank Fusion.")
        OutlinedTextField(value = query, onValueChange = { query = it }, label = { Text("Запрос") }, modifier = Modifier.fillMaxWidth())
        PanelCaption(
            "NDK JNI: " + NativeBridge.nativeVersion() + " · cosine=" +
                String.format(
                    Locale.ROOT,
                    "%.4f",
                    NativeBridge.cosineSimilarity(HashingEmbedder(128).embed("мороз"), HashingEmbedder(128).embed("мороз и солнце")),
                ) +
                " · murmur3=" +
                Integer.toHexString(NativeBridge.hash32("omniread".toByteArray())),
        )
        PanelCaption(
            "sqlite-vec: " + NativeVecBridge.vecVersionSafe() + " · SQLite " + NativeVecBridge.sqliteVersionSafe() +
                " · native rows=" + (nativeIndex?.count() ?: 0) +
                " · native top=" + nativeResults.joinToString { r -> "ch" + r.first + "@" + String.format(Locale.ROOT, "%.3f", r.second) },
        )
        if (results.isEmpty()) {
            PanelCaption("Ничего не найдено — попробуйте «день чудесный» или «Онегин».")
        }
        results.forEach { r ->
            val idx = r.id.removePrefix("ch").toIntOrNull() ?: -1
            val title = book?.chapters?.getOrNull(idx)?.title ?: r.id
            Column(Modifier.fillMaxWidth().border(1.dp, p.rule).padding(10.dp)) {
                Text(title, style = EditorialType.body.copy(fontWeight = FontWeight.SemiBold), color = p.ink)
                PanelCaption("${r.id} · score ${String.format(Locale.ROOT, "%.4f", r.score)}")
            }
        }
    }
    HorizontalDivider(color = p.rule)
    Spacer(Modifier.height(4.dp))
}

@Composable
private fun DictionaryPanel(repo: BookRepository) {
    val p = LocalEditorialPalette.current
    val store =
        remember {
            DictionaryStore(
                listOf(
                    DictionaryEntry("книга", definitions = listOf("book")),
                    DictionaryEntry("мороз", definitions = listOf("frost")),
                    DictionaryEntry("солнце", definitions = listOf("sun")),
                    DictionaryEntry("день", definitions = listOf("day")),
                    DictionaryEntry("чудесный", definitions = listOf("wonderful", "marvellous")),
                    DictionaryEntry("друг", definitions = listOf("friend")),
                    DictionaryEntry("душа", definitions = listOf("soul")),
                    DictionaryEntry("любовь", definitions = listOf("love")),
                    DictionaryEntry("письмо", definitions = listOf("letter")),
                    DictionaryEntry("судьба", definitions = listOf("fate")),
                ),
            )
        }
    val translator = remember { DictionaryTranslator(store) }
    val vocab = remember { VocabBuilder() }
    val bookText =
        remember {
            runCatching {
                repo
                    .load("onegin.fb2")
                    .chapters
                    .firstOrNull()
                    ?.text
                    .orEmpty()
            }.getOrDefault("")
        }
    var input by remember { mutableStateOf("книга") }
    var output by remember { mutableStateOf("") }
    var stats by remember { mutableStateOf("") }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Словарь и Vocabulary Builder", style = EditorialType.title, color = p.ink)
        PanelCaption("DictionaryTranslator + VocabBuilder (API #4): офлайн-перевод слов из словаря и % понимания текста.")
        OutlinedTextField(
            value = input,
            onValueChange = { input = it },
            label = { Text("Слово или фраза") },
            modifier = Modifier.fillMaxWidth(),
        )
        Button(onClick = {
            output = runCatching { translator.translate(TranslationRequest(input, "ru", "en")) }.getOrElse { "Ошибка: ${it.message}" }
            vocab.recordReading(bookText)
            vocab.addLookup(input, bookText.take(160))
            val pct = vocab.comprehensionPercent(bookText, knownExtra = store.words())
            val unknown = vocab.unknownWords(bookText, 5).joinToString(", ") { it.first }
            stats =
                "Статус «$input»: ${vocab.status(
                    input,
                )} · понятность текста: ${String.format(
                    Locale.ROOT,
                    "%.1f",
                    pct,
                )}%\nСлова в изучении: ${vocab.size()} · частые незнакомые: $unknown"
        }) { Text("Перевести и открыть контекст") }
        if (output.isNotBlank()) MonoBox("→ $output")
        if (stats.isNotBlank()) MonoBox(stats)
    }
    HorizontalDivider(color = p.rule)
    Spacer(Modifier.height(4.dp))
}

@Composable
private fun AssistantPanel(repo: BookRepository) {
    val p = LocalEditorialPalette.current
    val book = remember { runCatching { repo.load("onegin.fb2") }.getOrNull() }
    val text = book?.fullText.orEmpty()
    val title = book?.title ?: "Книга"
    var offset by remember { mutableIntStateOf((text.length / 20).coerceAtLeast(1)) }
    var question by remember { mutableStateOf("Что происходит в этой сцене?") }
    var answer by remember { mutableStateOf("") }
    val contextBefore = remember(offset) { runCatching { SpoilerGuard.contextBefore(text, offset, 700) }.getOrDefault("") }
    val messages = remember(offset, question) { PromptBuilder.explain(title, contextBefore.take(500), question) }
    val hidden =
        remember(offset) { PromptBuilder.spoilerFreeContext(text, offset, title, "Что будет дальше?").joinToString("\n") { it.content } }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Spoiler-free ассистент", style = EditorialType.title, color = p.ink)
        PanelCaption(
            "SpoilerGuard отдаёт модели только текст до текущей позиции; будущие события вырезаются и проверяются. Локальная LLM-библиотека не входит в сборку — используется LAN OpenAI-совместимый клиент (API #9).",
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { offset = (offset - text.length / 10).coerceAtLeast(1) }) { Text("← Раньше") }
            OutlinedButton(onClick = { offset = (offset + text.length / 10).coerceAtMost(text.length) }) { Text("Позже →") }
        }
        PanelCaption("Позиция чтения: $offset из ${text.length} · контекст ${contextBefore.length} символов")
        OutlinedTextField(value = question, onValueChange = {
            question = it
        }, label = { Text("Вопрос по книге") }, modifier = Modifier.fillMaxWidth())
        Button(onClick = {
            answer =
                runCatching {
                    AssistantService().ask(title, text, offset, question)
                }.getOrElse { "Бэкенд не настроен: ${it.message}" }
        }) { Text("Спросить (spoiler-guard)") }
        if (answer.isNotBlank()) MonoBox(answer)
        PanelCaption(
            "Превью промпта (${messages.size} сообщения):\n" + messages.joinToString("\n\n") { "${it.role}: ${it.content.take(260)}" },
        )
        PanelCaption(
            "Проверка защиты: ${if (SpoilerGuard.assertNoSpoilers(hidden, text, offset)) "спойлеры не просочились ✓" else "обнаружены ✗"}",
        )
    }
    HorizontalDivider(color = p.rule)
    Spacer(Modifier.height(4.dp))
}

@Composable
private fun QuotesPanel(repo: BookRepository) {
    val p = LocalEditorialPalette.current
    val context = LocalContext.current
    val book = remember { runCatching { repo.load("onegin.fb2") }.getOrNull() }
    val defaultQuote =
        remember {
            val ch =
                book
                    ?.chapters
                    ?.firstOrNull()
                    ?.text
                    .orEmpty()
            ch
                .replace(Regex("\\s+"), " ")
                .trim()
                .take(180)
                .ifBlank { "Мороз и солнце; день чудесный!" }
        }
    var quote by remember { mutableStateOf(defaultQuote) }
    var themeIdx by remember { mutableIntStateOf(0) }
    val request = QuoteCardRequest(quote, book?.title ?: "Евгений Онегин", book?.author ?: "А. С. Пушкин", CardThemes.ALL[themeIdx])
    val svg = remember(request) { QuoteCardStudio.renderSvg(request) }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Quote Cards Studio", style = EditorialType.title, color = p.ink)
        PanelCaption(
            "Векторная SVG-карточка 1080×1350 в стилях Editorial Book Design (API #30): 5 тем, автоподбор кегля, переносы, подпись автора.",
        )
        OutlinedTextField(value = quote, onValueChange = { quote = it }, label = { Text("Цитата") }, modifier = Modifier.fillMaxWidth())
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            CardThemes.ALL.forEachIndexed { i, t ->
                FilterChip(selected = themeIdx == i, onClick = { themeIdx = i }, label = { Text(t.id, style = EditorialType.caption) })
            }
        }
        Box(Modifier.fillMaxWidth().height(260.dp).border(1.dp, p.rule)) {
            AndroidView(
                factory = { ctx ->
                    WebView(ctx).apply {
                        settings.javaScriptEnabled = false
                        setBackgroundColor(android.graphics.Color.TRANSPARENT)
                    }
                },
                update = { it.loadDataWithBaseURL(null, svg, "image/svg+xml", "utf-8", null) },
                modifier = Modifier.fillMaxSize(),
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = {
                val dir = File(context.cacheDir, "share").apply { mkdirs() }
                val file = File(dir, QuoteCardStudio.fileName(request))
                file.writeText(svg)
                val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                val intent =
                    Intent(Intent.ACTION_SEND).apply {
                        type = "image/svg+xml"
                        putExtra(Intent.EXTRA_STREAM, uri)
                        putExtra(Intent.EXTRA_TEXT, QuoteCardStudio.plainText(request))
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                context.startActivity(Intent.createChooser(intent, "Поделиться цитатой"))
            }) { Text("Поделиться SVG") }
            OutlinedButton(onClick = {
                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("OmniRead quote", QuoteCardStudio.plainText(request)))
            }) { Text("Копировать текст") }
        }
        PanelCaption("Файл: ${QuoteCardStudio.fileName(request)} · ${svg.length} символов SVG")
    }
    HorizontalDivider(color = p.rule)
    Spacer(Modifier.height(4.dp))
}

@Composable
private fun ExportPanel(repo: BookRepository) {
    val p = LocalEditorialPalette.current
    val book = remember { runCatching { repo.load("onegin.fb2") }.getOrNull() }
    var info by remember { mutableStateOf("") }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Экспорт, бэкап и синхронизация", style = EditorialType.title, color = p.ink)
        PanelCaption(
            "ZIP-бэкап с manifest.json, Obsidian Markdown с YAML frontmatter, AnkiDroid TSV (API #10) — реальные архивы и форматы.",
        )
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = {
                val now = System.currentTimeMillis()
                val title = book?.title ?: "Евгений Онегин"
                val author = book?.author ?: "А. С. Пушкин"
                val note = BackupNote("n1", "onegin", title, author, "Заметка о романе в стихах.", listOf("цитата", "классика"), now)
                val snap =
                    BackupSnapshot(
                        books = listOf(BackupBook("onegin", title, author, "FB2", "a".repeat(64))),
                        progress = listOf(BackupProgress("onegin", 0.42f, "epubcfi(/6/4!/4/2/2)", "день чудесный")),
                        notes = listOf(note),
                        createdAt = now,
                    )
                val zip = BackupWriter.createZip(snap)
                val restored = BackupReader.restore(zip)
                info =
                    "ZIP-бэкап: ${zip.size} байт · manifest schema ${BackupWriter.SCHEMA}\n" +
                    "Восстановлено: книг ${restored.books.size}, прогресс ${restored.progress.size}, заметок ${restored.notes.size}\n" +
                    "Первая заметка: ${restored.notes.firstOrNull()?.text.orEmpty()}"
            }) { Text("ZIP-бэкап") }
            OutlinedButton(onClick = {
                info =
                    AnkiExporter.exportTsv(
                        listOf(FlashCard("книга", "book", listOf("vocab")), FlashCard("мороз", "frost", listOf("vocab"))),
                        "OmniRead",
                    )
            }) { Text("Anki TSV") }
            OutlinedButton(onClick = {
                val note =
                    BackupNote(
                        "n1",
                        "onegin",
                        book?.title ?: "Евгений Онегин",
                        book?.author ?: "Пушкин",
                        "Конспект главы: «Мой дядя самых честных правил».",
                        listOf("конспект"),
                        System.currentTimeMillis(),
                    )
                info = ObsidianExporter.renderNote(note)
            }) { Text("Obsidian MD") }
            OutlinedButton(onClick = {
                val doc = book
                if (doc != null) {
                    val epub = BookWriter.toEpub(doc)
                    val parsed = BookParser.parse("converted.epub", epub)
                    info = "EPUB3-конвертер: " + epub.size + " байт · заголовок «" + parsed.title + "» · глав " + parsed.chapters.size
                }
            }) { Text("EPUB3") }
        }
        if (info.isNotBlank()) MonoBox(info)
        PanelCaption(
            "В приложении OmniSync-сервер уже умеет сохранять состояние на диск (OMNISYNC_DATA) и синхронизировать прогресс через KOSync/WebDAV-контракты.",
        )
    }
    HorizontalDivider(color = p.rule)
    Spacer(Modifier.height(4.dp))
}

@Composable
private fun OmniIdPanel() {
    val p = LocalEditorialPalette.current
    var phrase by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("") }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("OmniID: ключи и pairing", style = EditorialType.title, color = p.ink)
        PanelCaption("Собственная криптография API #13: Argon2id, HKDF, XChaCha20-Poly1305, Recovery Key из 24 слов, QR-pairing TTL 120 c.")
        Button(onClick = {
            val rk = RecoveryKey.generate()
            phrase = rk.phrase()
            val master = Crypto.randomBytes(32)
            val wrapped = rk.wrap(master)
            val restored = rk.unwrap(wrapped)
            val payload = PairingPayload.create("alice@omniread", "https://sync.example", System.currentTimeMillis(), 120_000L)
            val decoded = PairingPayload.decode(payload.encode(), System.currentTimeMillis())
            status =
                "wrap/unwrap: ${if (restored.contentEquals(master)) "OK" else "FAIL"} · wrapped ${wrapped.length} символов\n" +
                "pairing: ${decoded.login} → ${decoded.endpoint} · TTL ${(decoded.expiresAtMs - System.currentTimeMillis()) / 1000} c\n" +
                "token: ${decoded.oneTimeToken.take(12)}…"
        }) { Text("Сгенерировать Recovery Key и pairing") }
        if (phrase.isNotBlank()) MonoBox(phrase)
        if (status.isNotBlank()) MonoBox(status)
    }
    HorizontalDivider(color = p.rule)
    Spacer(Modifier.height(4.dp))
}

@Composable
private fun CatalogPanel(repo: BookRepository) {
    val p = LocalEditorialPalette.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val sources =
        remember {
            runCatching {
                val raw =
                    context.assets
                        .open("catalogs/default_opds.json")
                        .bufferedReader()
                        .use { it.readText() }
                Regex("\"name\"\\s*:\\s*\"([^\"]+)\"\\s*,\\s*\"url\"\\s*:\\s*\"([^\"]+)\"")
                    .findAll(raw)
                    .map {
                        it.groupValues[1] to
                            it.groupValues[2]
                    }.toList()
            }.getOrDefault(emptyList())
        }
    val legadoSources =
        remember {
            runCatching {
                val raw =
                    context.assets
                        .open("catalogs/book_sources.json")
                        .bufferedReader()
                        .use { it.readText() }
                val arr = JSONArray(raw)
                (0 until arr.length()).mapNotNull { i ->
                    runCatching { LegadoSourceParser.parse(arr.getJSONObject(i).toString()) }.getOrNull()
                }
            }.getOrDefault(emptyList())
        }
    var index by remember { mutableIntStateOf(0) }
    var status by remember { mutableStateOf("") }
    var entries by remember { mutableStateOf(emptyList<Triple<String, String, String>>()) }
    var loading by remember { mutableStateOf(false) }
    var downloadMsg by remember { mutableStateOf("") }
    var legadoIdx by remember { mutableIntStateOf(0) }
    var legadoQuery by remember { mutableStateOf("Евгений Онегин") }
    var legadoResults by remember { mutableStateOf(emptyList<LegadoSearchResult>()) }
    var legadoMsg by remember { mutableStateOf("") }
    var inpxRecords by remember { mutableStateOf(emptyList<InpxRecord>()) }
    var inpxQuery by remember { mutableStateOf("") }
    var inpxResults by remember { mutableStateOf(emptyList<InpxRecord>()) }
    var inpxMsg by remember { mutableStateOf("") }
    val inpxPicker =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) {
                loading = true
                inpxMsg = "Чтение .inpx…"
                scope.launch {
                    val res =
                        withContext(Dispatchers.IO) {
                            runCatching {
                                val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: ByteArray(0)
                                InpxIndex.parseInpxZip(bytes)
                            }
                        }
                    res
                        .onSuccess { list ->
                            inpxRecords = list
                            inpxMsg = "Индекс .inpx загружен: " + list.size + " записей (активных " + list.count { !it.deleted } + ")"
                        }.onFailure { inpxMsg = "Не удалось прочитать .inpx: " + it.message }
                    loading = false
                }
            }
        }

    fun downloadBook(
        title: String,
        href: String,
    ) {
        if (href.isBlank()) {
            downloadMsg = "У записи нет ссылки на скачивание"
            return
        }
        loading = true
        downloadMsg = "Скачивание «" + title + "»…"
        scope.launch {
            val res =
                withContext(Dispatchers.IO) {
                    runCatching {
                        val conn = URL(href).openConnection() as HttpURLConnection
                        conn.connectTimeout = 10000
                        conn.readTimeout = 20000
                        conn.setRequestProperty("User-Agent", "OmniRead/1.3")
                        val ext =
                            href
                                .substringBefore('?')
                                .substringAfterLast('.', "fb2")
                                .lowercase()
                                .take(5)
                        val safe = title.replace(Regex("[^\\p{L}\\p{N}._-]+"), "_").take(60).ifBlank { "book" } + "." + ext
                        val bytes = conn.inputStream.use { it.readBytes() }
                        val dir = File(context.filesDir, "books").apply { mkdirs() }
                        val out = File(dir, safe)
                        out.writeBytes(bytes)
                        out.name to bytes.size
                    }
                }
            res
                .onSuccess { (name, size) ->
                    downloadMsg = "Сохранено: " + name + " (" + size + " байт) — появится в «Библиотеке»"
                    repo.hashCode()
                }.onFailure { downloadMsg = "Ошибка скачивания: " + it.message }
            loading = false
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Каталог: OPDS, Legado, INPX", style = EditorialType.title, color = p.ink)
        PanelCaption(
            "API #1: OPDS 1.2/2.0 по сети с сохранением книг в filesDir/books, Legado JSON Book Sources с поиском по HTML-выдаче, .inpx-индекс (выбор файла через SAF) с токенным поиском.",
        )
        // --- OPDS ---
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            sources.forEachIndexed { i, src ->
                FilterChip(selected = index == i, onClick = { index = i }, label = { Text(src.first, style = EditorialType.caption) })
            }
        }
        Button(enabled = !loading && sources.isNotEmpty(), onClick = {
            val src = sources.getOrNull(index) ?: return@Button
            loading = true
            status = "Загрузка " + src.second + "…"
            scope.launch {
                val res =
                    withContext(Dispatchers.IO) {
                        runCatching {
                            val conn = URL(src.second).openConnection() as HttpURLConnection
                            conn.connectTimeout = 8000
                            conn.readTimeout = 8000
                            conn.setRequestProperty("User-Agent", "OmniRead/1.3")
                            val bytes = conn.inputStream.use { it.readBytes() }
                            OpdsParser.parse(bytes, src.second)
                        }
                    }
                res
                    .onSuccess { feed ->
                        entries =
                            feed.entries.take(12).map { Triple(it.title, it.author.ifBlank { it.format.ifBlank { "OPDS" } }, it.href) }
                        status = "«" + feed.title + "» (OPDS " + feed.opdsVersion + ") · записей: " + feed.entries.size
                    }.onFailure { status = "Не удалось загрузить (офлайн или сеть недоступна): " + it.message }
                loading = false
            }
        }) { Text(if (loading) "Загрузка…" else "Загрузить выбранный OPDS") }
        if (status.isNotBlank()) MonoBox(status)
        entries.forEach { (title, meta, href) ->
            Column(Modifier.fillMaxWidth().border(1.dp, p.rule).padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(title, style = EditorialType.body.copy(fontWeight = FontWeight.SemiBold), color = p.ink)
                PanelCaption(meta)
                if (href.isNotBlank()) {
                    Text(
                        href,
                        style = EditorialType.mono.copy(fontSize = 11.sp),
                        color = p.inkSoft,
                        fontFamily = FontFamily.Monospace,
                    )
                }
                OutlinedButton(onClick = { downloadBook(title, href) }, enabled = !loading) { Text("Скачать в библиотеку") }
            }
        }
        if (downloadMsg.isNotBlank()) MonoBox(downloadMsg)
        HorizontalDivider(color = p.rule)
        // --- Legado ---
        Text("Legado Book Sources", style = EditorialType.title, color = p.ink)
        PanelCaption("JSON Book Sources из assets/catalogs/book_sources.json · поиск по живой HTML-выдаче через LegadoRuleEngine.search.")
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            legadoSources.forEachIndexed { i, src ->
                FilterChip(
                    selected = legadoIdx == i,
                    onClick = { legadoIdx = i },
                    label = { Text(src.bookSourceName, style = EditorialType.caption) },
                )
            }
        }
        OutlinedTextField(value = legadoQuery, onValueChange = {
            legadoQuery = it
        }, label = { Text("Запрос (Legado)") }, modifier = Modifier.fillMaxWidth())
        Button(enabled = !loading && legadoSources.isNotEmpty(), onClick = {
            val src = legadoSources.getOrNull(legadoIdx) ?: return@Button
            loading = true
            legadoMsg = "Поиск «" + legadoQuery + "» в " + src.bookSourceName + "…"
            scope.launch {
                val res =
                    withContext(Dispatchers.IO) {
                        runCatching {
                            val url = LegadoSourceParser.buildSearchUrl(src, legadoQuery, 1)
                            val conn = URL(url).openConnection() as HttpURLConnection
                            conn.connectTimeout = 10000
                            conn.readTimeout = 15000
                            conn.setRequestProperty("User-Agent", "Mozilla/5.0 OmniRead/1.3")
                            val html = conn.inputStream.use { it.readBytes().toString(Charsets.UTF_8) }
                            LegadoRuleEngine.search(html, src)
                        }
                    }
                res
                    .onSuccess { list ->
                        legadoResults = list.take(15)
                        legadoMsg = "Найдено: " + list.size + " · запрос «" + legadoQuery + "»"
                    }.onFailure {
                        legadoResults = emptyList()
                        legadoMsg = "Ошибка Legado-поиска: " + it.message
                    }
                loading = false
            }
        }) { Text("Найти (Legado)") }
        if (legadoMsg.isNotBlank()) MonoBox(legadoMsg)
        legadoResults.forEach { r ->
            Column(Modifier.fillMaxWidth().border(1.dp, p.rule).padding(10.dp)) {
                Text(r.name, style = EditorialType.body.copy(fontWeight = FontWeight.SemiBold), color = p.ink)
                PanelCaption((r.author.ifBlank { "автор неизвестен" }) + " · " + r.sourceName)
                if (r.bookUrl.isNotBlank()) {
                    OutlinedButton(onClick = {
                        downloadBook(r.name, r.bookUrl)
                    }, enabled = !loading) { Text("Открыть ссылку / скачать") }
                }
            }
        }
        HorizontalDivider(color = p.rule)
        // --- INPX ---
        Text(".inpx индекс библиотеки", style = EditorialType.title, color = p.ink)
        PanelCaption(
            "Выберите .inpx (ZIP с .inp-файлами) через системный файловый диалог — индекс читается потоково InpxIndex.parseInpxZip, затем ищется по токенам.",
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { inpxPicker.launch(arrayOf("*/*")) }, enabled = !loading) { Text("Выбрать .inpx") }
        }
        OutlinedTextField(value = inpxQuery, onValueChange = {
            inpxQuery = it
        }, label = { Text("Поиск по INPX") }, modifier = Modifier.fillMaxWidth())
        Button(enabled = inpxRecords.isNotEmpty(), onClick = {
            inpxResults = InpxIndex.search(inpxRecords, inpxQuery, 20)
            inpxMsg = "Найдено по запросу «" + inpxQuery + "»: " + inpxResults.size + " (всего в индексе " + inpxRecords.size + ")"
        }) { Text("Искать в индексе") }
        if (inpxMsg.isNotBlank()) MonoBox(inpxMsg)
        inpxResults.forEach { r ->
            Column(Modifier.fillMaxWidth().border(1.dp, p.rule).padding(10.dp)) {
                Text(r.title, style = EditorialType.body.copy(fontWeight = FontWeight.SemiBold), color = p.ink)
                PanelCaption(
                    (r.author.ifBlank { "автор неизвестен" }) + " · " + r.genre +
                        (if (r.series.isNotBlank()) " · серия: " + r.series else "") +
                        " · файл: " +
                        r.file,
                )
            }
        }
    }
    HorizontalDivider(color = p.rule)
    Spacer(Modifier.height(4.dp))
}

@Composable
private fun HiddenShelfPanel() {
    val p = LocalEditorialPalette.current
    val context = LocalContext.current
    var status by remember { mutableStateOf("") }
    var unlocked by remember { mutableStateOf(false) }
    var password by remember { mutableStateOf("") }
    var loaded by remember { mutableStateOf("") }
    val shelfDb = remember { File(context.filesDir, "hidden_shelf.db") }

    fun dbInfo(file: File): String {
        if (!file.isFile) return "файл ещё не создан"
        val head = ByteArray(16)
        file.inputStream().use { it.read(head) }
        val plainHeader = String(head, Charsets.ISO_8859_1).startsWith("SQLite format 3")
        return "файл " + file.length() + " байт · заголовок " + (if (plainHeader) "PLAINTEXT(!)" else "SQLCipher (не SQLite)")
    }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Скрытая полка (SQLCipher + биометрия)", style = EditorialType.title, color = p.ink)
        PanelCaption(
            "Фича #18: скрытые книги хранятся в базе SQLCipher (AES-256, ключ из пароля) — файл hidden_shelf.db не читается как SQLite; доступ открывается после BiometricPrompt. Книги исключены из общей полки, поиска и LAN-выдачи.",
        )
        OutlinedTextField(value = password, onValueChange = {
            password = it
        }, label = { Text("Пароль скрытой полки (SQLCipher)") }, modifier = Modifier.fillMaxWidth())
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = {
                if (password.isBlank()) {
                    status = "Введите пароль"
                    return@Button
                }
                runCatching {
                    HiddenShelfDb(shelfDb, password).use { db ->
                        val cur = db.all()
                        db.save(
                            HiddenBook(
                                "demo-" + (cur.size + 1),
                                "Черновик романа",
                                "Аноним",
                                "Секретный текст в SQLCipher-базе.",
                                System.currentTimeMillis(),
                            ),
                        )
                        val ver = db.cipherVersion()
                        val total = db.all().size
                        status = "SQLCipher " + ver.ifBlank { "?" } + " · сохранено книг: " + total + " · " + dbInfo(shelfDb)
                    }
                }.onFailure { status = "Ошибка SQLCipher: " + it.message }
            }) { Text("Сохранить в SQLCipher") }
            OutlinedButton(onClick = {
                if (password.isBlank()) {
                    status = "Введите пароль"
                    return@OutlinedButton
                }
                runCatching {
                    HiddenShelfDb(shelfDb, password).use { db ->
                        val books = db.all()
                        loaded = books.joinToString("\n") { "• " + it.title + " — " + it.author }
                        status =
                            "SQLCipher " + db.cipherVersion().ifBlank { "?" } + " · расшифровано книг: " + books.size + " · " +
                            dbInfo(shelfDb)
                    }
                }.onFailure {
                    loaded = ""
                    status = "Не удалось открыть базу (неверный пароль или файл повреждён): " + it.message
                }
            }) { Text("Прочитать полку") }
            Button(onClick = {
                val activity = context as? FragmentActivity
                if (activity == null) {
                    status = "BiometricPrompt недоступен: активность не FragmentActivity"
                    return@Button
                }
                val allowed = BiometricManager.Authenticators.BIOMETRIC_WEAK or BiometricManager.Authenticators.DEVICE_CREDENTIAL
                val can = BiometricManager.from(context).canAuthenticate(allowed)
                if (can != BiometricManager.BIOMETRIC_SUCCESS) {
                    status = "Биометрия/PIN недоступны на устройстве (код " + can + "). Настройте блокировку экрана."
                    return@Button
                }
                val prompt =
                    BiometricPrompt(
                        activity,
                        ContextCompat.getMainExecutor(activity),
                        object : BiometricPrompt.AuthenticationCallback() {
                            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                                unlocked = true
                                status = "Биометрия подтверждена — полка разблокирована"
                            }

                            override fun onAuthenticationError(
                                errorCode: Int,
                                errString: CharSequence,
                            ) {
                                status = "Аутентификация отменена: " + errString
                            }
                        },
                    )
                prompt.authenticate(
                    BiometricPrompt.PromptInfo
                        .Builder()
                        .setTitle(
                            "Скрытая полка OmniRead",
                        ).setSubtitle("Подтвердите личность")
                        .setAllowedAuthenticators(allowed)
                        .build(),
                )
            }) { Text(if (unlocked) "Биометрия пройдена ✓" else "Разблокировать по биометрии") }
        }
        if (status.isNotBlank()) MonoBox(status)
        if (unlocked && loaded.isNotBlank()) MonoBox(loaded)
        if (unlocked && loaded.isBlank()) PanelCaption("Полка разблокирована. Введите пароль SQLCipher и нажмите «Прочитать полку».")
    }
    HorizontalDivider(color = p.rule)
    Spacer(Modifier.height(4.dp))
}

@Composable
private fun VoicePanel(repo: BookRepository) {
    val p = LocalEditorialPalette.current
    val context = LocalContext.current
    val book = remember { runCatching { repo.load("onegin.fb2") }.getOrNull() }
    val chapterText =
        remember {
            book
                ?.chapters
                ?.firstOrNull()
                ?.text
                .orEmpty()
                .take(420)
        }
    val rules =
        remember {
            runCatching {
                context.assets
                    .open("tts_rules/default_ru.json")
                    .bufferedReader()
                    .use { it.readText() }
                    .let(TtsRules::fromJson)
            }.getOrDefault(TtsRules())
        }
    val engine = remember { TtsRuleEngine(rules) }
    var applied by remember { mutableStateOf("") }
    var info by remember { mutableStateOf("") }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("TTS: правила, диалоги, караоке, экспорт", style = EditorialType.title, color = p.ink)
        PanelCaption(
            "API #2: TtsRuleEngine с assets/tts_rules/default_ru.json (ударения, паузы, regex), DialogueParser + assignVoices, VoiceCatalog, KaraokeTimeline, AudioExport. Нативные движки (Sherpa-ONNX/RHVoice) подключаются адаптерами.",
        )
        Button(onClick = {
            applied = engine.apply(chapterText)
            val utterances = DialogueParser.parse(applied, listOf("Онегин", "Татьяна"))
            val voices = VoiceCatalog.forFlavor(einkLite = true).map { it.id }
            val assigned = DialogueParser.assignVoices(utterances, voices)
            val plan = AudioExport.plan(book?.title ?: "Книга", book?.author.orEmpty(), listOf("Глава 1" to applied))
            val wav = AudioExport.wav(ByteArray(22050 * 2))
            info =
                "Голоса einkLite: " + VoiceCatalog.forFlavor(true).joinToString(", ") { it.id } + "\n" +
                "Реплик: " + utterances.size + " · дикторов: " + assigned.values.toSet().size + "\n" +
                "План аудиокниги: глав " + plan.chapters.size + " · длительность ~" + (plan.totalDurationMs / 1000) + " с · " +
                plan.sampleRateHz +
                " Гц\n" +
                "WAV RIFF/WAVE: " + wav.size + " байт (заголовок 44 + PCM)"
        }) { Text("Применить правила TTS и построить план") }
        if (applied.isNotBlank()) MonoBox("Обработанный текст:\n" + applied.take(380))
        if (info.isNotBlank()) MonoBox(info)
    }
    HorizontalDivider(color = p.rule)
    Spacer(Modifier.height(4.dp))
}

@Composable
private fun SttPanel() {
    val p = LocalEditorialPalette.current
    var command by remember { mutableStateOf("открой книгу Евгений Онегин") }
    var info by remember { mutableStateOf("") }
    val result = remember(command) { VoiceCommandMatcher.match(command) }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("STT и голосовые команды", style = EditorialType.title, color = p.ink)
        PanelCaption(
            "API #3: VoiceCommandMatcher (9 интентов), VadDetector 16 кГц, WhispersyncAligner, AudioToBookExporter (Markdown + EPUB3). Whisper.cpp подключается адаптером NativeSttEngine.",
        )
        OutlinedTextField(value = command, onValueChange = {
            command = it
        }, label = { Text("Распознанная фраза") }, modifier = Modifier.fillMaxWidth())
        MonoBox("Интент: " + result.intent + "\nСлоты: " + result.slots + "\nУверенность: " + result.confidence)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { command = "следующая страница" }) { Text("«следующая страница»") }
            OutlinedButton(onClick = { command = "переведи абзац" }) { Text("«переведи абзац»") }
            OutlinedButton(onClick = { command = "заметка: запомнить цитату" }) { Text("«заметка: …»") }
        }
        Button(onClick = {
            val segments =
                listOf(
                    TranscriptSegment(0, 4200, "Мороз и солнце; день чудесный!"),
                    TranscriptSegment(4200, 9100, "Ещё ты дремлешь, друг прелестный."),
                )
            val meta = AudioToBookExporter.Meta("Аудиозаметки", "OmniRead", "ru", "mic")
            val md = AudioToBookExporter.toMarkdown(segments, meta)
            val epub = AudioToBookExporter.toEpub(segments, meta)
            info = "Markdown: " + md.length + " символов · EPUB3: " + epub.size + " байт\n" + md
        }) { Text("Экспортировать транскрипт в книгу") }
        if (info.isNotBlank()) MonoBox(info)
    }
    HorizontalDivider(color = p.rule)
    Spacer(Modifier.height(4.dp))
}

@Composable
private fun TranslatePanel() {
    val p = LocalEditorialPalette.current
    var url by remember { mutableStateOf("http://10.0.2.2:5000") }
    var text by remember { mutableStateOf("Мороз и солнце; день чудесный!") }
    var result by remember { mutableStateOf("") }
    val offlineStore =
        remember {
            DictionaryStore(
                listOf(
                    DictionaryEntry("мороз", definitions = listOf("frost")),
                    DictionaryEntry("солнце", definitions = listOf("sun")),
                    DictionaryEntry("день", definitions = listOf("day")),
                    DictionaryEntry("чудесный", definitions = listOf("wonderful")),
                    DictionaryEntry("друг", definitions = listOf("friend")),
                ),
            )
        }
    val transport =
        remember {
            object : HttpPost {
                override fun post(
                    url: String,
                    headers: Map<String, String>,
                    body: String,
                ): HttpResponse =
                    runCatching {
                        val conn = URL(url).openConnection() as HttpURLConnection
                        conn.requestMethod = "POST"
                        conn.connectTimeout = 5000
                        conn.readTimeout = 8000
                        conn.doOutput = true
                        for ((k, v) in headers) conn.setRequestProperty(k, v)
                        conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
                        val code = conn.responseCode
                        val stream = if (code in 200..299) conn.inputStream else conn.errorStream
                        HttpResponse(code, stream?.bufferedReader()?.use { it.readText() }.orEmpty())
                    }.getOrElse { HttpResponse(0, it.message.orEmpty()) }
            }
        }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Перевод и LibreTranslate", style = EditorialType.title, color = p.ink)
        PanelCaption(
            "API #4: офлайн-словарь + собственный HTTP-транспорт к вашему self-hosted LibreTranslate (без облачных API). FallbackTranslator объединяет цепочку.",
        )
        OutlinedTextField(value = url, onValueChange = {
            url = it
        }, label = { Text("URL LibreTranslate (self-hosted)") }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(
            value = text,
            onValueChange = { text = it },
            label = { Text("Текст для перевода") },
            modifier = Modifier.fillMaxWidth(),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = {
                val offline = DictionaryTranslator(offlineStore).translate(TranslationRequest(text, "ru", "en"))
                result = "Офлайн-словарь: " + offline
            }) { Text("Офлайн-словарь") }
            OutlinedButton(onClick = {
                if (url.isBlank()) {
                    result = "Укажите URL инстанса LibreTranslate"
                    return@OutlinedButton
                }
                result =
                    runCatching {
                        val client = LibreTranslateClient(transport, url.trim())
                        "LibreTranslate: " + client.translate(TranslationRequest(text, "ru", "en"))
                    }.getOrElse { "Ошибка LibreTranslate: " + it.message }
            }) { Text("Перевести через LAN-сервер") }
        }
        if (result.isNotBlank()) MonoBox(result)
        PanelCaption(
            "Пример: запустите LibreTranslate в локальной сети (например, контейнер на ПК) и укажите адрес; приложение не использует сторонних облачных переводчиков.",
        )
    }
    HorizontalDivider(color = p.rule)
    Spacer(Modifier.height(4.dp))
}
