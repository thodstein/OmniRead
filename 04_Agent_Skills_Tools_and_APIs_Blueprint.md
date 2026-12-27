# Стек навыков агента, инструментов и самостоятельно разрабатываемых API (OmniRead Blueprint v1.3 FINAL)

Этот документ задаёт **обязательный инженерный арсенал**, который AI-агент должен создать и настроить **до написания основного кода приложения**, дополнив его:
1. проверенными навыками и инструментами из `https://github.com/thodstein/BodyBuildHealth` (**строго БЕЗ копирования визуального стиля!**);
2. собственными дополнительными навыками и инструментами, которые агент подберёт самостоятельно под обнаруженные технические задачи.

> **Жёсткое правило:** все навыки, скрипты, инструменты, утилиты сборки, сервер синхронизации и API создаются **БЕЗ Python** (Bash, PowerShell, Gradle Kotlin DSL, Kotlin CLI, CMake, Rust, GitHub Actions YAML).

---

## ЧАСТЬ 1. Обязательный список навыков агента (15 Skills в `.agent/skills/`)

| № | Папка навыка (`SKILL.md`) | Назначение и ключевые правила |
|---|---|---|
| **1** | `editorial-book-ui-compose` | **Собственный книжный стиль OmniRead (НЕ стиль BodyBuildHealth!):** типографика Material 3, бумажные/сепия/OLED-темы, Multi-Book Tabs, Quote Cards на `Canvas`, 0 GMS. |
| **2** | `eink-turbo-and-epd` | Профиль `einkLite`: `LocalIsEInkMode`, 0 анимаций/теней, `#000`/`#FFF`, рамки `1.dp`, Reflection EPD-адаптеры (Boox/Meebook/Bigme), low-latency стилус, 9 зон тапа и Bluetooth-кликеры. |
| **3** | `ndk-jni-native-bridge` | Сборка C/C++ и Rust (`NDK`, `CMake`, `cargo-ndk`), **единая разделяемая `libonnxruntime.so`** без дублей символов, Gradle Product Flavors (`full` vs `einkLite`), strip + LTO. |
| **4** | `book-parsers-and-reflow` | `Readium Kotlin`, скоростной `FB2/FB2.ZIP`, `MuPDF/DjVuLibre`, `MOBI/AZW3/CBZ/DOCX`, PDF Reflow, PDF-слои аннотаций, TeX-переносы, чтение из ZIP. |
| **5** | `catalog-opds-legado-inpx` | OPDS 1.2/2.0, JSON Book Sources (`Legado`), `.inpx` (600k+ книг), Series & Author Radar, резолвер зеркал, DoH и SOCKS5/HTTP-прокси. |
| **6** | `offline-tts-and-audio-pipeline` | 4-уровневый TTS (`Sherpa-ONNX` с готовыми ONNX-весами без Python, `RHVoice`, `Edge-TTS` WS, Android TTS): PCM `AudioTrack`, караоке, диалоги, regex-ударения, Ambient Mixer, M4B/OPUS. |
| **7** | `offline-stt-and-voice-commands` | `whisper.cpp` + `sherpa-onnx` streaming ASR: 16 kHz PCM, VAD, диктовка заметок, голосовой поиск, команды, Whispersync и `Audio-to-Book` (лекции/подкасты → EPUB/MD). |
| **8** | `offline-translate-ocr-dictionaries` | `Bergamot/slimt` (офлайн-перевод), `PaddleOCR/MNN`, парсеры `StarDict`/`MDict`/`DSL`/`Wiktionary`, Vocabulary Builder (% понятности книги) и параллельный перевод. |
| **9** | `self-built-apis-and-ktor-lan` | Собственный `Ktor CIO` LAN Web-Reader (REST/WS + `foliate-js`), `KOSync`, `WebDAV`, `SMB`, локальный OpenAI-compat LAN клиент (Ollama/LM Studio). |
| **10** | `github-releases-and-autoupdate` | Детерминированная единая подпись release keystore, CI/CD `release.yml`, матрица `arm64-v8a` / `eink-lite` / `universal`, `SHA256SUMS.txt`, зеркало `models-v1`, автообновление по 1 кнопке с проверкой сертификата. |
| **11** | `local-db-fts5-crypto-migration` | `Room` + `FTS5` + `SQLCipher`, каноническая идентификация книг (`SHA-256` + fuzzy `author+title`), Storage Autopilot, 1-click `.zip` бэкап, миграторы `KOReader`/`Moon+`/`ReadEra`. |
| **12** | `qa-testing-and-zero-regression` | Приёмка итераций: тесты парсеров и всех 13 API, контроль ОЗУ (`<100 МБ` для `einkLite`), блокировка Python/GMS, лицензионный аудит AGPLv3 и `THIRD_PARTY_NOTICES.md`. |
| **13** | `android-auto-and-context-automation` | GMS-free Android Auto через `Media3 MediaLibraryService` (без Play Store gatekeeping), Audio Focus Ducking + Smart Rewind, автопрофили BT/время/Wi-Fi, `Glance`-виджет, плитка шторки, Помодоро-таймер. |
| **14** | `local-rag-vector-search-and-book-doctor` | `sqlite-vec` + общий `ONNX Runtime` (Local RAG), спойлер-фри глоссарий, Readwise-дайджест, `Book Doctor` (`juniversalchardet`, ремонт XML, авто-TOC) и консоль самодиагностики. |
| **15** | `omniid-e2ee-auth-and-multidevice-sync` *(НОВОЕ в v1.3)* | Архитектура единого аккаунта **OmniID (Логин + Пароль)**: `Argon2id` + `XChaCha20-Poly1305` (libsodium), GitHub Sync Vault, автономный `server/omnisync-server` (Kotlin Ktor/Rust, JWT + WS + KOSync), WebDAV E2EE, QR-пейринг (`zxing-cpp`), CRDT/LWW-слияние конфликтов и Recovery Key. |

