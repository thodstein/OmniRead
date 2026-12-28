# OmniRead — контракты 13 собственных API (v1.3 FINAL)

Статус-легенда: **BOOTSTRAP** — модуль создан, контрактные тесты проходят; **IN PROGRESS** — контракт зафиксирован, реализация в текущей итерации; **PLANNED** — запланирован на соответствующую итерацию (см. `docs/ITERATION_LOG.md`). **Статус v1.0.0:** все 13 контуров реализованы в JVM-ядрах `core/*` (контрактные тесты проходят, `tools/test-apis.sh` PASS 13/13); нативные JNI-мосты и часть Android UI — см. честные ограничения в `docs/releases/v1.0.0.md`.
Все API реализуются самостоятельно на Kotlin/JVM (ядро) + тонкие Android/NDK-адаптеры; без Python, без платных сервисов, без GMS. Контрактные тесты — `tools/test-apis.sh`.

## API #1 — Unified Book Catalog API (`core/catalog-engine`)

| Операция                               | Контракт                                                                                                                                                                   |
| -------------------------------------- | -------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| `OpdsParser.parse(bytes, baseUrl)`     | Atom (OPDS 1.2) → `Feed(title, entries, nextUrl, searchTemplate)`; OPDS 2.0 JSON → тот же `Feed`; ошибки парсинга → `CatalogParseException`                                |
| `LegadoSourceParser.parse(json)`       | JSON Book Source (Legado): `bookSourceName`, `bookSourceUrl`, `searchUrl`, `ruleSearch{bookList,name,author,bookUrl,coverUrl}`; URL-шаблоны `{{key}}`, `{{page}}`          |
| `InpxIndex.open(zipFile)`              | Потоковое чтение `*.inp` (UTF-8, разделитель `\u0004`), поля `AUTHOR\u0004GENRE\u0004TITLE\u0004SERIES\u0004SERNO\u0004FILE\u0004LIBID\u0004...`; `search(filters, limit)` |
| `MirrorResolver.resolve(source)`       | Ротация зеркал по health-score; таймаут 8 с; ошибки 5xx/сеть → следующее зеркало                                                                                           |
| `DohResolver.resolve(host, type)`      | RFC 8484 POST `application/dns-message`; bootstrap-IP; TTL-кэш                                                                                                             |
| `SeriesRadar.scan(sources, watchlist)` | Новые книги авторов/серий и главы веб-новелл → `RadarEvent(source, bookUrl, title, author, chapter, detectedAt)`                                                           |
| Ошибки                                 | `CatalogParseException`, `SourceUnavailableException`, `ProxyException`                                                                                                    |
| Тесты                                  | OPDS 1.2/2.0, Legado JSON, `.inpx` фикстура, mirror rotation, DoH mock, Radar diff                                                                                         |

## API #2 — Unified TTS & Android Auto API (`core/tts-engine`)

| Операция                                  | Контракт                                                                                                                               |
| ----------------------------------------- | -------------------------------------------------------------------------------------------------------------------------------------- |
| `TtsEngine.synthesize(text, voice, rate)` | `Flow<PcmChunk(samples: ShortArray, sampleRateHz, textRange, wordOffsets)>`; движки: Sherpa-ONNX, RHVoice, Edge-TTS WS, Android TTS    |
| `TtsRuleEngine.apply(text, rules)`        | Regex-правила из `assets/tts_rules/default_ru.json`: пропуск сносок, паузы, расшифровка сокращений; `stressDictionary`                 |
| `DialogueParser.parse(text)`              | Реплики → `Utterance(speaker, text, range)`, назначение голосов                                                                        |
| `KaraokeTimeline.build(chunks)`           | Слово → интервал `[startMs, endMs)`                                                                                                    |
| `EdgeTtsClient`                           | WebSocket-клиент на Ktor/Java-WebSocket; сообщения `speech.config`, `ssml`, бинарные аудио-фреймы; при ошибке — `TtsEngineUnavailable` |
| `M4bExporter` / `OpusExporter`            | Главы + обложка; при отсутствии кодека — документированный WAV/OGG-фолбэк                                                              |
| `AmbientMixer`                            | 5 CC0-лупов, бесшовный цикл, ducking −12 дБ под TTS                                                                                    |
| Android Auto                              | `DriveModeController`: `MediaLibraryService` (Media3), Smart Rewind 5 с после transient audio focus loss, ducking                      |
| Тесты                                     | правила, диалоги, караоке, очередь, Smart Rewind state machine, экспорт-заголовки                                                      |

