package com.omniread.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.omniread.app.ui.theme.EditorialPalette
import com.omniread.app.ui.theme.EditorialSpace
import com.omniread.app.ui.theme.EditorialTokens
import com.omniread.app.ui.theme.EditorialType
import com.omniread.app.ui.theme.LocalEInkMode
import com.omniread.app.ui.theme.LocalEditorialPalette
import com.omniread.app.ui.theme.OmniReadTheme
import com.omniread.app.updater.UpdateUiState
import com.omniread.app.updater.UpdateViewModel

private data class ShelfBook(
    val title: String,
    val author: String,
    val progress: Int,
    val note: String,
)

private val demoShelf =
    listOf(
        ShelfBook("Евгений Онегин", "Александр Пушкин", 42, "Глава третья · письмо Татьяны"),
        ShelfBook("Война и мир. Том I", "Лев Толстой", 17, "Часть первая · салон Анны Павловны"),
        ShelfBook("Преступление и наказание", "Фёдор Достоевский", 68, "Часть четвёртая · Порфирий Петрович"),
        ShelfBook("Pride and Prejudice", "Jane Austen", 8, "Chapter 6 · Netherfield"),
    )

private val readerPages =
    listOf(
        """Мороз и солнце; день чудесный!
Ещё ты дремлешь, друг прелестный —
Пора, красавица, проснись:
Открой сомкнуты негой взоры
Навстречу северной Авроры,
Звездою севера явись!

Вечор, ты помнишь, вьюга злилась,
На мутном небе мгла носилась;
Луна, как бледное пятно,
Сквозь тучи мрачные желтела,
И ты печальная сидела —
А нынче… погляди в окно:

Под голубыми небесами
Великолепными коврами,
Блестя на солнце, снег лежит;
Прозрачный лес один чернеет,
И ель сквозь иней зеленеет,
И речка подо льдом блестит.""",
        """Вся комната янтарным блеском
Озарена. Весёлым треском
Трещит затопленная печь.
Приятно думать у лежанки.
Но знаешь: не велеть ли в санки
Кобылку бурую запречь?

Скользя по утреннему снегу,
Друг милый, предадимся бегу
Нетерпеливого коня
И навестим поля пустые,
Леса, недавно столь густые,
И берег, милый для меня.""",
    )

private enum class Tab(
    val title: String,
    val icon: ImageVector,
) {
    LIBRARY("Библиотека", Icons.Filled.Home),
    READER("Читалка", Icons.Filled.List),
    SETTINGS("Настройки", Icons.Filled.Settings),
}