---

## ЧАСТЬ 2. Обязательный список инструментов и скриптов (13 Tools в `tools/` и CI — БЕЗ Python)

| № | Инструмент / Скрипт | Технология | Что делает |
|---|---|---|---|
| **1** | `tools/env-doctor.sh` / `.ps1` | Bash / PowerShell | Проверка `git`, `gh`, JDK, Gradle, Android SDK/NDK, CMake, Ninja, `cargo-ndk`, `adb`. |
| **2** | `tools/sync-donors.sh` | Bash + Git | Клонирование/обновление `third_party/` и автогенерация `THIRD_PARTY_NOTICES.md` (AGPLv3). |
| **3** | `tools/build-models-manifest.sh` | Bash + `gh` + `sha256sum` | Загрузка **готовых** ONNX/GGML/Bergamot весов (0 Python), расчёт SHA-256, публикация в `models-v1`. |
| **4** | `tools/validate-catalogs.kts` | Kotlin Script | Проверка HTTP/XML/JSON доступности всех бесплатных OPDS и JSON Book Sources (также в CI). |
| **5** | `tools/build-native-libs.sh` | CMake + Ninja + `cargo-ndk` | Детерминированная сборка `.so` с единым `libonnxruntime.so` под `full` и `einkLite`. |
| **6** | `.github/workflows/release.yml` + `tools/release.sh` | GitHub Actions + Gradle | Подпись и публикация `arm64-v8a`, `eink-lite`, `universal` APK, бинарника `omnisync-server` и `SHA256SUMS.txt`. |
| **7** | `tools/profile-eink.sh` | `adb` + `dumpsys` | Замер пика ОЗУ (`<100 МБ`), времени холодного старта и 0 анимаций в E-Ink режиме. |
| **8** | `tools/policy-guard.sh` | Bash + Gradle Check | Жёсткий CI-гейт: блокировка любых `.py` файлов, `com.google.android.gms.*`, Firebase и дублей `.so`. |
| **9** | `tools/test-apis.sh` | Kotlin + Ktor Test | Контрактные автотесты всех 13 API (включая E2EE-вход OmniID, слияние конфликтов и `omnisync-server`). |
| **10** | `tools/test-formats.kts` | Kotlin + JUnit | Корпусный тест парсеров и Book Doctor на эталонных и битых файлах (`CP1251 FB2`, `EPUB3`, `PDF`, `DJVU`, `CBZ`). |
| **11** | `gradle/libs.versions.toml` + `detekt` / `ktlint` | Gradle Kotlin DSL | Единый каталог версий и статический анализ Kotlin/Compose. |
| **12** | CLI & MCP Config | `gh`, `git/fs/adb` MCP | Конфигурация плагинов среды для автономной работы агента. |
| **13** | `tools/setup-signing.sh` *(НОВОЕ в v1.3)* | Bash + `keytool` + `gh` | Однократная генерация надёжного release keystore, экспорт в GitHub Secrets и фиксация SHA-256 отпечатка подписи для стабильного автообновления. |

