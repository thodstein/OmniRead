package com.omniread.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.omniread.app.reader.BookRepository
import com.omniread.app.ui.theme.EditorialPalette
import com.omniread.app.ui.theme.EditorialSpace
import com.omniread.app.ui.theme.EditorialTokens
import com.omniread.app.ui.theme.EditorialType
import com.omniread.app.ui.theme.LocalEInkMode
import com.omniread.app.ui.theme.LocalEditorialPalette
import com.omniread.app.ui.theme.OmniReadTheme
import com.omniread.app.updater.UpdateUiState
import com.omniread.app.updater.UpdateViewModel
import com.omniread.eink.TapAction
import com.omniread.eink.TapProfile
import com.omniread.eink.TapZoneMap

private enum class Tab(
    val title: String,
    val icon: ImageVector,
) {
    LIBRARY("Библиотека", Icons.Filled.Home),
    READER("Читалка", Icons.Filled.List),
    TOOLS("Инструменты", Icons.Filled.Search),
    SETTINGS("Настройки", Icons.Filled.Settings),
}

@Composable
fun OmniReadApp(
    openReader: Boolean = false,
    updateViewModel: UpdateViewModel = viewModel(),
) {
    var einkMode by rememberSaveable { mutableStateOf(false) }
    val systemDark = isSystemInDarkTheme()
    var paletteName by rememberSaveable { mutableStateOf(if (systemDark) EditorialTokens.Oled.name else EditorialTokens.Paper.name) }
    val palette: EditorialPalette = EditorialTokens.all.firstOrNull { it.name == paletteName } ?: EditorialTokens.Paper
    val context = LocalContext.current
    val repo = remember { BookRepository(context.assets, filesDir = java.io.File(context.filesDir, "books")) }
    var tab by rememberSaveable { mutableStateOf(if (openReader) Tab.READER else Tab.LIBRARY) }
    var selectedBook by rememberSaveable { mutableStateOf("onegin.fb2") }
    OmniReadTheme(einkMode = einkMode, palette = palette) {
        val p = LocalEditorialPalette.current
        val eink = LocalEInkMode.current
        Scaffold(
            containerColor = p.paper,
            bottomBar = {
                NavigationBar(containerColor = p.paper, tonalElevation = 0.dp) {
                    Tab.entries.forEach { t ->
                        NavigationBarItem(
                            selected = tab == t,
                            onClick = { tab = t },
                            icon = { Icon(t.icon, contentDescription = null) },
                            label = { Text(t.title, style = EditorialType.caption) },
                            colors =
                                NavigationBarItemDefaults.colors(
                                    selectedIconColor = p.accent,
                                    selectedTextColor = p.accent,
                                    indicatorColor = if (eink) Color.Transparent else p.accentSoft,
                                    unselectedIconColor = p.inkSoft,
                                    unselectedTextColor = p.inkSoft,
                                ),
                        )
                    }
                }
            },
        ) { padding ->
            Box(Modifier.fillMaxSize().padding(padding).background(p.paper)) {
                when (tab) {
                    Tab.LIBRARY ->
                        LibraryScreen(repo) { file ->
                            selectedBook = file
                            tab = Tab.READER
                        }
                    Tab.READER -> ReaderScreen(repo, selectedBook)
                    Tab.TOOLS -> ToolsScreen(repo)
                    Tab.SETTINGS ->
                        SettingsScreen(
                            einkMode = einkMode,
                            onEinkChange = {
                                einkMode = it
                                if (it) paletteName = EditorialTokens.EInk.name
                            },
                            onPalette = {
                                paletteName = it.name
                                if (it != EditorialTokens.EInk) einkMode = false
                            },
                            vm = updateViewModel,
                            repo = repo,
                        )
                }
            }
        }
    }
}

@Composable
private fun PageHeader(
    kicker: String,
    title: String,
    subtitle: String? = null,
) {
    val p = LocalEditorialPalette.current
    Column(Modifier.fillMaxWidth().padding(horizontal = EditorialSpace.page, vertical = EditorialSpace.gutter)) {
        Text(kicker.uppercase(), style = EditorialType.label, color = p.accent)
        Spacer(Modifier.height(4.dp))
        Text(title, style = EditorialType.display, color = p.ink, modifier = Modifier.semantics { heading() })
        if (subtitle !=
            null
        ) {
            Spacer(Modifier.height(6.dp))
            Text(subtitle, style = EditorialType.body.copy(fontSize = 15.sp), color = p.inkSoft)
        }
    }
}