## API #3 — Offline STT & Audio-to-Book API (`core/stt-engine`)

| Операция                                         | Контракт                                                                                                                                                      |
| ------------------------------------------------ | ------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| `SttEngine.transcribe(pcm16k, config)`           | `Flow<TranscriptSegment(startMs, endMs, text, confidence)>`; движки `WhisperCppEngine` (JNI), `SherpaAsrEngine` (ONNX), `FakeSttEngine` (тесты)               |
| `VadDetector.feed(samples)`                      | Энергия + ZCR; сегменты речи ≥ 200 мс; порог настраиваем                                                                                                      |
| `VoiceCommandMatcher.match(text)`                | Intent + слоты: `OPEN_BOOK`, `PAGE_NEXT`, `PAGE_PREV`, `BOOKMARK_ADD`, `TTS_TOGGLE`, `TRANSLATE_PARAGRAPH`, `DICTIONARY_LOOKUP`; fuzzy-результат с confidence |
| `WhispersyncAligner.align(transcript, bookText)` | Нормализация + пословное выравнивание → `List<Alignment(audioMs, charOffset)>`                                                                                |
| `AudioToBookExporter.export(transcript, meta)`   | EPUB3 / Markdown с таймкодами                                                                                                                                 |
| Тесты                                            | VAD, команды, выравнивание, экспорт                                                                                                                           |

## API #4 — Offline Translate, OCR & Dictionary API (`core/translate-engine`)

| Операция                                    | Контракт                                                                                                                                                                        |
| ------------------------------------------- | ------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| `Translator.translate(text, src, dst)`      | `BergamotTranslator` (JNI slimt), `LibreTranslateClient` (свой HTTP-клиент к указанному пользователем инстансу), `DictionaryTranslator` (офлайн-фолбэк); кэш `TranslationCache` |
| `OcrEngine.recognize(image)`                | `OcrResult(blocks[text, box, conf])`; PaddleOCR/MNN адаптер; JVM-фолбэк — `NoopOcrEngine` с явным `isAvailable=false`                                                           |
| `StarDictReader.open(dir)`                  | `.ifo/.idx/.dict(.dz)` → `lookup(word)`                                                                                                                                         |
| `DslReader.parse(text)`                     | DSL-статьи → `DictionaryEntry`                                                                                                                                                  |
| `WiktionaryReader.parse(jsonl)`             | Kaikki JSONL → `DictionaryEntry`                                                                                                                                                |
| `VocabBuilder`                              | статусы `NEW/LEARNING/KNOWN`, расчёт `comprehensionPercent(text)`                                                                                                               |
| `ParallelReader.pair(original, translated)` | абзац-в-абзац                                                                                                                                                                   |
| Тесты                                       | StarDict-фикстура, DSL, % понятности, кэш, LibreTranslate mock                                                                                                                  |

## API #5 — LAN Web-Reader & Transfer API (`core/sync-engine` + `server/omnisync-server` / `app`)

| Метод  | Путь                   | Контракт                                                                               |
| ------ | ---------------------- | -------------------------------------------------------------------------------------- |
| GET    | `/api/health`          | `{status:"ok", name:"OmniRead", version:"..."}`                                        |
| POST   | `/api/auth/login`      | `{login, password}` → сессионный токен (OmniID-производный), cookie `omniread_session` |
| GET    | `/api/books`           | список книг (id, title, author, format, progressPercent)                               |
| GET    | `/api/books/{id}/file` | байты книги (EPUB/PDF/FB2) с `Content-Type`                                            |
| PUT    | `/api/progress/{id}`   | `{percent, cfi, paragraph, anchor}` → LWW-обновление                                   |
| GET    | `/api/notes?bookId=`   | заметки/цитаты                                                                         |
| POST   | `/api/upload`          | multipart/raw загрузка книги (Wi-Fi transfer)                                          |
| WS     | `/ws/sync`             | события `progress`, `note`, `ping`                                                     |
| Static | `/`                    | LAN Web-Reader на вендоренном `foliate-js`                                             |