---

## ЧАСТЬ 3. Протокол самостоятельного подбора навыков и инструментов агентом

Перед каждой итерацией (1–5) агент обязан выполнять **Autonomous Capability Discovery**: анализировать узкие места этапа, самостоятельно создавать недостающие навыки в `.agent/skills/` и утилиты в `tools/`, и регистрировать их в `docs/AGENT_TOOLKIT_REGISTRY.md`.

---

## ЧАСТЬ 4. Матрица всех 13 самостоятельно разрабатываемых API

| № | API-контур | Модуль | Протокол / Стек | Назначение |
|---|---|---|---|---|
| **1** | **Unified Book Catalog API** | `core/catalog-engine` | Kotlin Flow + HTTP/XML/JSON/INPX | OPDS 1.2/2.0, Legado JSON, `.inpx`, Series Radar, зеркала, SOCKS5/DoH. |
| **2** | **Unified TTS & Android Auto API** | `core/tts-engine` | Kotlin + JNI PCM + Edge-TTS WS + Media3 | 4 уровня TTS, караоке, диалоги, Android Auto `MediaLibraryService` + Smart Rewind, M4B. |
| **3** | **Offline STT & Audio-to-Book API** | `core/stt-engine` | Kotlin + JNI (`whisper.cpp` / `sherpa-onnx`) | 16 kHz PCM, VAD, диктовка заметок, поиск, команды, Whispersync, Audio-to-Book. |
| **4** | **Offline Translate, OCR & Dict API** | `core/translate-engine` | Kotlin + JNI (`slimt`, `MNN`) + Binary IO | Перевод, OCR сканов, StarDict/MDict/DSL/Wiktionary, Vocabulary Builder, LibreTranslate. |
| **5** | **LAN Web-Reader & Transfer API** | `core/sync-engine` | Встроенный `Ktor CIO` REST + WebSocket | Загрузка и чтение книг с Windows-ПК в браузере (`foliate-js`) с входом OmniID. |
| **6** | **Decentralized Sync & Conflict API** | `core/sync-engine` | CRDT/LWW + KOSync + WebDAV + SMB + QR | Слияние прогресса/заметок, история 20 позиций, совместимость с KOReader и NAS. |
| **7** | **GitHub Releases Updater & Models API** | `core/updater` | GitHub REST API v3 (public, ETag, proxy) | Автообновление APK по 1 кнопке (SHA-256 + проверка подписи) и загрузка `models-v1`. |
| **8** | **E-Ink EPD, Stylus & Input API** | `core/eink-engine` | Reflection EPD + PDF Layer + KeyEvent | Режимы E-Ink, low-latency стилус, PDF-слои, 9 зон тапа и Bluetooth-кликеры. |
| **9** | **Local BYO LLM Assistant API** | `core/ai-engine` | JNI (`llama.cpp`) + LAN OpenAI HTTP | Пересказ без спойлеров и карта персонажей через GGUF / Ollama LAN. |
| **10** | **Backup, Obsidian/Anki & Migrator API** | `core/database` | ZIP + Markdown + Anki + SQLite | 1-click бэкап, экспорт Obsidian/AnkiDroid, миграторы KOReader/Moon+/ReadEra. |
| **11** | **Local Semantic Vector & Entity API** | `core/search-engine` | `sqlite-vec` + общий `ONNX Runtime` + FTS5 | Поиск по смыслу across all books, спойлер-фри глоссарий, кросс-ссылки, Readwise-дайджест. |
| **12** | **Book Doctor, Ambient & Diagnostics API** | `core/utility-engine` | `juniversalchardet` + AudioTrack + Glance | Починка кодировок/FB2/EPUB, Ambient Mixer, Смарт-контекст, Autopilot памяти, Health Console. |
| **13** | **OmniID Auth & Multi-Device Vault API** *(v1.3)* | `core/auth-sync` + `server/omnisync-server` | `Argon2id` + `XChaCha20-Poly1305` + JWT/GitHub/WebDAV | Вход по **Логин + Пароль** на всех устройствах, E2EE-синхронизация, QR-пейринг, сессии, Recovery Key. |
