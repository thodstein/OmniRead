# Реестр арсенала агента OmniRead

Обновляется при каждом добавлении навыка/инструмента (правило `.agent/rules/06-learning-and-registry.md`).
Аудит донора тулинга: `docs/BODYBUILDHEALTH_TOOLS_AUDIT.md`. Память фактов: `docs/AGENTS_MEMORY.md`.

## 1. Правила (`.agent/rules/`)

| Файл                               | Назначение                                                                                  |
| ---------------------------------- | ------------------------------------------------------------------------------------------- |
| `00-design-isolation.md`           | Запрет стиля/UI BodyBuildHealth; Editorial Book Design + E-Ink                              |
| `01-no-python-no-gms.md`           | 0 Python, 0 GMS/Firebase/рекламы/`androidx.car.app`                                         |
| `02-native-and-flavors.md`         | Единый `libonnxruntime.so`, flavors `full`/`einkLite`, Media3 Android Auto, чистое JVM-ядро |
| `03-licensing-signing-releases.md` | AGPLv3, уведомления, keystore, релизы, автообновление                                       |
| `04-api-contracts-and-tests.md`    | Контракты 13 API и обязательные тесты                                                       |
| `05-orchestration-and-evidence.md` | Роли lead/worker/verifier/reviewer, доказательства                                          |
| `06-learning-and-registry.md`      | Автообучение и реестр                                                                       |

## 2. Обязательные 15 навыков (`.agent/skills/`, из Blueprint v1.3)

| №   | Навык                                     | Статус | Где применяется                                     |
| --- | ----------------------------------------- | ------ | --------------------------------------------------- |
| 1   | `editorial-book-ui-compose`               | создан | `app/` UI, Quote Cards, Multi-Book Tabs             |
| 2   | `eink-turbo-and-epd`                      | создан | `core/eink-engine`, E-Ink Turbo, стилус, кнопки     |
| 3   | `ndk-jni-native-bridge`                   | создан | нативные библиотеки, flavor-зависимости             |
| 4   | `book-parsers-and-reflow`                 | создан | `core/reader-engine`, форматы, reflow               |
| 5   | `catalog-opds-legado-inpx`                | создан | `core/catalog-engine`, OPDS/Legado/INPX/Radar       |
| 6   | `offline-tts-and-audio-pipeline`          | создан | `core/tts-engine`, Edge-TTS WS, M4B, Ambient        |
| 7   | `offline-stt-and-voice-commands`          | создан | `core/stt-engine`, Whispersync, Audio-to-Book       |
| 8   | `offline-translate-ocr-dictionaries`      | создан | `core/translate-engine`, словари, Vocab Builder     |
| 9   | `self-built-apis-and-ktor-lan`            | создан | `core/sync-engine`, LAN Web-Reader, KOSync, LLM LAN |
| 10  | `github-releases-and-autoupdate`          | создан | `core/updater`, `release.yml`, `models-v1`          |
| 11  | `local-db-fts5-crypto-migration`          | создан | `core/database`, бэкап, миграторы, Obsidian/Anki    |
| 12  | `qa-testing-and-zero-regression`          | создан | приёмка итераций, гейты, бюджеты                    |
| 13  | `android-auto-and-context-automation`     | создан | Media3 Drive Mode, Glance, сценарии, Pomodoro       |
| 14  | `local-rag-vector-search-and-book-doctor` | создан | `core/search-engine`, `core/utility-engine`         |
| 15  | `omniid-e2ee-auth-and-multidevice-sync`   | создан | `core/auth-sync`, `server/omnisync-server`          |

## 3. Самостоятельно добавленные навыки (Autonomous Capability Discovery)

| №   | Навык                                | Зачем добавлен                                                                                                           |
| --- | ------------------------------------ | ------------------------------------------------------------------------------------------------------------------------ |
| 16  | `android-gradle-toolchain-bootstrap` | Локальная сборка без Android Studio: wrapper 8.14.3, AGP 8.13.0, Kotlin 2.2.20, flavors, подпись из env, типовые ловушки |
| 17  | `kotlin-pure-jvm-core-for-android`   | Быстрые JVM-тесты ядра без эмулятора: `HttpTransport`, отказ от `java.net.http` в Android-коде, разделение ядро/адаптер  |
| 18  | `powershell-windows-tooling`         | Ловушки PowerShell 5.1 (stderr + `ErrorActionPreference`, кодировки, `$LASTEXITCODE`) для зеркал скриптов                |
| 19  | `rust-guard-cli`                     | Нативный страж `tools/omni-guard` вместо хрупких grep-скриптов; fallback в `policy-guard.sh`                             |
| 20  | `editorial-copy-and-licensing`       | AGPLv3-совместимость доноров/ассетов, манифест SHA-256, README/Release Notes                                             |

## 4. Обязательные 13 инструментов (Blueprint v1.3)