Требования: сервер слушает LAN-интерфейс, QR со ссылкой и одноразовым токеном, ограничение попыток входа, без выхода в интернет.

## API #6 — Decentralized Sync & Conflict Resolution API (`core/sync-engine`)

| Операция                                              | Контракт                                                                                                                                  |
| ----------------------------------------------------- | ----------------------------------------------------------------------------------------------------------------------------------------- |
| `Hlc(ts, counter, deviceId)`                          | Логические часы; `HlcClock.tick()/receive()`                                                                                              |
| `LwwRegister<T>.merge(a,b)`                           | Побеждает больший HLC, при равенстве — лексикографически больший `deviceId`; операция идемпотентна, коммутативна, ассоциативна            |
| `OrSet<T>.merge(a,b)`                                 | Add-wins OR-Set с tombstone; удаления не воскресают                                                                                       |
| `ProgressMerger.merge(local, remote, threshold=0.5%)` | Если одно устройство продвинулось >0.5% — авто-вперёд + запись в «Машину времени» (стек 20); если оба активно читали — `Conflict(choice)` |
| `KosyncClient`                                        | `POST /users/create`, `GET /users/auth`, `PUT /sync` (MD5-пароль только для совместимости KOSync)                                         |
| `WebDavClient`                                        | PROPFIND/GET/PUT/MKCOL/DELETE, Basic, ETag                                                                                                |
| `SyncOutbox`                                          | append-only очередь с retry/экспоненциальной задержкой                                                                                    |
| Тесты                                                 | свойства merge (идемпотентность/коммутативность), прогресс-сценарии, KOSync/WebDAV mock                                                   |

## API #7 — GitHub Releases Updater & Models Mirror API (`core/updater`)

| Операция                                                           | Контракт                                                                                                                           |
| ------------------------------------------------------------------ | ---------------------------------------------------------------------------------------------------------------------------------- |
| `GitHubReleasesClient.latestRelease(transport, owner, repo, etag)` | `GET https://api.github.com/repos/{owner}/{repo}/releases/latest`; 304 → `null`; парсинг `tag_name`, `body`, `assets[]`            |
| `UpdateChecker.check(etag)`                                        | `UpToDate` / `Available(release, apk, sums, newVersion)` / `Failed`; SemVer-сравнение; prerelease игнорируется без явного согласия |
| `AssetSelector.selectApk(assets, edition, abi)`                    | `einkLite → OmniRead-eink-lite.apk`; `full+arm64 → OmniRead-arm64-v8a.apk`; фолбэк `OmniRead-universal.apk`                        |
| `UpdateDownloader.download(apk, sums, target, onProgress)`         | Прогресс `(downloaded,total)`; SHA-256 из `SHA256SUMS.txt`; `verified=false` при отсутствии/несовпадении суммы                     |
| `CertificateVerifier` / `ApkInstaller` (Android)                   | Сверка SHA-256 сертификата нового APK с установленным приложением; `PackageInstaller` session + `FileProvider`                     |
| `ModelsMirrorClient`                                               | `GET /releases/tags/models-v1`, поиск ассета по имени, проверка SHA-256 из `assets/models_manifest.json`                           |
| Статус                                                             | **BOOTSTRAP** (реализовано, 7 тестов в `core/updater`)                                                                             |

## API #8 — E-Ink EPD, Stylus & Input Controls API (`core/eink-engine`)

| Операция                                 | Контракт                                                                                                                                                          |
| ---------------------------------------- | ----------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| `EInkTurboPolicy`                        | `animationsEnabled=false`, `palette=monochrome(#FFFFFF/#000000)`, `borderWidthDp=1`, `cornerRadiusDp=0`, `fullRefreshEveryNPages`                                 |
| `TapZoneMap(profile)`                    | 3×3 зоны → `TapAction` (`PREV_PAGE`, `NEXT_PAGE`, `MENU`, `BRIGHTNESS`, `TTS`, `BOOKMARK`, `TOC`, `TRANSLATE`, `SCROLL`); профили `ONE_HAND`, `SOFA`, `TREADMILL` |
| `KeyEventMapper.map(keyCode, longPress)` | Громкость/PageUp/PageDown/D-pad/медиа-клавиши/кнопки BT-кликеров → действия                                                                                       |
| `StylusStroke` / `StrokeSmoother`        | Точки `(x,y,pressure,tMs)`, сглаживание; экспорт в `PdfAnnotationLayer` (стандартный overlay PDF)                                                                 |
| `EpdAdapter` (Reflection)                | `OnyxEpdAdapter`, `BigmeEpdAdapter`, `GenericEpdAdapter`; отсутствие OEM-класса → тихий fallback                                                                  |
| Тесты                                    | политика E-Ink, 9 зон, маппинг клавиш, сглаживание штрихов                                                                                                        |

