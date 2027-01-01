# Анализ open-source доноров и аналогов (v1.1.0)

Цель: сверить функциональность и оформление OmniRead с лучшими открытыми читалками и сервисами, взять максимум идей и подходов, не нарушая правила проекта (0 Python, 0 GMS, Editorial Book Design, AGPLv3, живой `THIRD_PARTY_NOTICES.md`).

## Использованные доноры и аналоги

| Аналог / донор                                                               | Лицензия                     | Что изучено и внедрено в OmniRead                                                                                                                                                          |
| ---------------------------------------------------------------------------- | ---------------------------- | ------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------ |
| **KOReader**                                                                 | AGPLv3                       | Sidecar-метаданные (`*.sdr/metadata.epub.lua`): `percent_finished`, `highlight.text` → `KoreaderMigrator`; tap-зоны и жесты → `TapZoneMap`; словари StarDict/DSL → `core/translate-engine` |
| **Moon+ Reader**                                                             | closed (аналог)              | Формат backup-строк `title                                                                                                                                                                 | author | percent | quotes`→`MoonReaderMigrator`; автопрокрутка и темы чтения → `core/eink-engine`/UI |
| **ReadEra**                                                                  | closed (аналог)              | CSV-экспорт прогресса и цитат → `ReadEraMigrator`; коллекции/серии → `SeriesRadar`                                                                                                         |
| **Librera / Readium Kotlin Toolkit**                                         | GPL-3.0 / BSD-3              | Модель книги/глав (`BookDocument`, `Chapter`), формат-детектор, EPUB spine, FB2 CP1251 → `core/reader-engine`                                                                              |
| **Legado (阅读)**                                                            | GPL-3.0                      | JSON Book Sources и rule-engine (`searchUrl`, `ruleSearch`, `ruleContent`) → `core/catalog-engine` (`LegadoSourceParser`, `LegadoRuleEngine`)                                              |
| **Project Gutenberg OPDS**                                                   | public domain / OPDS         | OPDS 1.2/2.0 Atom + JSON-парсеры, шаблоны поиска, `assets/catalogs/default_opds.json` → `OpdsParser`                                                                                       |
| **Calibre-Web / COPS**                                                       | GPL-3.0                      | Идея OPDS-каталога и метапоиска по источникам → `MirrorResolver`, `SeriesRadar`                                                                                                            |
| **Foliate / foliate-js**                                                     | MIT / AGPLv3                 | Идея LAN Web-Reader и JS-рендера → Ktor LAN API (`server/omnisync-server`); статика foliate-js — следующий шаг                                                                             |
| **KOSync (koreader-sync-server)**                                            | AGPLv3                       | Протокол `/users/create`, `/users/auth`, `/sync` (PUT/GET, MD5-заголовки) → шлюз в `omnisync-server` + `KosyncProtocol`                                                                    |
| **AnkiDroid / Anki**                                                         | GPL-3.0 / AGPLv3             | Формат TSV-импорта `#separator:tab`, `#notetype`, `#deck column`, `#tags column` → `AnkiExporter`                                                                                          |
| **Obsidian**                                                                 | closed (аналог)              | YAML frontmatter заметок, wiki-ссылки, `%% omniread:id %%`-маркер → `ObsidianExporter`                                                                                                     |
| **Readwise / Reader**                                                        | closed (аналог)              | Ежедневный «Дайджест памяти», рейтинг/свежесть/голосовые заметки → `MemoryDigest`                                                                                                          |
| **Mendeley/BookxNote-подобные**                                              | —                            | Перекрёстные ссылки заметок и backlinks → `CrossLinkIndex`                                                                                                                                 |
| **Readium / epub.js**                                                        | BSD-3 / MIT                  | Модель CFI-якорей и кросс-форматной позиции → `BookIdentity.anchor`                                                                                                                        |
| **GoldenDict-ng / StarDict / DSL / Wiktionary**                              | GPL-3.0 / GPL / CC BY-SA     | Парсеры словарей `.ifo/.idx/.dict` (gzip/dictzip), DSL-теги, Kaikki JSONL → `core/translate-engine`                                                                                        |
| **LibreTranslate**                                                           | AGPL-3.0                     | REST-контракт перевода как fallback → `LibreTranslateClient`                                                                                                                               |
| **Sherpa-ONNX / whisper.cpp / RHVoice / Piper**                              | Apache-2.0 / MIT / GPL-3.0   | Контракты TTS/STT-движков, правила ударений и Unicode-регэкспы → `core/tts-engine`, `core/stt-engine`                                                                                      |
| **Bergamot / slimt, PaddleOCR / MNN**                                        | MPL-2.0 / Apache-2.0         | Контракты офлайн-перевода и OCR с честной деградацией → `core/translate-engine`                                                                                                            |
| **sqlite-vec / ONNX Runtime**                                                | MIT                          | Контракт локального векторного индекса; JVM-fallback `HashingEmbedder` + `VectorIndex`, гибридный RRF-поиск → `core/search-engine`                                                         |
| **llama.cpp / Ollama**                                                       | MIT                          | Spoiler-free ассистент, OpenAI-совместимый LAN-клиент с SSE → `core/ai-engine`                                                                                                             |
| **Readium/Obtainium/AppUpdater**                                             | BSD-3 / GPL-3.0 / Apache-2.0 | Проверка GitHub Releases, выбор ABI/flavor, SHA-256, PackageInstaller/FileProvider → `core/updater`                                                                                        |
| **Syncthing / WebDAV (Nextcloud)**                                           | MPL-2.0 / AGPL-3.0           | Контракты P2P-синхронизации, WebDAV-клиент, outbox с backoff → `core/sync-engine`                                                                                                          |
| **KOReader/Readium annotations**                                             | AGPLv3 / BSD-3               | Скрытая полка и биометрический гейт (AndroidX BiometricPrompt) → UI v1.1.0                                                                                                                 |
| **junrar**                                                                   | LGPL-2.1                     | Распаковка CBR (RAR) → `core/reader-engine` (v1.1.0)                                                                                                                                       |
| **AndroidX Glance / Media3**                                                 | Apache-2.0                   | Виджет Continue Reading, Quick Settings tile, Android Auto `MediaLibraryService` (v1.1.0)                                                                                                  |
| **AndroidX Biometric**                                                       | Apache-2.0                   | Скрытая полка по отпечатку/лицу/PIN (v1.1.0)                                                                                                                                               |
| **Google Fonts (Literata, PT Serif, Atkinson Hyperlegible, JetBrains Mono)** | OFL-1.1                      | Editorial-типографика в `assets/fonts`                                                                                                                                                     |