| №   | Инструмент                                           | Технология                     | Статус | Назначение                                                                                                |
| --- | ---------------------------------------------------- | ------------------------------ | ------ | --------------------------------------------------------------------------------------------------------- |
| 1   | `tools/env-doctor.sh` + `.ps1`                       | Bash / PowerShell              | готово | Проверка среды: git, gh, JDK, wrapper, SDK/NDK/CMake, cargo-ndk, adb                                      |
| 2   | `tools/sync-donors.sh`                               | Bash + git + node              | готово | Sparse-вендоринг доноров по `third_party/donors.json`, генерация `THIRD_PARTY_NOTICES.md`                 |
| 3   | `tools/build-models-manifest.sh`                     | Bash + gh                      | готово | SHA-256 готовых ONNX/GGML/Bergamot, зеркало `models-v1` (>50 МБ)                                          |
| 4   | `tools/validate-catalogs.kts`                        | Kotlin Script                  | готово | Проверка `default_opds.json`, `book_sources.json`, hyphenation (офлайн/онлайн)                            |
| 5   | `tools/build-native-libs.sh`                         | CMake + Ninja + cargo-ndk      | готово | Детерминированная сборка `.so` для `full`/`einkLite`, предупреждение о дублях ORT                         |
| 6   | `.github/workflows/release.yml` + `tools/release.sh` | GitHub Actions + bash          | готово | Тег → подписанные APK ×3 + `omnisync-server` + `SHA256SUMS.txt` + Release Notes                           |
| 7   | `tools/profile-eink.sh`                              | adb + dumpsys                  | готово | Бюджеты: APK <35 МБ, PSS <100 МБ, холодный старт <2 с                                                     |
| 8   | `tools/policy-guard.sh`                              | Bash + Rust `omni-guard`       | готово | Запрет Python/GMS/`androidx.car.app`/дублей `.so`/чужого стиля; AGPLv3, release-маркеры, манифест ассетов |
| 9   | `tools/test-apis.sh`                                 | Gradle/JUnit                   | готово | Тесты всех 13 API-модулей + проверка наличия тестов + сервер                                              |
| 10  | `tools/test-formats.kts`                             | Kotlin Script + JUnit          | готово | Корпусный тест парсеров/Book Doctor (`cp1251.fb2`, `epub3.epub`, `sample.pdf`, `broken.xml`, …)           |
| 11  | `gradle/libs.versions.toml` + detekt/ktlint          | Gradle Kotlin DSL              | готово | Единый каталог версий, статический анализ                                                                 |
| 12  | `.agent/mcp_config.json` + CLI-конфиг                | JSON + gh/git/adb              | готово | Конфигурация CLI/MCP среды (без проприетарных и Python-серверов)                                          |
| 13  | `tools/setup-signing.sh` + `.ps1`                    | Bash/PowerShell + keytool + gh | готово | Единый `omniread-release.jks`, 4 секрета GitHub, `app/signing-fingerprint.txt`                            |
| 14  | `tools/update_donors.py` | Python 3 (stdlib) | готово | Интеграция/обновление доноров: pinned extras + SHA-256, copy по `donor_integration.json`, `integration.lock.json`, `--check` |
| 15  | `tools/fetch_models.py` | Python 3 (stdlib) | готово | Загрузка моделей из `models_manifest.json` с SHA-256 и распаковкой `.tar.bz2` |

## 5. Дополнительные инструменты

| Инструмент               | Назначение                                                                               |
| ------------------------ | ---------------------------------------------------------------------------------------- |
| `tools/omni-guard/`      | Rust CLI-страж: `policy`, `assets`, `all` (regex, serde_json, sha2)                      |
| `tools/bump-version.sh`  | Бамп версии в `gradle.properties`, формула `versionCode = major*1e6 + minor*1e3 + patch` |
| `tools/verify-assets.sh` | Проверка `assets/ASSETS_MANIFEST.json` (наличие, SHA-256, неучтённые файлы)              |
| `tools/ci-local.sh`      | Локальное зеркало CI: guard → assets → JUnit → test-apis → (опц.) Android-сборка         |

## 5а. Статус реализации 13 API (обновляется по итерациям)

