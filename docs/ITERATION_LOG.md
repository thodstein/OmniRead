# Журнал итераций OmniRead

## v0.1.0-bootstrap — Шаги 0–1 (2026-12-28)

**Сделано:**

- Шаг 0.1: аудит `BodyBuildHealth` только по тулингу → `docs/BODYBUILDHEALTH_TOOLS_AUDIT.md` (commit `de1b5b60113e011c511902304574b90e98ef4c39`). Стиль/UI не изучались и не переносились.
- Шаг 0.2: `tools/env-doctor.ps1` / `.sh`, ревизия среды и MCP/плагинов → `docs/AGENT_TOOLKIT_REGISTRY.md` §6, `docs/AGENTS_MEMORY.md`.
- Шаг 0.3–0.4: `AGENTS.md`, 7 правил в `.agent/rules/`, 15 базовых навыков + 5 собственных в `.agent/skills/`, 13 базовых инструментов + 5 дополнительных в `tools/` (+ Rust `tools/omni-guard`), реестр `docs/AGENT_TOOLKIT_REGISTRY.md`.
- Шаг 1.1: публичный репозиторий `thodstein/OmniRead`, `LICENSE` (AGPLv3), `README.md`, `THIRD_PARTY_NOTICES.md`, `docs/API_CONTRACTS.md` (все 13 контуров).
- Шаг 1.2: `third_party/donors.json` (45 доноров, пины коммитов), `assets/`: шрифты OFL (4 семейства), TeX-переносы (10 языков), 5 CC0-лупов, OPDS/Legado каталоги, правила TTS RU, `models_manifest.json`, `ASSETS_MANIFEST.json` (SHA-256).
- Шаг 1.3: `.github/workflows/ci.yml`, `release.yml`, `sync-catalogs.yml`; `tools/policy-guard.sh` + Rust `omni-guard`; детерминированная подпись (`tools/setup-signing.sh` / `.ps1`).
- Шаг 1.4: Android-проект (Gradle 8.14.3, AGP 8.13.0, Kotlin 2.2.20, Compose BOM 2025.12.01), Editorial Material 3 UI + E-Ink Turbo, flavors `full`/`einkLite`/`universal`, `core/updater` (API #7) + кнопка обновления в Настройках, релиз `v0.1.0-bootstrap`.

**Статус API:** #7 — реализован (JVM-ядро + Android `ApkInstaller`); #1–#6, #8–#13 — контракты зафиксированы в `docs/API_CONTRACTS.md`, модули будут добавлены в итерациях ниже.

---

## v1.4.0 — Итерация 9 (2027-01-02)

**Сделано:**
- Python разрешён в инструментах: AGENTS.md (правило 3), `.agent/rules/01-no-python-no-gms.md`, Rust `omni-guard` (удалены Python-проверки, release `opt-level=1`/`lto=false`), добавлены `tools/update_donors.py` (pinned extras + интеграция + lock + check/status/sync) и `tools/fetch_models.py` (SHA-256, tar.bz2).
- Конвейер интеграции доноров: `tools/donor_integration.json` + `third_party/integration.lock.json`; foliate-js (17 файлов), sqlite-vec (8 файлов), SQLite amalgamation 3.46.1 (3 файла, SHA-256 pinned) — 28 файлов под контролем хешей; `python tools/update_donors.py --check` PASS.
- `libomniread_sqlitevec.so` (CMake/NDK): SQLite + sqlite-vec + JNI (`sqlite_vec_jni.cpp`), Kotlin `NativeVecBridge`/`NativeVecIndex` (persistent vec0 `vec_items`), поиск в UI использует нативный индекс и показывает `vec_version`/SQLite/расстояния.
- SQLCipher: `net.zetetic:sqlcipher-android:4.7.2` + `androidx.sqlite:sqlite`, `HiddenShelfDb` (PRAGMA cipher_version, таблица hidden_books, проверка заголовка файла), панель «Скрытая полка (SQLCipher + биометрия)».
- Android Auto TTS: `ReaderMediaService` синтезирует главы через Android TextToSpeech в WAV и отдаёт playable MediaItem `chapter:N` для ExoPlayer.
- Гейты: `./gradlew test :app:assembleFullDebug` — все тесты зелёные; APK с `libomniread_native.so`, `libomniread_sqlitevec.so`, `libsqlcipher.so`; `policy-guard.sh` PASS (669 файлов); `test-apis.sh` PASS (13 API); `verify-assets.sh` PASS (34); `update_donors.py --check` PASS (3 донора/28 файлов).

---

## v1.3.0 — Итерация 8 (2027-01-01)

**Сделано:**
- Вендоринг доноров: `tools/sync-donors.sh` скачал pinned-коммиты `foliate-js` и `sqlite-vec`; foliate-js (15 файлов, MIT) вшит в `server/omnisync-server/src/main/resources/web/foliate/` и отдаётся маршрутами `/foliate`, `/foliate-reader.js`, `/foliate/{name...}`; добавлен бинарный `GET /api/books/{id}/raw` с Bearer-аутентификацией.
- NDK/JNI: `app/src/main/cpp/omniread_native.cpp` + CMake, собранная `libomniread_native.so` (murmur3, cosine, version) для 4 ABI; `NativeBridge` с JVM-fallback и `NativeBridgeTest` (2); NDK 28.2/CMake 3.22.1 добавлены в ci.yml/release.yml.
- Каталог (API #1) в UI: `LegadoRuleEngine.search` + улучшенный `extract` (классы, void-теги), `CatalogSearchTest` (2); в панели «Каталог» — Legado-поиск по живой выдаче, выбор `.inpx` через SAF и токенный поиск, скачивание OPDS/Legado книг в `filesDir/books`; `BookRepository` читает пользовательские файлы вместе с assets.
- Гейты: `./gradlew test :app:assembleFullDebug` — все тесты зелёные (108 уникальных), APK с нативными `.so` собирается; `test-apis.sh` PASS (13 API); `policy-guard.sh` PASS (605 файлов); `verify-assets.sh` PASS (34).

---

## v1.2.0 — Итерация 7 (2026-12-30)

**Сделано:**
- LAN Web-Reader в `server/omnisync-server/src/main/resources/web/` (index.html, reader.css, reader.js): вход OmniID, полка `/api/books`, чтение с очисткой FB2/EPUB, пагинация, 4 темы, шрифт, клавиатура, автосохранение/восстановление прогресса через `GET/PUT /api/progress/{id}`. `LanReaderTest` (2).
- `core/reader-engine`: `BookWriter.toEpub` — собственный EPUB3-конвертер (mimetype STORED, container.xml, OPF, nav.xhtml, XHTML-главы, экранирование). `ConverterTest` (2).
- `core:hidden-shelf`: шифрованная скрытая полка `HiddenShelfCrypto` (Argon2id + XChaCha20-Poly1305, MAGIC AAD), `HiddenBook`, `HiddenShelfFile` (атомарная запись, add/remove). `HiddenShelfTest` (4).
- UI: панели «Речь (TTS)» (правила default_ru.json, диалоги/голоса, план и WAV), «STT и команды» (VoiceCommandMatcher + AudioToBookExporter MD/EPUB), «Перевод» (словарь + LibreTranslate через собственный HttpURLConnection-транспорт), кнопка EPUB3 в «Экспорте»; скрытая полка реально шифрует файл и открывается по биометрии.
- Android Auto: `ReaderMediaService` отдаёт дерево root→книга→главы (BookParser встроенного FB2); MainActivity/OmniReadApp обрабатывают `open_reader` из виджета/плитки.
- Гейты: `./gradlew test :app:assembleFullDebug` — 104 теста OK; `test-apis.sh` PASS (13 API); `policy-guard.sh` PASS (201 файл); `verify-assets.sh` PASS (34).

---

## v1.1.0 — Итерация 6 (2026-12-30)

**Сделано:**

- `core/quote-cards` — Quote Cards Studio (фича #30): SVG-карточки 1080×1350, 5 тем включая монохром e-ink, автоподбор кегля, переносы/выключка, экранирование, share-текст, имена файлов. 5 тестов.
- `core/reader-engine`: MOBI/AZW3 (PalmDB + PalmDOC + LZ77 + EXTH + кодировки + главы по pagebreak), CBR через junrar (LGPL, temp-каталог, натуральная сортировка); корректная детекция azw3. 4 теста (`MobiFormatTest`).
- `server/omnisync-server`: персистентность `OmniSyncStore` в JSON-файл (`OMNISYNC_DATA`), атомарная запись, загрузка пользователей/vault/сессий/KOSync/книг/заметок/прогресса, устойчивость к порче файла. `ServerPersistenceTest`.
- Android UI: вкладка «Инструменты» — Поиск (RRF), Словарь/VocabBuilder, Spoiler-free ассистент, Quote Cards с WebView-превью и шарингом SVG, Экспорт (ZIP/Anki/Obsidian), OmniID (RecoveryKey + pairing), Каталог (OPDS по сети), Скрытая полка (BiometricPrompt).
- Android-интеграции: Glance-виджет (`ReaderWidget`), Quick Settings tile (`ReaderTileService`), Media3 `MediaLibraryService` (`ReaderMediaService`) для Android Auto, `MainActivity` на FragmentActivity, новые разрешения/сервисы/ресивер и `widget_initial.xml`.
- Документы: `docs/OPENSOURCE_ANALOGS_v1.1.md` (анализ доноров и GitHub-аналогов), `THIRD_PARTY_NOTICES.md` (junrar/Glance/Media3/Biometric/Guava), `docs/releases/v1.1.0.md`.
- Гейты: `./gradlew test :app:assembleFullDebug` — 96 тестов OK; `test-apis.sh` PASS (13 API); `policy-guard.sh` PASS (193 файла); `verify-assets.sh` PASS (34).

---

## v1.0.0 — Итерация 5 (2026-12-29)

**Сделано:**

- `core/database` (API #10): BookIdentity (sha256/fuzzy/anchor), BackupWriter/Reader (ZIP schema 1, строгий отказ чужих архивов), ObsidianExporter (YAML frontmatter + группировка по книгам + обратный парсер), AnkiExporter (TSV/JSON + парсер), Koreader/MoonReader/ReadEra-миграторы, StorageAutopilot. 6 тестов.
- `core/search-engine` (API #11): HashingEmbedder (FNV-1a, униграммы/триграммы/биграммы), VectorIndex (косинус), LexicalIndex (BM25-lite), HybridSearch (RRF), EntityExtractor + SpoilerFilter (глоссарий/карта глав до позиции чтения), MemoryDigest, CrossLinkIndex. 6 тестов.
- Гейты: `./gradlew test` — 104 теста OK; `test-apis.sh` — PASS (13 API circuits, 0 PENDING); `policy-guard.sh` PASS (179 файлов); `verify-assets.sh` PASS (34 записи).
- Релиз v1.0.0: `OmniRead-arm64-v8a.apk`, `OmniRead-eink-lite.apk`, `OmniRead-universal.apk`, `omnisync-server.zip`, `SHA256SUMS.txt`.

**Честные ограничения:** нативные JNI `.so` (Sherpa-ONNX, whisper.cpp, RHVoice, Bergamot, PaddleOCR, llama.cpp, sqlite-vec), UI-экраны каталога/TTS/STT/перевода/ассистента/OmniID, Android Auto `MediaLibraryService`, Glance-виджет, Quote Cards Studio, биометрическая полка, персистентность OmniSyncStore, PDF/DJVU/MOBI/AZW3/CBR-нативные движки — следующие шаги.

---

## v0.5.0 — Итерация 4 (2026-12-29)

**Сделано:**

- `core/translate-engine` (API #4): StarDict (ifo/idx/dict, gzip/dictzip, 32/64-bit offsets), DSL, Wiktionary JSONL, DictionaryStore, VocabBuilder (статусы/контексты/частотность/% понятности), DictionaryTranslator, LibreTranslate-клиент, FallbackTranslator, TranslationCache (LRU), ParallelReader; OcrEngine-контракт с честной недоступностью. 5 тестов.
- UI-интеграция: `BookRepository` + встроенный `app/src/main/assets/books/onegin.fb2` (windows-1251); «Библиотека» показывает реальные метаданные; «Читалка» — постраничный текст из reader-engine, 9-зонные тапы (`TapZoneMap`), кегль, счётчик страниц; Настройки → Book Doctor (диагностика CP1251 FB2).
- Гейты: policy-guard PASS, app compile/unit tests OK; `test-apis.sh` — 10/12, PENDING: API #10 (database), #11 (search).

---

## v0.4.0 — Итерация 3 (2026-12-29)

**Сделано:**

- `core/tts-engine` (API #2): TTS-правила с Unicode `\b` (фикс кириллицы), диалоги и голоса, караоке-таймлайн, протокол Edge-TTS (config/SSML/бинарные фреймы/word boundaries), Smart Rewind state machine (ducking/откат 5 с), WAV-экспорт и план глав, VoiceCatalog (einkLite без Sherpa-ONNX). 7 тестов.
- `core/stt-engine` (API #3): VAD 16 кГц (энергия+ZCR), 9 голосовых команд со слотами, Whispersync-выравнивание, Audio-to-Book в Markdown и EPUB3 (собственный ZIP-writer), NativeSttEngine-адаптер с честной деградацией. 5 тестов.
- `core/ai-engine` (API #9): SpoilerGuard (контекст только до позиции + проверка futureProbes), PromptBuilder (пересказ/персонажи/вопрос), OpenAI-совместимый LAN-клиент (models/chat + SSE), AssistantService (local → LAN, всегда spoiler-guard). 6 тестов.
- Гейты: policy-guard PASS, JVM-тесты зелёные; `test-apis.sh` — 9/12 модулей, PENDING: translate, database, search.

---

## v0.3.0 — Итерация 2 (2026-12-29)

**Сделано:**

- `core/catalog-engine` (API #1): OPDS 1.2/2.0 парсеры, Legado JSON Book Sources + rule engine, `.inpx` ZIP-индекс с токенным поиском, `MirrorResolver` (cooldown/health), `SeriesRadar`, `DohCodec` (RFC 8484). 7 тестов.
- `core/sync-engine` (API #5–6): HLC, LWW, add-wins OR-Set (observed-remove), `ProgressMerger` (порог 0.5%, «Машина времени» 20 позиций, конфликт-баннер), KOSync-протокол, WebDAV-клиент, `SyncOutbox` с backoff, `SessionStore`/`LanApi`. 8 тестов.
- `core/auth-sync` (API #13): Argon2id (BouncyCastle), HKDF-SHA256, собственная реализация XChaCha20-Poly1305 (тест-вектор RFC 8439), `OmniId.deriveKeys` (AuthKey/VaultKey/AuthProof), `VaultEnvelope`/`VaultClient`/`InMemoryVaultBackend`, `RecoveryKey` (24 слова), `PairingPayload` (QR TTL 120 c). 7 тестов.
- `server/omnisync-server` (Kotlin Ktor CIO): zero-knowledge auth (register/login/refresh с ротацией), vault PUT/GET/list, сессии, шлюз KOSync (`/kosync/users/create|auth`, `/kosync/sync`), LAN Web-Reader API (`/api/health`, `/api/auth/login`, `/api/books`, `/api/upload`, `/api/books/{id}/file`, `/api/progress/{id}`, `/api/notes`). 2 интеграционных сценария `testApplication`; в релизе — `omnisync-server.zip`.
- `settings.gradle.kts` дополнен модулями; release.yml собирает сервер из корневого Gradle.
- Гейты: policy-guard PASS, JVM-тесты зелёные, `test-apis.sh` — 6 из 12 API-модулей готовы, 6 PENDING (итерации 3–5).

---

## v0.2.0 — Итерация 1 (в работе, 2026-12-28)

**Цель по ТЗ:** E-Ink Turbo Mode и `E-Ink EPD, Stylus & Keys API` (№1, №27, №38), всеядный ридер и PDF/DJVU Reflow (№2), типографика/переносы (№11), автопрокрутка (№10), жесты и защита зрения (№19), комиксы/техкниги (№12), Multi-Book Tabs (№29), Book Doctor (№32).

**Сделано в этой итерации (ядро, JVM-тесты):**

- `core/eink-engine` (API #8): `EInkTurboPolicy` (монохром #FFF/#000, рамки 1 dp, 0 анимаций, анти-гостинг каждые N страниц), 9 зон тапа (`TapZoneMap`, профили ONE_HAND/SOFA/TREADMILL), маппинг аппаратных кнопок/медиа/BT-кликеров (`KeyEventMapper`), сглаживание штрихов стилуса и PDF-overlay content stream (`PdfAnnotationLayer`), Reflection-детект OEM EPD-адаптеров с fallback на `GenericEpdAdapter`.
- `core/utility-engine` (API #12): `BookDoctor` (детект UTF-8/BOM/CP1251/KOI8-R/CP866 + учёт XML-декларации, транскодирование в UTF-8, чистка управляющих символов, ремонт XML-сущностей и незакрытых тегов), `TocGenerator` (HTML h1–h3 и текстовые «Глава/Часть/Chapter/Part», внедрение `<nav id="toc">`), `AmbientMixer` (5 лупов, ducking −12 дБ), `SmartContextEngine` (BT/ночь/Wi-Fi правила), `HealthConsole` (санитизация логов, RTF).
- `core/reader-engine`: `FormatDetector`, парсеры `FB2` (CP1251/KOI8-R, главы, автор, title), `FB2.ZIP` (потоково из ZIP), `TXT/MD`, `DOCX` (заголовки → главы), `EPUB` (container→OPF→spine→главы), `CBZ/CBT` (натуральная сортировка страниц), `PdfTextExtractor` (несжатые и FlateDecode потоки, `Tj`/`TJ`, явный отказ для сканов → OCR), `Reflow` (колонки, дефис-переносы). DJVU/MOBI/AZW3/CBR детектируются и честно делегируются нативному адаптеру `full`.
- Тесты: `EInkContractTest` (6), `UtilityContractTest` (6), `ReaderContractTest` (8).

**Ещё не сделано в v0.2.0 (честно):** подключение ридера/Book Doctor/E-Ink-политики к Compose-UI (экраны библиотеки/читалки пока на демо-данных), нативные парсеры DJVU/MOBI/AZW3/CBR, PDF-слой записи в файл, автопрокрутка и жесты в UI, Multi-Book Tabs в UI, распаковка `.fb2.zip` из внешних хранилищ. Будет дополнено следующими коммитами.

**Итерации далее (v0.3.0 … v1.0.0):** API #1, #2–#6, #9–#11, #13 и остальные фичи — по плану `docs/API_CONTRACTS.md`; записи будут добавляться с фактическим перечнем сделанного и результатами `policy-guard` / `test-apis` / `./gradlew test`.