## Что взято в оформлении

- Editorial Book Design: книжная серифная типографика, бумажные палитры Paper/Sepia/Oled, тонкие линейки 0.5 dp, монохромный E-Ink Turbo (#FFF/#000, 1 dp рамки, без теней/анимаций).
- Quote Cards Studio: 1080×1350 вертикальные карточки с рамкой, акцентной линейкой, кавычкой-«люверсом», выключкой по ширине и подписью автора/книги — в духе Readwise/Bookmarks-карточек, но полностью в собственной редакционной эстетике.
- Виджет и плитка: минималистичная карточка «Продолжить чтение» с фирменным акцентом.

## Соблюдение лицензий

- Заимствованные идеи и форматы отражены в этом документе и `THIRD_PARTY_NOTICES.md`; фактические Maven-зависимости перечислены там же.
- Код проекта распространяется под GNU AGPLv3; сторонние библиотеки сохраняют свои лицензии; конфликтующие с AGPLv3 доноры не линкуются.

## Дополнение v1.2.0

- **foliate-js / Calibre-Web / Kobo web reader** — идеи веб-читалки: полка, вход по токену, темы, клавиатурная навигация, сохранение прогресса; реализовано собственной vanilla-JS/HTML/CSS статикой в `omnisync-server` (без сторонних библиотек).
- **Calibre / pandoc / epubify** — идея конвертера в EPUB3: SPINE/OPF/nav, XHTML-главы; реализовано `BookWriter.toEpub` с round-trip тестом.
- **SQLCipher for Android / Signal-style локальные хранилища** — идея шифрования скрытой полки; в OmniRead используется собственный AEAD-контейнер Argon2id + XChaCha20-Poly1305 (`core/hidden-shelf`), что соответствует zero-knowledge философии проекта (SQLCipher-зависимость не добавлена).
- **Android TextToSpeech / Media3 / Android Auto media apps** — идея разбиения книги на главы в browsable-дереве; `ReaderMediaService` отдаёт `root → книга → главы` (аудио-подключение TTS-движка — следующий шаг).

## Дополнение v1.3.0

- **foliate-js (MIT, pin 78914aef)** — реально вшит в LAN Web-Reader (`server/.../web/foliate/`, страница `/foliate`), как и предусмотрено списком доноров; сервер отдаёт бинарные книги через `/api/books/{id}/raw`.
- **sqlite-vec (MIT/Apache-2.0, pin 04d28bd2)** — исходники вендорены через `tools/sync-donors.sh` в `third_party/sqlite-vec/`; линковка в NDK-модуль остаётся следующим шагом.
- **Legado (GPL-3.0)** — правила `ruleSearch` применяются к реальной HTML-выдаче (`LegadoRuleEngine.search`), блоки делятся по `bookList` с учётом классов.
- **freeLib-Web / INPX** — пользовательский `.inpx` выбирается через SAF-пикер и ищется `InpxIndex`; скачанные OPDS/Legado книги сохраняются в `filesDir/books` и видны в библиотеке.
- **Android NDK/JNI аналоги (libsodium/whisper.cpp подход)** — минимальный C++ JNI-мост `libomniread_native.so` (MurmurHash3/cosine) собирается CMake в APK.

## Дополнение v1.4.0

- **sqlite-vec (MIT/Apache-2.0)** — слинкован в NDK-библиотеку `libomniread_sqlitevec.so` вместе с SQLite 3.46.1; JNI-обёртка `NativeVecBridge`/`NativeVecIndex`, таблица `vec0`, поиск по главам в UI.
- **SQLCipher for Android (BSD-3-Clause)** — заменил самописный AEAD-контейнер в UI скрытой полки: `HiddenShelfDb`, `PRAGMA cipher_version`, проверка заголовка файла (не `SQLite format 3`).
- **Android TextToSpeech (Media3/Android Auto)** — TTS-озвучка глав в `ReaderMediaService` (WAV-файлы для ExoPlayer).
- **Python-инструментарий** — `tools/update_donors.py` и `tools/fetch_models.py` (stdlib) для воспроизводимой интеграции доноров и загрузки моделей.