@Composable
fun OmniReadApp(updateViewModel: UpdateViewModel = viewModel()) {
    var einkMode by rememberSaveable { mutableStateOf(false) }
    val systemDark = isSystemInDarkTheme()
    var paletteName by rememberSaveable {
        mutableStateOf(if (systemDark) EditorialTokens.Oled.name else EditorialTokens.Paper.name)
    }
    val palette: EditorialPalette = EditorialTokens.all.firstOrNull { it.name == paletteName } ?: EditorialTokens.Paper
    OmniReadTheme(einkMode = einkMode, palette = palette) {
        val p = LocalEditorialPalette.current
        val eink = LocalEInkMode.current
        var tab by rememberSaveable { mutableStateOf(Tab.LIBRARY) }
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
                                androidx.compose.material3.NavigationBarItemDefaults.colors(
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
                    Tab.LIBRARY -> LibraryScreen()
                    Tab.READER -> ReaderScreen()
                    Tab.SETTINGS ->
                        SettingsScreen(
                            einkMode = einkMode,
                            onEinkChange = {
                                einkMode = it
                                if (it) paletteName = EditorialTokens.EInk.name
                            },
                            palette = p,
                            onPalette = {
                                paletteName = it.name
                                if (it != EditorialTokens.EInk) einkMode = false
                            },
                            vm = updateViewModel,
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
        if (subtitle != null) {
            Spacer(Modifier.height(6.dp))
            Text(subtitle, style = EditorialType.body.copy(fontSize = 15.sp), color = p.inkSoft)
        }
    }
}

@Composable
private fun EditorialDivider() {
    val p = LocalEditorialPalette.current
    val eink = LocalEInkMode.current
    HorizontalDivider(thickness = if (eink) 1.dp else 0.5.dp, color = p.rule)
}

@Composable
private fun LibraryScreen() {
    val p = LocalEditorialPalette.current
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        PageHeader("OmniRead · Bootstrap", "Библиотека", "Демо-полка для проверки вёрстки. Движок импорта форматов подключается в v0.2.0.")
        EditorialDivider()
        Text(
            "ПРОДОЛЖИТЬ",
            style = EditorialType.label,
            color = p.inkSoft,
            modifier = Modifier.padding(start = EditorialSpace.page, top = 20.dp, bottom = 4.dp),
        )
        demoShelf.forEach { book ->
            Column(Modifier.fillMaxWidth().clickable { }.padding(horizontal = EditorialSpace.page, vertical = 14.dp)) {
                Row(verticalAlignment = Alignment.Top) {
                    Box(
                        Modifier
                            .size(
                                width = 42.dp,
                                height = 60.dp,
                            ).clip(if (LocalEInkMode.current) RoundedCornerShape(0.dp) else RoundedCornerShape(3.dp))
                            .background(p.surfaceAlt)
                            .border(1.dp, p.rule),
                        contentAlignment = Alignment.Center,
                    ) { Text(book.author.first().toString(), style = EditorialType.title, color = p.accent) }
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
                        Text("${book.author} · ${book.progress}%", style = EditorialType.caption, color = p.inkSoft)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            book.note,
                            style = EditorialType.caption.copy(fontStyle = FontStyle.Italic),
                            color = p.inkSoft,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(Modifier.height(8.dp))
                        LinearProgressIndicator(
                            progress = { book.progress / 100f },
                            modifier = Modifier.fillMaxWidth().height(if (LocalEInkMode.current) 1.dp else 2.dp),
                            color = p.accent,
                            trackColor = p.rule,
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
private fun ReaderScreen() {
    val p = LocalEditorialPalette.current
    val eink = LocalEInkMode.current
    var page by rememberSaveable { mutableIntStateOf(0) }
    var fontSize by rememberSaveable { mutableIntStateOf(20) }
    Column(Modifier.fillMaxSize().padding(horizontal = EditorialSpace.page, vertical = EditorialSpace.gutter)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Column {
                Text("А. С. ПУШКИН", style = EditorialType.label, color = p.accent)
                Text("Зимнее утро", style = EditorialType.title, color = p.ink)
            }
            Row {
                TextButton(onClick = { fontSize = (fontSize - 1).coerceAtLeast(15) }) { Text("A−", color = p.accent) }
                TextButton(onClick = { fontSize = (fontSize + 1).coerceAtMost(28) }) { Text("A+", color = p.accent) }
            }
        }
        Spacer(Modifier.height(10.dp))
        EditorialDivider()
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(vertical = 16.dp)) {
            Text(
                readerPages[page],
                style =
                    EditorialType.reading.copy(
                        fontSize = fontSize.sp,
                        lineHeight = (fontSize * 1.62f).sp,
                        fontFamily = androidx.compose.ui.text.font.FontFamily.Serif,
                    ),
                color = p.ink,
            )
        }
        EditorialDivider()
        Row(
            Modifier.fillMaxWidth().padding(vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            OutlinedButton(onClick = { page = (page - 1).coerceAtLeast(0) }, enabled = page > 0) { Text("Назад") }
            Text("стр. ${page + 1} из ${readerPages.size}", style = EditorialType.caption, color = p.inkSoft)
            Button(
                onClick = { page = (page + 1).coerceAtMost(readerPages.lastIndex) },
                enabled = page < readerPages.lastIndex,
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
    palette: EditorialPalette,
    onPalette: (EditorialPalette) -> Unit,
    vm: UpdateViewModel,
) {
    val p = LocalEditorialPalette.current
    val eink = LocalEInkMode.current
    val state by vm.state.collectAsState()
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        PageHeader("Настройки", "Чтение и приложение", null)

        SectionTitle("ОФОРМЛЕНИЕ")
        Row(
            Modifier.fillMaxWidth().padding(horizontal = EditorialSpace.page, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text("E-Ink Turbo Mode", style = EditorialType.body.copy(fontWeight = FontWeight.SemiBold), color = p.ink)
                Text("Ч/б #FFF/#000, рамки 1 dp, без анимаций и теней", style = EditorialType.caption, color = p.inkSoft)
            }
            Switch(checked = einkMode, onCheckedChange = onEinkChange)
        }
        Row(
            Modifier.fillMaxWidth().padding(horizontal = EditorialSpace.page, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            listOf(EditorialTokens.Paper, EditorialTokens.Sepia, EditorialTokens.Oled).forEach { pal ->
                FilterChip(
                    selected = palette.name == pal.name && !einkMode,
                    onClick = { onPalette(pal) },
                    label = { Text(pal.name, style = EditorialType.caption) },
                    colors = FilterChipDefaults.filterChipColors(selectedContainerColor = p.accentSoft, selectedLabelColor = p.ink),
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
                    enabled = state.phase != UpdateUiState.Phase.CHECKING && state.phase != UpdateUiState.Phase.DOWNLOADING,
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
                TextButton(onClick = { vm.openInstallPermissionSettings() }) { Text("Открыть разрешение на установку") }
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
                "Канал обновлений: github.com/thodstein/OmniRead/releases · проверка SHA-256 (SHA256SUMS.txt) и подписи сертификата перед установкой.",
                style = EditorialType.caption,
                color = p.inkSoft,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                "Автор иконки и шрифтов интерфейса: собственные материалы OmniRead; шрифты Literata, PT Serif, Atkinson Hyperlegible, JetBrains Mono — OFL 1.1.",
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
                UpdateUiState.Phase.DOWNLOADING -> Icons.Filled.Refresh
                UpdateUiState.Phase.CHECKING -> Icons.Filled.Refresh
                else -> Icons.Filled.Info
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
        val progress = state.progress
        if (progress != null) {
            Spacer(Modifier.height(10.dp))
            LinearProgressIndicator(progress = {
                progress
            }, modifier = Modifier.fillMaxWidth().height(if (eink) 2.dp else 4.dp), color = p.accent, trackColor = p.rule)
        }
        if (state.releaseNotes.isNotBlank() &&
            (
                state.phase == UpdateUiState.Phase.AVAILABLE ||
                    state.phase == UpdateUiState.Phase.ERROR ||
                    state.phase == UpdateUiState.Phase.DOWNLOADING
            )
        ) {
            Spacer(Modifier.height(10.dp))
            Text(state.releaseNotes.take(1200), style = EditorialType.caption, color = p.inkSoft)
        }
    }
}