## API #9 — Local BYO LLM Assistant API (`core/ai-engine`)

| Операция                                                           | Контракт                                                                                                                                   |
| ------------------------------------------------------------------ | ------------------------------------------------------------------------------------------------------------------------------------------ |
| `SpoilerGuard.filterContext(bookText, currentOffset, windowChars)` | В промпт попадает только текст до `currentOffset` (+ опционально явно разрешённый фрагмент)                                                |
| `PromptBuilder.summary/chapterMap/characterCards(...)`             | Промпты без спойлеров; язык ответа = язык запроса                                                                                          |
| `OpenAiCompatClient`                                               | `GET /v1/models`, `POST /v1/chat/completions` (stream SSE) на LAN-адрес пользователя (Ollama/LM Studio/llama.cpp server); таймауты, отмена |
| `LocalLlmEngine`                                                   | JNI-адаптер llama.cpp (GGUF) для `full`; при отсутствии библиотеки — `isAvailable=false`, работа только через LAN-клиент                   |
| Тесты                                                              | SpoilerGuard (маркер после позиции не попадает в контекст), парсинг SSE, PromptBuilder                                                     |

## API #10 — Backup, Obsidian/Anki & Migrator API (`core/database`)

| Операция                                        | Контракт                                                                                                    |
| ----------------------------------------------- | ----------------------------------------------------------------------------------------------------------- |
| `BookIdentity.canonical(sha256, author, title)` | Уровень 1 — SHA-256; уровень 2 — `normalize(author)::normalize(title)` + anchor32                           |
| `BackupWriter.createZip(out, snapshot)`         | `manifest.json`, `library.json`, `progress.json`, `notes/*.md`; `BackupReader.restore(zip)` — круговой тест |
| `ObsidianExporter.export(notes)`                | Markdown с YAML frontmatter (`title`, `author`, `book_id`, `tags`)                                          |
| `AnkiExporter.export(cards)`                    | TSV для импорта в AnkiDroid (front, back, tags) + метаданные SM-2/FSRS                                      |
| `KoreaderMigrator.parse(files)`                 | `metadata*.sqlite` / `*.lua` (`percent_finished`, highlights)                                               |
| `MoonReaderMigrator`, `ReadEraMigrator`         | Разбор бэкапов/CSV, устойчивость к отсутствующим полям                                                      |
| `StorageAutopilot.plan(books, policy)`          | Кандидаты на выгрузку (прочитано, размер > порога, есть бэкап)                                              |
| Тесты                                           | бэкап round-trip, экспортёры, миграторы на фикстурах                                                        |

## API #11 — Local Semantic Vector & Entity Index API (`core/search-engine`)

| Операция                                     | Контракт                                                                                                     |
| -------------------------------------------- | ------------------------------------------------------------------------------------------------------------ |
| `Embedder.embed(texts)`                      | `OnnxEmbedder` (общий `libonnxruntime.so`, e5-small-int8) / `HashingEmbedder` (детерминированный JVM-фолбэк) |
| `VectorIndex.add/search`                     | sqlite-vec `vec0` (full) или косинус-таблица; `topK`                                                         |
| `HybridSearch.search(query, k)`              | RRF-слияние FTS5/BM25 и векторного ранжирования                                                              |
| `SpoilerFilter.glossary(entities, position)` | Сущности и связи только из текста до `position`; алиасы; частота                                             |
| `MemoryDigest.top(notes, day, n=5)`          | Детерминированный скоринг цитат/заметок дня                                                                  |
| `CrossLinkIndex`                             | Ссылки между заметками разных книг                                                                           |
| Тесты                                        | гибридный поиск, спойлер-фильтр, дайджест                                                                    |

## API #12 — Book Doctor, Ambient, Smart Context & Diagnostics API (`core/utility-engine`)