| API                                                  | Модуль                             | Статус                                                                                              | Тесты                     |
| ---------------------------------------------------- | ---------------------------------- | --------------------------------------------------------------------------------------------------- | ------------------------- |
| #1 Unified Book Catalog | `core/catalog-engine` | реализован (OPDS 1.2/2.0, Legado + поиск, INPX, MirrorResolver, SeriesRadar, DoH; UI-поиск и скачивание) | `CatalogContractTest` (7) + `CatalogSearchTest` (2) |
| #2 TTS & Audio | `core/tts-engine` | реализован (правила, диалоги/голоса, караоке, Edge-TTS, Smart Rewind, WAV) | `TtsContractTest` (7) |
| #3 STT & Whispersync | `core/stt-engine` | реализован (VAD, команды, выравнивание, Audio-to-Book MD/EPUB3) | `SttContractTest` (5) |
| #4 Offline Translate, OCR & Dict | `core/translate-engine` | реализован (StarDict, DSL, Wiktionary, VocabBuilder, LibreTranslate, ParallelReader); OCR-контракт | `TranslateContractTest` (5) |
| #5–6 Sync, KOSync, WebDAV, LAN | `core/sync-engine` + `server/omnisync-server` | реализован (HLC/LWW/OR-Set, ProgressMerger, KOSync, WebDAV, SessionStore, LanApi; Ktor-сервер) | `SyncContractTest` (8) + `OmniSyncServerTest` |
| #7 Auto-Update & Models Mirror | `core/updater` + `app/.../updater` | реализован | `UpdaterContractTest` (7) |
| #8 E-Ink EPD, Stylus & Input | `core/eink-engine` | реализован (ядро) | `EInkContractTest` (6) |
| #9 AI Assistant (LAN, spoiler-free) | `core/ai-engine` | реализован (SpoilerGuard, PromptBuilder, OpenAI-compat + SSE, AssistantService) | `AiContractTest` (6) |
| #10 Backup, Obsidian/Anki & Migrators | `core/database` | реализован (ZIP-бэкап, Obsidian, Anki, KOReader/Moon+/ReadEra, StorageAutopilot) | `DatabaseContractTest` (6) |
| #11 Semantic Vector & Entity Index | `core/search-engine` | реализован (HashingEmbedder, VectorIndex, BM25-lite, RRF, SpoilerFilter, MemoryDigest, CrossLinkIndex) | `SearchContractTest` (6) |
| #12 Book Doctor, Ambient, Smart Context, Diagnostics | `core/utility-engine` | ядро Book Doctor/Ambient/Smart Context/Health Console реализовано | `UtilityContractTest` (6) |
| #13 OmniID Auth & Vault | `core/auth-sync` + `server/omnisync-server` | реализован (Argon2id, HKDF, XChaCha20-Poly1305, VaultEnvelope, RecoveryKey, PairingPayload) | `OmniIdContractTest` (7) |
| (движок ридера, не API-контур) | `core/reader-engine` | FB2/FB2.ZIP/EPUB/TXT/MD/DOCX/CBZ/PDF-текст + Reflow; DJVU/MOBI/AZW3/CBR — детект + нативный адаптер | `ReaderContractTest` (8) |
| (движок карточек, фича #30) | `core/quote-cards` | Quote Cards Studio: SVG 1080×1350, 5 тем, автоподбор кегля, share-текст | `QuoteCardsTest` (5) |
| (скрытая полка, фича #18) | `core/hidden-shelf` | Argon2id + XChaCha20-Poly1305 AEAD-хранилище `HiddenShelfFile`; UI открывается по BiometricPrompt | `HiddenShelfTest` (4) |
| (нативный мост) | `app/src/main/cpp` + `NativeBridge` | NDK/JNI `libomniread_native.so`: murmur3, cosine, version; JVM-fallback | `NativeBridgeTest` (2) |
| (нативный векторный индекс) | `app/src/main/cpp` + `NativeVecBridge` | `libomniread_sqlitevec.so`: SQLite 3.46.1 + sqlite-vec (vec0), JNI `NativeVecBridge`/`NativeVecIndex` | сборка APK + UI-поиск |
| (шифрованная полка) | `app/.../reader/HiddenShelfDb.kt` | SQLCipher 4.7.2 (`hidden_shelf.db`, `PRAGMA cipher_version`) + BiometricPrompt | сборка APK |
| (вендоренный веб-рендер) | `server/.../resources/web/foliate` | foliate-js (MIT, pin 78914aef) + `/foliate` + `/api/books/{id}/raw` | `LanReaderTest` + сборка сервера |

## 6. Ревизия среды и плагинов (Шаг 0.2)

- Выполнено: `tools/env-doctor.ps1` (результат зафиксирован в `docs/ITERATION_LOG.md`). Итог: JDK 21, `gh` (thodstein), Rust/cargo-ndk, Android SDK (platforms 35/36/36.1/37, build-tools 35/36, NDK 28.2/30.0, CMake 3.22.1); `gradle`/`kotlinc`/`bash` в PATH отсутствуют (bash доступен как `C:\Program Files\Git\bin\bash.exe`), Node 24 есть как dev-инструмент.
- Пользовательские плагины OpenCode: `plugins/go_key_rotation.ts`, `plugins/web_search.ts` (к OmniRead не относятся, не изменялись). MCP-серверы в среде: только `browse` (skill://browse/SKILL.md) и встроенные `rune`/`browser`; файловый/гитхаб-MCP не подключены — используются `gh`/`git` напрямую.
- `project_learn`/`project_learn_skill` в среде не зарегистрированы (проверено вызовом) — память ведётся в `docs/AGENTS_MEMORY.md`.