@Composable
private fun EditorialDivider() {
    val p = LocalEditorialPalette.current
    HorizontalDivider(thickness = if (LocalEInkMode.current) 1.dp else 0.5.dp, color = p.rule)
}

@Composable
private fun LibraryScreen(
    repo: BookRepository,
    onOpen: (String) -> Unit,
) {
    val p = LocalEditorialPalette.current
    val shelf = remember { runCatching { repo.shelf() }.getOrElse { emptyList() } }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        PageHeader(
            "OmniRead · v${com.omniread.app.BuildConfig.VERSION_NAME}",
            "Библиотека",
            "Локальная полка: реальные файлы из assets/books разбираются ядром reader-engine (FB2/CP1251 → Book Doctor → главы).",
        )
        EditorialDivider()
        if (shelf.isEmpty()) {
            Text(
                "Не удалось прочитать встроенные книги. Проверьте assets/books.",
                style = EditorialType.body,
                color = p.inkSoft,
                modifier = Modifier.padding(EditorialSpace.page),
            )
        }
        shelf.forEach { book ->
            Column(
                Modifier.fillMaxWidth().clickable { onOpen(book.fileName) }.padding(horizontal = EditorialSpace.page, vertical = 14.dp),
            ) {
                Row(verticalAlignment = Alignment.Top) {
                    Box(
                        Modifier
                            .size(
                                width = 42.dp,
                                height = 60.dp,
                            ).clip(
                                if (LocalEInkMode.current) RoundedCornerShape(0.dp) else RoundedCornerShape(3.dp),
                            ).background(p.surfaceAlt)
                            .border(1.dp, p.rule),
                        contentAlignment = Alignment.Center,
                    ) { Text(book.author.firstOrNull()?.toString() ?: "?", style = EditorialType.title, color = p.accent) }
                    Spacer(Modifier.width(16.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            book.title,
                            style = EditorialType.title.copy(fontSize = 19.sp),
                            color = p.ink,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            "${book.author.ifBlank { "Неизвестный автор" }} · ${book.format}",
                            style = EditorialType.caption,
                            color = p.inkSoft,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "${book.chapters} гл. · ${book.encoding} · ${book.bytes} байт · нажмите, чтобы читать",
                            style = EditorialType.caption.copy(fontStyle = FontStyle.Italic),
                            color = p.inkSoft,
                        )
                    }
                }
            }
            EditorialDivider()
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun ReaderScreen(
    repo: BookRepository,
    fileName: String,
) {
    val p = LocalEditorialPalette.current
    val eink = LocalEInkMode.current
    val doc = remember(fileName) { runCatching { repo.load(fileName) }.getOrNull() }
    val pages = remember(fileName) { runCatching { repo.pages(fileName) }.getOrElse { emptyList() } }
    var page by rememberSaveable(fileName) { mutableIntStateOf(0) }
    var fontSize by rememberSaveable { mutableIntStateOf(19) }
    val current = pages.getOrNull(page.coerceIn(0, (pages.size - 1).coerceAtLeast(0)))

    fun go(delta: Int) {
        page = (page + delta).coerceIn(0, (pages.size - 1).coerceAtLeast(0))
    }
    Column(Modifier.fillMaxSize().padding(horizontal = EditorialSpace.page, vertical = EditorialSpace.gutter)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text((doc?.author ?: "").uppercase().ifBlank { "OMNIREAD" }, style = EditorialType.label, color = p.accent)
                Text(
                    doc?.title ?: "Книга не найдена",
                    style = EditorialType.title,
                    color = p.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            TextButton(onClick = { fontSize = (fontSize - 1).coerceAtLeast(14) }) { Text("A−", color = p.accent) }
            TextButton(onClick = { fontSize = (fontSize + 1).coerceAtMost(28) }) { Text("A+", color = p.accent) }
        }
        Spacer(Modifier.height(8.dp))
        EditorialDivider()
        if (current != null) {
            Text(current.chapterTitle, style = EditorialType.label, color = p.inkSoft, modifier = Modifier.padding(top = 10.dp))
            // Tap zones from API #8: left third = previous page, right third = next page, centre = menu (ignored here).
            Box(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .pointerInput(page, pages.size) {
                        detectTapGestures { offset ->
                            when (TapZoneMap.actionFor(TapProfile.SOFA, offset.x, offset.y, size.width.toFloat(), size.height.toFloat())) {
                                TapAction.NEXT_PAGE -> go(1)
                                TapAction.PREV_PAGE -> go(-1)
                                else -> Unit
                            }
                        }
                    }.verticalScroll(rememberScrollState())
                    .padding(vertical = 10.dp),
            ) {
                Text(
                    current.text,
                    style =
                        EditorialType.reading.copy(
                            fontSize = fontSize.sp,
                            lineHeight = (fontSize * 1.62f).sp,
                            fontFamily = FontFamily.Serif,
                        ),
                    color = p.ink,
                )
            }
        } else {
            Text(
                "Не удалось открыть $fileName",
                style = EditorialType.body,
                color = p.inkSoft,
                modifier = Modifier.weight(1f).padding(top = 20.dp),
            )
        }
        EditorialDivider()
        Row(
            Modifier.fillMaxWidth().padding(vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            OutlinedButton(onClick = { go(-1) }, enabled = page > 0) { Text("Назад") }
            Text(
                current?.let {
                    "${it.pageInChapter + 1}/${it.pagesInChapter} гл. · ${page + 1}/${pages.size}"
                } ?: "",
                style = EditorialType.caption,
                color = p.inkSoft,
            )
            Button(
                onClick = { go(1) },
                enabled = page < pages.size - 1,
                colors = ButtonDefaults.buttonColors(containerColor = if (eink) Color.Black else p.accent, contentColor = Color.White),
                shape = if (eink) RoundedCornerShape(0.dp) else RoundedCornerShape(4.dp),
            ) { Text("Далее") }
        }
    }
}

@Composable
private fun SettingsScreen(
    einkMode: Boolean,
    onEinkChange: (Boolean) -> Unit,
    onPalette: (EditorialPalette) -> Unit,
    vm: UpdateViewModel,
    repo: BookRepository,
) {
    val p = LocalEditorialPalette.current
    val eink = LocalEInkMode.current
    val state by vm.state.collectAsState()
    var doctorReport by remember { mutableStateOf<String?>(null) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        PageHeader("Настройки", "Чтение и приложение")
        SectionTitle("ОФОРМЛЕНИЕ")
        Row(
            Modifier.fillMaxWidth().padding(horizontal = EditorialSpace.page, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text("E-Ink Turbo Mode", style = EditorialType.body.copy(fontWeight = FontWeight.SemiBold), color = p.ink)
                Text("Ч/б #FFF/#000, рамки 1 dp, без анимаций и теней (EInkTurboPolicy)", style = EditorialType.caption, color = p.inkSoft)
            }
            Switch(checked = einkMode, onCheckedChange = onEinkChange)
        }
        Row(
            Modifier.fillMaxWidth().padding(horizontal = EditorialSpace.page, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            listOf(EditorialTokens.Paper, EditorialTokens.Sepia, EditorialTokens.Oled).forEach { pal ->
                FilterChip(
                    selected = p.name == pal.name,
                    onClick = { onPalette(pal) },
                    label = { Text(pal.name, style = EditorialType.caption) },
                    colors = FilterChipDefaults.filterChipColors(selectedContainerColor = p.accentSoft, selectedLabelColor = p.ink),
                )
            }
        }
        EditorialDivider()
        Spacer(Modifier.height(8.dp))

        SectionTitle("BOOK DOCTOR (API #12)")
        Column(Modifier.fillMaxWidth().padding(horizontal = EditorialSpace.page)) {
            OutlinedButton(onClick = {
                doctorReport =
                    runCatching {
                        repo.diagnose("onegin.fb2")
                    }.getOrElse { "Ошибка: ${it.message}" }
            }, shape = if (eink) RoundedCornerShape(0.dp) else RoundedCornerShape(4.dp)) {
                Text("Диагностика встроенной книги (CP1251 FB2)")
            }
            doctorReport?.let { report ->
                Spacer(Modifier.height(8.dp))
                Text(
                    report,
                    style = EditorialType.mono,
                    color = p.ink,
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .clip(
                                if (eink) RoundedCornerShape(0.dp) else RoundedCornerShape(6.dp),
                            ).background(p.surfaceAlt)
                            .border(1.dp, p.rule)
                            .padding(12.dp),
                )
            }
        }
        EditorialDivider()
        Spacer(Modifier.height(8.dp))

        SectionTitle("ОБНОВЛЕНИЕ ПРИЛОЖЕНИЯ")
        Column(Modifier.fillMaxWidth().padding(horizontal = EditorialSpace.page)) {
            Text(
                "Установлена версия ${vm.currentVersion} · ${vm.flavorLabel} · ${vm.abiLabel}",
                style = EditorialType.caption,
                color = p.inkSoft,
            )
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    onClick = { vm.checkForUpdates() },
                    enabled =
                        state.phase != UpdateUiState.Phase.CHECKING && state.phase != UpdateUiState.Phase.DOWNLOADING,
                    shape = if (eink) RoundedCornerShape(0.dp) else RoundedCornerShape(4.dp),
                ) {
                    Icon(Icons.Filled.Refresh, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Проверить обновления")
                }
                if (state.phase == UpdateUiState.Phase.AVAILABLE ||
                    (state.phase == UpdateUiState.Phase.ERROR && state.newVersion != null)
                ) {
                    OutlinedButton(
                        onClick = { vm.downloadAndInstall() },
                        shape = if (eink) RoundedCornerShape(0.dp) else RoundedCornerShape(4.dp),
                    ) {
                        Icon(Icons.Filled.PlayArrow, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Установить ${state.newVersion ?: ""}".trim())
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            UpdateStatusPanel(state, eink)
            if (state.requiresPermission) {
                TextButton(
                    onClick = { vm.openInstallPermissionSettings() },
                ) { Text("Открыть разрешение на установку") }
            }
        }
        EditorialDivider()
        Spacer(Modifier.height(8.dp))

        SectionTitle("О ПРИЛОЖЕНИИ")
        Column(Modifier.fillMaxWidth().padding(horizontal = EditorialSpace.page, vertical = 4.dp)) {
            Text(
                "OmniRead — свободная читалка под GNU AGPLv3. 0 ₽ подписок, 0 GMS, 0 рекламы, 0 телеметрии.",
                style = EditorialType.body.copy(fontSize = 15.sp),
                color = p.ink,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                "Канал обновлений: github.com/thodstein/OmniRead/releases · проверка SHA-256 и отпечатка сертификата перед установкой. Шрифты Literata, PT Serif, Atkinson Hyperlegible, JetBrains Mono — OFL 1.1.",
                style = EditorialType.caption,
                color = p.inkSoft,
            )
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun SectionTitle(text: String) {
    val p = LocalEditorialPalette.current
    Text(
        text,
        style = EditorialType.label,
        color = p.inkSoft,
        modifier = Modifier.padding(start = EditorialSpace.page, top = 18.dp, bottom = 6.dp),
    )
}

@Composable
private fun UpdateStatusPanel(
    state: UpdateUiState,
    eink: Boolean,
) {
    val p = LocalEditorialPalette.current
    if (state.phase == UpdateUiState.Phase.IDLE) return
    val shape = if (eink) RoundedCornerShape(0.dp) else RoundedCornerShape(6.dp)
    Column(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(p.surfaceAlt)
            .border(if (eink) 1.dp else 0.5.dp, p.rule, shape)
            .padding(14.dp),
    ) {
        val icon =
            when (state.phase) {
                UpdateUiState.Phase.ERROR -> Icons.Filled.Warning
                UpdateUiState.Phase.UP_TO_DATE -> Icons.Filled.Check
                UpdateUiState.Phase.AVAILABLE -> Icons.Filled.Info
                else -> Icons.Filled.Refresh
            }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, tint = if (state.phase == UpdateUiState.Phase.ERROR) p.accent else p.ink, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(state.title, style = EditorialType.body.copy(fontWeight = FontWeight.SemiBold, fontSize = 16.sp), color = p.ink)
        }
        if (state.detail.isNotBlank()) {
            Spacer(Modifier.height(4.dp))
            Text(state.detail, style = EditorialType.caption, color = p.inkSoft)
        }
        state.progress?.let { progress ->
            Spacer(Modifier.height(10.dp))
            LinearProgressIndicator(progress = {
                progress
            }, modifier = Modifier.fillMaxWidth().height(if (eink) 2.dp else 4.dp), color = p.accent, trackColor = p.rule)
        }
        if (state.releaseNotes.isNotBlank() && state.phase != UpdateUiState.Phase.IDLE) {
            Spacer(Modifier.height(10.dp))
            Text(state.releaseNotes.take(1200), style = EditorialType.caption, color = p.inkSoft)
        }
    }
}