| Операция                                      | Контракт                                                                                                                                                    |
| --------------------------------------------- | ----------------------------------------------------------------------------------------------------------------------------------------------------------- |
| `BookDoctor.diagnose(bytes, hint)`            | `BookDiagnosis(encoding, bom, languageHint, issues[])`; эвристики CP1251/KOI8-R/CP866/UTF-8 + juniversalchardet на Android                                  |
| `BookDoctor.repair(bytes)`                    | Перекодировка в UTF-8 (с `?`-fallback для невалидных байтов), ремонт XML (`&nbsp;` → `&#160;`, управляющие символы, незакрытые теги), нормализация FB2/EPUB |
| `TocGenerator.generate(htmlOrText)`           | Заголовки/главы → `Toc(entries[depth,title,offset])`                                                                                                        |
| `AmbientMixerState`                           | Громкости 5 лупов, ducking, master; `toGains()`                                                                                                             |
| `SmartContextEngine.evaluate(context, rules)` | Bluetooth/время/Wi-Fi → действия (TTS, OLED+фильтр, синхронизация); правила в данных                                                                        |
| `HealthConsole.report(checks)`                | Статусы 13 API, RTF-бенчмарк, санитизация логов (без путей/токенов)                                                                                         |
| Тесты                                         | cp1251 FB2, битый XML, авто-TOC, правила сценариев, санитизация логов                                                                                       |

## API #13 — OmniID Zero-Knowledge Auth & Multi-Device Vault API (`core/auth-sync` + `server/omnisync-server`)

| Операция                                                          | Контракт                                                                                                                                                         |
| ----------------------------------------------------------------- | ---------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| `OmniIdKeys.derive(login, password, salt16)`                      | `MasterKey = Argon2id(normalize(login)+":"+password, salt16, ops=3, mem=64MB; 32MB einkLite)`; `AuthKey=HKDF(MasterKey,"omniread/auth"                           | salt)`, `VaultKey=HKDF(MasterKey,"omniread/vault"                                                                                                | salt)`; `AuthProof=SHA-256("omniread/proof" | AuthKey)` |
| `XChaCha20Poly1305.encrypt/decrypt(key, nonce24, aad, plaintext)` | AEAD (RFC 8439 ChaCha20-Poly1305 + HChaCha20 subkey); подмена AAD/nonce/тега → `AeadException`                                                                   |
| `RecoveryKey.generate()/restore()`                                | 24 слова; оборачивает `MasterKey`                                                                                                                                |
| `PairingPayload`                                                  | Одноразовый QR (TTL 120 с): `{v, login, authProofNonce, endpoint, exp}`; PIN 6 цифр для LAN                                                                      |
| `VaultEnvelope`                                                   | `{v, login, deviceId, hlc, nonce24, ciphertext}` (XChaCha20-Poly1305, AAD = `login                                                                               | deviceId                                                                                                                                         | schema`)                                    |
| `VaultBackend`                                                    | `GitHubVaultBackend` (приватный репо: `profile.enc`, `deltas/*.enc`), `OmniSyncVaultBackend`, `WebDavVaultBackend`                                               |
| Server `POST /api/v1/auth/register                                | login`, `POST /api/v1/auth/refresh`, `PUT/GET /api/v1/vault`, `WS /ws`, `/kosync/*`                                                                              | Сервер хранит логин, salt, `AuthProof`, зашифрованные блобы, refresh-токены; **никогда** пароль и `VaultKey`; JWT (HMAC-SHA256), ротация refresh |
| Сессии                                                            | `GET /api/v1/sessions`, `DELETE /api/v1/sessions/{id}`                                                                                                           |
| Тесты                                                             | векторы RFC 8439 / XChaCha draft, вывод ключей (одинаков на 2 устройствах), AEAD tamper, регистрация → вход на 2 устройствах → merge, QR TTL, серверные маршруты |

---

### Матрица трассируемости «фича → API → тест»

Каждая из 40 фич ТЗ v1.3 привязана к API-контуру в `docs/AGENT_TOOLKIT_REGISTRY.md` и `docs/ITERATION_LOG.md`; для каждого реализованного контура обязательны JUnit-тесты в `core/<module>/src/test/kotlin`, проверяемые `tools/test-apis.sh`.
