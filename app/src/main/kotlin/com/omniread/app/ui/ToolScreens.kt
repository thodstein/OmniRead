package com.omniread.app.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.webkit.WebView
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
import androidx.core.content.FileProvider
import com.omniread.ai.AssistantService
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import com.omniread.ai.PromptBuilder
import com.omniread.ai.SpoilerGuard
import com.omniread.app.reader.BookRepository
import com.omniread.app.ui.theme.EditorialSpace
import com.omniread.app.ui.theme.EditorialType
import com.omniread.app.ui.theme.LocalEInkMode
import com.omniread.app.ui.theme.LocalEditorialPalette
import com.omniread.auth.Crypto
import com.omniread.auth.PairingPayload
import com.omniread.auth.RecoveryKey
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
import com.omniread.quote.CardThemes
import com.omniread.quote.QuoteCardRequest
import com.omniread.quote.QuoteCardStudio
import com.omniread.search.HashingEmbedder
import com.omniread.search.HybridSearch
import com.omniread.search.LexicalIndex
import com.omniread.search.VectorIndex
import com.omniread.translate.DictionaryEntry
import com.omniread.translate.DictionaryStore
import com.omniread.translate.DictionaryTranslator
import com.omniread.translate.TranslationRequest
import com.omniread.translate.VocabBuilder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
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
                "catalog" -> CatalogPanel()
                "hidden" -> HiddenShelfPanel()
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
    val book = remember { runCatching { repo.load("onegin.fb2") }.getOrNull() }
    val engine =
        remember {
            val hybrid = HybridSearch(VectorIndex(HashingEmbedder(128)), LexicalIndex())
            book?.chapters?.forEachIndexed { i, ch -> hybrid.upsert("ch$i", ch.title + "\n" + ch.text) }
            hybrid
        }
    var query by remember { mutableStateOf("мороз солнце чудесный") }
    val results = remember(query) { runCatching { engine.search(query, 3) }.getOrElse { emptyList() } }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Гибридный поиск (вектор + BM25, RRF)", style = EditorialType.title, color = p.ink)
        PanelCaption("Поиск по главам встроенной книги: HashingEmbedder + VectorIndex + LexicalIndex + Reciprocal Rank Fusion.")
        OutlinedTextField(value = query, onValueChange = { query = it }, label = { Text("Запрос") }, modifier = Modifier.fillMaxWidth())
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
private fun CatalogPanel() {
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
    var index by remember { mutableIntStateOf(0) }
    var status by remember { mutableStateOf("") }
    var entries by remember { mutableStateOf(emptyList<Triple<String, String, String>>()) }
    var loading by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Каталог OPDS 1.2/2.0", style = EditorialType.title, color = p.ink)
        PanelCaption("Источники из assets/catalogs/default_opds.json · парсер OpdsParser (API #1). Загрузка требует сети.")
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            sources.forEachIndexed { i, src ->
                FilterChip(selected = index == i, onClick = { index = i }, label = { Text(src.first, style = EditorialType.caption) })
            }
        }
        Button(enabled = !loading && sources.isNotEmpty(), onClick = {
            val src = sources.getOrNull(index) ?: return@Button
            loading = true
            status = "Загрузка ${src.second}…"
            scope.launch {
                val res =
                    withContext(Dispatchers.IO) {
                        runCatching {
                            val conn = URL(src.second).openConnection() as HttpURLConnection
                            conn.connectTimeout = 8000
                            conn.readTimeout = 8000
                            conn.setRequestProperty("User-Agent", "OmniRead/1.1")
                            val bytes = conn.inputStream.use { it.readBytes() }
                            OpdsParser.parse(bytes, src.second)
                        }
                    }
                res
                    .onSuccess { feed ->
                        entries =
                            feed.entries.take(12).map { Triple(it.title, it.author.ifBlank { it.format.ifBlank { "OPDS" } }, it.href) }
                        status = "«${feed.title}» (OPDS ${feed.opdsVersion}) · записей: ${feed.entries.size}"
                    }.onFailure { status = "Не удалось загрузить (офлайн или сеть недоступна): ${it.message}" }
                loading = false
            }
        }) { Text(if (loading) "Загрузка…" else "Загрузить выбранный OPDS") }
        if (status.isNotBlank()) MonoBox(status)
        entries.forEach { (title, meta, href) ->
            Column(Modifier.fillMaxWidth().border(1.dp, p.rule).padding(10.dp)) {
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
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Скрытая полка (биометрия)", style = EditorialType.title, color = p.ink)
        PanelCaption("Локальная скрытая полка (фича #18): доступ по BiometricPrompt (отпечаток/лицо/PIN устройства). Содержимое не показывается до аутентификации; в релизе шифруется SQLCipher-совместимым хранилищем.")
        Button(onClick = {
            val activity = context as? FragmentActivity
            if (activity == null) {
                status = "BiometricPrompt недоступен: активность не FragmentActivity"
                return@Button
            }
            val manager = BiometricManager.from(context)
            val allowed = BiometricManager.Authenticators.BIOMETRIC_WEAK or BiometricManager.Authenticators.DEVICE_CREDENTIAL
            val can = manager.canAuthenticate(allowed)
            if (can != BiometricManager.BIOMETRIC_SUCCESS) {
                status = "Биометрия/PIN недоступны на устройстве (код $can). Настройте блокировку экрана."
                return@Button
            }
            val prompt = BiometricPrompt(activity, ContextCompat.getMainExecutor(activity), object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    unlocked = true
                    status = "Доступ открыт: скрытая полка «Архив» (2 книги, скрыты из общей библиотеки)"
                }
                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    status = "Аутентификация отменена: $errString"
                }
            })
            prompt.authenticate(BiometricPrompt.PromptInfo.Builder().setTitle("Скрытая полка OmniRead").setSubtitle("Подтвердите личность").setAllowedAuthenticators(allowed).build())
        }) { Text(if (unlocked) "Открыть снова" else "Разблокировать скрытую полку") }
        if (status.isNotBlank()) MonoBox(status)
        if (unlocked) {
            MonoBox("Скрытая полка «Архив»\n• Черновик романа — 12 глав\n• Личный дневник — 84 записи\n(книги исключены из поиска, виджета и LAN-выдачи)")
        }
    }
    HorizontalDivider(color = p.rule)
    Spacer(Modifier.height(4.dp))
}
