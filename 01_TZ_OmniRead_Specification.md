# Техническое задание (ТЗ): OmniRead — Личное Open-Source приложение-читалка флагманского уровня

**Версия документа:** 1.3 (FINAL — Полный инженерный аудит, исправление 8 архитектурных багов, внедрение мультидевайсного аккаунта OmniID «Логин + Пароль», расширение до 40 фич, 45 доноров, 15 навыков, 13 инструментов и 13 собственных API)  
**Дата:** 27 декабря 2026 г.  
**Статус:** ИТОГОВАЯ ВЕРСИЯ — Готово к передаче AI-агенту в работу  
**Тип репозитория:** Публичный GitHub-репозиторий (`https://github.com/thodstein/OmniRead`, лицензия **GNU AGPLv3** — полная юридическая совместимость с `MuPDF`/`KOReader`/`Readest`)  
**Модель распространения:** 100% бесплатно, 0 ₽ подписок, без рекламы, без телеметрии, без Google Play Services (GMS-free)  
**Ограничение стека:** **Python строго исключён** из кодовой базы приложения, бэкенда синхронизации, сборки, API, утилит, конвертации моделей и плагинов.

---

## 0. Результаты инженерного аудита и исправленные баги (v1.2 → v1.3 FINAL)

Перед финализацией пакета проведён архитектурный аудит v1.2 и устранены **8 критических багов и пробелов**:
1. **Конфликт лицензий (GPLv3 vs AGPLv3):** линковка C-ядра `MuPDF` (AGPLv3) в проект GPLv3 создавала лицензионное противоречие. **Исправлено:** единая лицензия проекта — **GNU AGPLv3**, полностью совместимая со всеми 45 донорами.
2. **Конфликт дублирующихся `.so` библиотек (`libonnxruntime.so`):** `sherpa-onnx` уже содержит внутри движок ONNX Runtime; отдельная линковка `microsoft/onnxruntime` приводила бы к крашу линковщика и +25 МБ лишнего веса. **Исправлено:** единая разделяемая библиотека `libonnxruntime.so` используется и для TTS/STT, и для векторных эмбеддингов.
3. **Раздувание и краши `eink-lite` из-за тяжёлых C++ модулей:** в v1.2 не было разделения Gradle Product Flavors. **Исправлено:** чёткое разделение `full` (`arm64-v8a`, полный AI/RAG/Whisper/Kokoro) и `einkLite` (`arm64-v8a` + `armeabi-v7a`, без `llama.cpp`, `whisper.cpp` и `sqlite-vec`, с лёгким `RHVoice`, пик ОЗУ строго `<100 МБ`).
4. **Зависимость от проприетарных JAR в `OnyxAndroidSdk`:** прямое подключение vendor SDK ломает чистую сборку в GitHub Actions. **Исправлено:** изоляция OEM-вызовов через Reflection / `compileOnly` адаптеры в `core/eink-engine` (сборка всегда проходит в CI).
5. **Блокировка Android Auto Car App при установке не из Google Play:** `androidx.car.app` блокируется хостом без подписи Play Store. **Исправлено:** реализация Android Auto строго через нативный GMS-free `AndroidX Media3 MediaLibraryService` (работает в Android Auto через Developer Mode без Play Store) + автономный полноэкранный «Водительский режим».
6. **Скрытая зависимость от Python при конвертации `Silero` в ONNX:** конвертация `.pt → .onnx` требует PyTorch/Python. **Исправлено:** в `models_manifest.json` используются **только готовые предконвертированные ONNX-пакеты** (`sherpa-onnx` official releases: `vits-piper-ru_RU-*`, `kokoro-multi-lang`, готовые community ONNX-веса Silero) — ноль Python даже на этапе зеркалирования.
7. **Отсутствие детерминированной подписи APK в CI (`INSTALL_FAILED_UPDATE_INCOMPATIBLE`):** смена ключа между сборками ломает автообновление по кнопке. **Исправлено:** внедрён скрипт генерации и фиксации единого release keystore (`tools/setup-signing.sh`) и обязательная проверка совпадения отпечатка подписи в `core/updater`.
8. **Отсутствие единого аккаунта (Логин + Пароль), протокола слияния конфликтов и канонического ID книги:** полностью закрыто новым модулем **OmniID** (`05_OmniID_Auth_Sync_and_QA_Spec.md`) — мультидевайсный вход по логину и паролю, E2EE-шифрование, QR-пейринг, CRDT/LWW-резолвер конфликтов и сопоставление книг по SHA-256 + fuzzy `author+title`.

---

## 1. Назначение, визуальная философия и главная концепция

**OmniRead** — личное кросс-девайсное приложение-читалка флагманского уровня с открытым исходным кодом, объединяющее:
1. **Единый личный аккаунт OmniID (Логин + Пароль на всех устройствах):** мгновенный вход на смартфоне, планшете, E-Ink читалке и в браузере Windows с автоматическим восстановлением библиотеки, прогресса, цитат, заметок, правил TTS, каталогов и настроек (0 ₽ подписок, сквозное шифрование E2EE).
2. **Неограниченный каталог книг:** миллионы книг через OPDS 1.2/2.0, JSON-источники (`Legado`), базы `.inpx` (600 000+ книг), Series Radar и автопереключение зеркал.
3. **Студийное чтение вслух (TTS) и выбор голоса:** офлайн нейроголоса (`Kokoro-82M`, `Piper`, `Silero ONNX`), сверхлёгкий `RHVoice` для E-Ink, бесплатный `Edge-TTS`, многоголосые диалоги, режим Android Auto «За рулём» и экспорт в аудиокниги M4B.
4. **Офлайн голос в текст (STT):** `whisper.cpp` + `sherpa-onnx` ASR — голосовые заметки, голосовой поиск, hands-free команды и превращение лекций/подкастов в книгу (`Audio-to-Book`).
5. **Офлайн-переводчик, OCR, словари и локальный RAG:** `Bergamot/slimt`, `PaddleOCR/MNN`, `StarDict/MDict/DSL/Wiktionary`, тренажёр иностранной лексики и векторный поиск `sqlite-vec` по всей библиотеке.
6. **Все 13 API-контуров (включая сервер синхронизации OmniSync) агент проектирует и реализует полностью самостоятельно** без Python и платных SaaS.

### КРИТИЧЕСКОЕ ПРАВИЛО ПО ДИЗАЙНУ И СТИЛЮ
> **ЗАПРЕЩЕНО брать визуальный стиль, цвета, композицию или дизайн-систему из `BodyBuildHealth`!**  
> `BodyBuildHealth` используется **ИСКЛЮЧИТЕЛЬНО** как источник проверенных **навыков агента (`.agent/skills/`), плагинов, скриптов и CI/CD-инструментов**.

**Целевой стиль OmniRead:** чистый **Editorial Book Design** на базе Material 3 (бумажные/сепия/OLED-палитры, акцент на типографике и обложках, distraction-free чтение; ориентиры — `Book's Story`, `Readest`, `Anx Reader`) + отдельная монохромная тема **E-Ink Turbo Mode** (`#FFFFFF`/`#000000`, рамки `1.dp`, 0 анимаций).

---

## 2. Платформы и Gradle Product Flavors (Android + E-Ink vs Windows)

* **Windows исключён из основной кодовой базы v1.0** ради бескомпромиссного качества Android + E-Ink и покрывается встроенным **LAN Web-Reader & Wi-Fi Server** (`Ktor CIO` + `foliate-js`, вход под тем же логином/паролем OmniID прямо в браузере ПК).
* **Два продуктовых варианта (Product Flavors) из одной кодовой базы Kotlin + NDK/JNI + Rust:**
  1. **`full` (`OmniRead-arm64-v8a.apk`, `OmniRead-universal.apk`):** все 40 фич, полный нейросетевой стек (`Sherpa-ONNX`, `whisper.cpp`, `Bergamot/slimt`, `PaddleOCR`, `sqlite-vec`, `llama.cpp`, `Android Auto`, `Glance`).
  2. **`einkLite` (`OmniRead-eink-lite.apk`):** `arm64-v8a` + `armeabi-v7a`, E-Ink Turbo Mode включён по умолчанию, лёгкий `RHVoice` + `Edge-TTS` + `Bergamot`, исключены тяжёлые `llama.cpp`/`whisper.cpp`/`sqlite-vec`, жёсткий лимит ОЗУ `<100 МБ`, поддержка стилуса и аппаратных кнопок.
* **Linux E-Ink читалки (Kindle, Kobo, PocketBook):** синхронизация через **KOSync** (встроен и в приложение, и в сервер `omnisync-server`) + локальный OPDS / Wi-Fi / USB-экспорт в `EPUB / KEPUB / AZW3`.

---

## 3. Протокол запуска AI-агента (До написания кода)

1. **Аудит `BodyBuildHealth` ТОЛЬКО ради навыков и инструментов** (`https://github.com/thodstein/BodyBuildHealth` → `docs/BODYBUILDHEALTH_TOOLS_AUDIT.md`). Никакого копирования стиля/UI.
2. **Создание арсенала навыков и инструментов:** реализовать все **15 базовых навыков** (`.agent/skills/`) и **13 инструментов** (`tools/`) из `04_Agent_Skills_Tools_and_APIs_Blueprint.md`, а также самостоятельно добирать и регистрировать новые навыки/скрипты перед каждой итерацией в `docs/AGENT_TOOLKIT_REGISTRY.md`.
3. **100% самостоятельная разработка всех 13 API** с фиксацией контрактов в `docs/API_CONTRACTS.md` и контрактными автотестами (`tools/test-apis.sh`).
4. **Публичный GitHub-репозиторий, единый Keystore, вкладка Releases и автообновление по кнопке:** сразу с `v0.1.0-bootstrap` настроить подписание APK, `.github/workflows/release.yml` и кнопку «Обновить приложение» с проверкой SHA-256 и подписи.

---

## 4. Единый аккаунт OmniID (Логин + Пароль) и 13 самостоятельно реализуемых API

Агент полностью самостоятельно реализует все **13 API-контуров** (подробные контракты — в `04_Agent_Skills_Tools_and_APIs_Blueprint.md` и `05_OmniID_Auth_Sync_and_QA_Spec.md`):
1. **Unified Book Catalog API** (`core/catalog-engine`) — OPDS 1.2/2.0, JSON Book Sources (`Legado`), `.inpx` (600k+), Series Radar, зеркала + SOCKS5/DoH.
2. **Unified TTS & Android Auto API** (`core/tts-engine`) — `Sherpa-ONNX` (Kokoro/Piper/Silero), `RHVoice`, собственный Kotlin WebSocket-клиент `Edge-TTS`, караоке, диалоги, `Media3` Android Auto + Smart Rewind, экспорт M4B/OPUS.
3. **Offline STT & Audio-to-Book API** (`core/stt-engine`) — `whisper.cpp` + `sherpa-onnx` ASR: диктовка заметок, голосовой поиск, hands-free команды, Whispersync и расшифровка лекций/подкастов в EPUB/MD.
4. **Offline Translate, OCR & Dictionary API** (`core/translate-engine`) — `Bergamot/slimt`, `PaddleOCR/MNN`, парсеры `StarDict`/`MDict`/`DSL`/`Wiktionary`, тренажёр словарного запаса, `LibreTranslate` fallback.
5. **Embedded LAN Web-Reader & Transfer API** (`core/sync-engine`) — встроенный `Ktor CIO` REST/WebSocket сервер + `foliate-js` (доступ с Windows в браузере с авторизацией OmniID).
6. **Decentralized Sync & Conflict Resolution API** (`core/sync-engine`) — CRDT/LWW-слияние прогресса и заметок, стек истории позиций, `KOSync`, `WebDAV`, `SMB/CIFS`, `Syncthing` и LAN QR-обмен.
7. **GitHub Releases Updater & Models Mirror API** (`core/updater`) — автообновление APK по 1 кнопке (ETag, прокси, SHA-256 + проверка подписи) и загрузка моделей из тега `models-v1`.
8. **E-Ink EPD, Stylus & Input Controls API** (`core/eink-engine`) — Reflection-адаптеры Boox/Meebook/Bigme/Hisense, анти-гостинг, low-latency стилус + PDF-слои, 9 зон тапа и Bluetooth-кликеры/пульты.
9. **Local BYO LLM Assistant API** (`core/ai-engine`) — `llama.cpp` (GGUF) + LAN OpenAI-compat клиент (Ollama/LM Studio) строго без спойлеров.
10. **Backup, Obsidian/Anki & Migrator API** (`core/database`) — 1-click `.zip` бэкап, экспорт в Obsidian Vault и AnkiDroid SRS, миграторы из `KOReader`/`Moon+`/`ReadEra`.
11. **Local Semantic Vector & Entity Index API** (`core/search-engine`) — гибридный `FTS5 + sqlite-vec` (через общий `libonnxruntime.so`), спойлер-фри глоссарий, перекрёстные ссылки и Readwise-дайджест.
12. **Book Doctor, Ambient, Autopilot & Diagnostics API** (`core/utility-engine`) — починка кодировок (`juniversalchardet`) и FB2/EPUB, авто-TOC, микшер CC0-звуков, автопрофили BT/время/Wi-Fi, Quote Cards `Canvas`, Glance-виджет, Storage Autopilot и консоль самодиагностики.
13. **OmniID Zero-Knowledge Auth & Multi-Device Vault API** *(НОВОЕ в v1.3)* (`core/auth-sync` + `server/omnisync-server`) — вход по **Логин + Пароль** на неограниченном числе устройств с E2EE (`Argon2id + XChaCha20-Poly1305`), 3 бесплатных бэкенда на выбор (**GitHub Sync Vault** / **свой автономный OmniSync Server на Kotlin Ktor или Rust** / **WebDAV E2EE**), мгновенный QR-вход для E-Ink читалок, управление активными сессиями и Recovery Key (24 слова).

---

## 5. Полный пакет из 40 встроенных топ-фич

### Блок A: Базовый флагманский пакет (№1–№20)
1. **E-Ink Turbo Mode** — 0 анимаций, ч/б контраст `#FFF`/`#000`, anti-ghosting, EPD-адаптеры, аппаратные кнопки.
2. **Умный PDF / DJVU Reflow + OCR** — перевёрстка двухколоночных PDF, обрезка полей, ночная инверсия, офлайн-OCR (`PaddleOCR/MNN`).
3. **Билингвальное параллельное чтение** — 2 книги рядом или «оригинал + офлайн-перевод» абзац-в-абзац.
4. **Скорочтение RSVP + Bionic Reading** — бегущая строка ORP (150–900 слов/мин) и Bionic-выделение слов.
5. **Локальный Whispersync** — синхронизация загруженных аудиокниг (`MP3`/`M4B`) с текстом `EPUB`/`FB2` через `whisper.cpp`.
6. **Конвертер «Книга → Аудиокнига» (M4B)** — фоновая генерация `.m4b` с главами и обложкой выбранным нейроголосом.
7. **Умные конспекты, Obsidian и Anki SRS** — цветные маркеры, теги, экспорт в `.md` (Obsidian YAML) и AnkiDroid (SM-2/FSRS).
8. **Локальный AI-ассистент (BYO LLM)** — пересказ без спойлеров и карта персонажей через `llama.cpp` или домашний Ollama по LAN.
9. **Редактор ударений и Regex-правил TTS** — глобальные и книжные правила произношения и пропуска сносок.
10. **Автопрокрутка (Teleprompter)** — плавный скролл с управлением скоростью жестом и паузой по касанию.
11. **Топ-типографика + Custom CSS** — свои шрифты (`.ttf`/`.otf`/`.woff2`), TeX-переносы (40+ языков), всплывающие сноски.
12. **Комиксы, манга и техкниги** — `CBZ`/`CBR`/`CBT`, обрезка рамок, справа-налево, кадр-за-кадром, подсветка кода/формул.
13. **Zero-Cloud синхронизация** — `WebDAV`, `Syncthing` (P2P), `KOSync` (KOReader) и LAN QR-обмен.
14. **LAN Web-Reader & Wi-Fi Server** — встроенный `Ktor` + `foliate-js`: загрузка и чтение книг с Windows-ПК в браузере.
15. **Глубокая аналитика (Heatmap)** — тепловая карта чтения, скорость слов/мин, прогноз до конца главы/книги, серии.
16. **Умная библиотека и дедупликация** — автосборка серий, автообложки, поиск дублей по SHA-256, смарт-полки.
17. **Read-it-Later и веб-новеллы** — очистка веб-статей в `EPUB` (`Readability4J`) и подписка на главы веб-новелл / RSS.
18. **Биометрическая защита и Скрытая полка** — `BiometricPrompt` + шифрование приватной БД (`SQLCipher`).
19. **Жесты и защита зрения** — свайпы яркости и янтарного фильтра, автосмена темы, пресеты `OLED True Black`, `Бумага`, `Сепия`, `E-Ink`.
20. **Бэкап в 1 клик + Мигратор** — полный `.zip` бэкап + импорт прогресса и цитат из `KOReader`, `Moon+ Reader`, `ReadEra`.

### Блок B: Расширенный Pro-пакет (№21–№32)
21. **Режим «За рулём» и Android Auto Audio-Reader** — `Media3 MediaLibraryService` + водительский экран + Audio Focus Ducking и Smart Rewind (откат 5 сек после навигатора/звонков).
22. **Фоновые звуковые ландшафты (Ambient Mixer)** — офлайн-микшер CC0-звуков (дождь, камин, поезд, библиотека, brown noise <5 МБ) с авто-приглушением под TTS.
23. **Авто-сценарии «Смарт-контекст»** — автопрофили по Bluetooth (запуск TTS), времени суток (ночной OLED + фильтр + таймер сна) и домашнему Wi-Fi (синхронизация).
24. **Спойлер-фри «Живой глоссарий» и «Карта книги»** — автоиндекс персонажей/локаций строго до текущей страницы + pinch-zoom просмотрщик карт мира и схем.
25. **Семантический офлайн-поиск (Local RAG)** — гибридный `FTS5 + sqlite-vec` поиск по смыслу сразу по всем книгам и заметкам без интернета.
26. **«Дайджест памяти» (Бесплатный аналог Readwise)** — ежедневные 5 лучших цитат и голосовых заметок из прочитанного (в приложении и на виджете).
27. **Рукописные заметки стилусом и PDF-слои** — low-latency пометки стилусом на E-Ink/планшетах с сохранением в стандартный слой PDF + умный зум таблиц/формул.
28. **Радар серий и новинок (Series & Author Radar)** — фоновая проверка OPDS/JSON-источников на новые книги авторов и главы веб-новелл с загрузкой в 1 тап.
29. **Вкладки книг и перекрёстные ссылки (Multi-Book Tabs)** — 3–5 открытых книг как вкладки браузера + гиперссылки между заметками разных книг.
30. **Студия карточек-цитат (Quote Cards Studio)** — локальный генератор типографских картинок-цитат на Android `Canvas` в 1 тап.
31. **Виджет рабочего стола (Glance) + Плитка шторки** — виджет «Продолжить / TTS / цитата дня» + плитка Quick Settings для аудио или сохранения URL в EPUB.
32. **«Доктор книг» на лету (On-Device Book Doctor)** — починка битых кодировок (`CP1251`/`KOI8-R`), ремонт XML в `FB2`/`EPUB`, автогенерация оглавления (TOC).

### Блок C: Финальный пакет мультидевайсности и мастер-функций v1.3 (№33–№40)
33. **OmniID — Единый аккаунт (Логин + Пароль), E2EE и QR-вход** — заходите под своим логином и паролем на телефоне, E-Ink, планшете и ПК: все книги/индекс, прогресс, закладки, заметки, правила TTS, каталоги и настройки синхронизируются с E2EE (`Argon2id + XChaCha20-Poly1305`) через бесплатный GitHub Vault, свой OmniSync Server или WebDAV; добавление E-Ink читалки за 3 секунды по QR-коду.
34. **Умное слияние конфликтов и «Машина времени» позиций** — стек последних 20 позиций чтения (переход по сноске/поиску → возврат в 1 тап), неразрушающее слияние заметок между устройствами и аккуратный диалог выбора страницы при офлайн-расхождении.
35. **Помощник по иностранным языкам (Vocabulary Builder & % понятности)** — слова из переводчика попадают в частотный словарь с контекстом; подсветка статусов слов (`Новое / Учу / Знаю`) прямо в тексте книги и расчёт % понятности новой книги до начала чтения.
36. **Режим «Спринт / Помодоро» и годовые книжные цели** — встроенный фокус-таймер чтения с автопаузой при откладывании устройства, режим «Не беспокоить», челлендж «N книг за год» и расширенные статусы (`Читаю`, `В планах`, `Отложено`, `Прочитано`, `Брошено с причиной`).
37. **«Аудио в книгу» (Audio-to-Book на `whisper.cpp`)** — импорт любого аудиофайла (лекции, подкаста, вебинара, голосового) с офлайн-расшифровкой в структурированный `EPUB/Markdown` с таймкодами и синхронным воспроизведением.
38. **9 зон тапа и поддержка Bluetooth-пультов / кликеров** — гибкие профили перелистывания для чтения одной рукой, на диване или на беговой дорожке (Bluetooth Page Turners, кнопки громкости, внешние клавиатуры и геймпады с нулевой задержкой).
39. **«Автопилот памяти» (Storage Autopilot)** — критично для E-Ink с 16–32 ГБ: автоматическая выгрузка прочитанных тяжёлых книг и кэшей TTS в удалённое хранилище (OmniSync/WebDAV/NAS) с сохранением обложки, прогресса и всех заметок локально и докачкой книги обратно в 1 тап.
40. **Консоль самодиагностики и бенчмарков (In-App Health Console)** — встроенный экран проверки состояния всех 13 API, пинга каталогов/зеркал/прокси, теста скорости TTS/STT/перевода на текущем CPU (RTF), графика ОЗУ и экспорта санитизированных логов для отладки.

---

## 6. Актуальная архитектура монорепозитория (v1.3 FINAL)

```text
OmniRead/
├── .github/workflows/
│   ├── ci.yml                         # Policy-guard (No Python/GMS), Detekt, Unit/API Tests, Build check
│   ├── release.yml                    # Подпись + сборка arm64-v8a, eink-lite, universal APK + SHA256SUMS + Releases
│   └── sync-catalogs.yml              # Проверка живых бесплатных OPDS/JSON каталогов по расписанию
├── .agent/
│   ├── skills/                        # 15 базовых навыков + самостоятельно созданные навыки агента
│   └── rules/                         # Устав (No Python, No GMS, No BodyBuildHealth style, AGPLv3)
├── AGENTS.md                          # Главный инженерный устав для AI-агента
├── docs/
│   ├── TZ_SPECIFICATION.md            # Данное ТЗ v1.3 FINAL
│   ├── DONORS_CATALOG.md              # Реестр 45 open-source доноров и лицензий
│   ├── OMNIID_AUTH_SYNC_QA.md         # Спецификация Логин+Пароль, E2EE, конфликтов и QA-бюджетов
│   ├── API_CONTRACTS.md               # Контракты всех 13 самостоятельно реализуемых API
│   ├── BODYBUILDHEALTH_TOOLS_AUDIT.md # Аудит ТОЛЬКО навыков и инструментов из BodyBuildHealth
│   └── AGENT_TOOLKIT_REGISTRY.md      # Полный реестр навыков, плагинов и инструментов агента
├── tools/                             # 13+ скриптов автоматизации (Bash/PowerShell/Kotlin Script — БЕЗ Python!)
├── third_party/                       # Submodules / вендоринг open-source доноров + единый ONNX Runtime
├── app/                               # Android UI (Editorial Material 3 + E-Ink Turbo + Glance + Drive Mode)
│   └── build.gradle.kts               # Product Flavors: `full` vs `einkLite`
├── core/
│   ├── auth-sync/                     # API #13: OmniID (Логин+Пароль, Argon2id, E2EE, QR-вход, сессии)
│   ├── reader-engine/                 # Readium Kotlin + FB2/MOBI/AZW3/CBZ/MuPDF + Multi-Book Tabs
│   ├── catalog-engine/                # API #1: OPDS 1.2/2.0, Legado JSON, .inpx, Series Radar, SOCKS5/DoH
│   ├── tts-engine/                    # API #2: Sherpa-ONNX, RHVoice, Edge-TTS WS, Media3 Android Auto, M4B
│   ├── stt-engine/                    # API #3: whisper.cpp + sherpa-onnx ASR, Audio-to-Book, Whispersync
│   ├── translate-engine/              # API #4: Bergamot/slimt, PaddleOCR/MNN, StarDict/MDict, Vocab Builder
│   ├── sync-engine/                   # API #5–6: Ktor LAN Web-Reader + foliate-js, CRDT/LWW, KOSync/WebDAV/SMB
│   ├── updater/                       # API #7: GitHub Releases Auto-Updater по 1 кнопке (SHA-256 + проверка подписи)
│   ├── eink-engine/                   # API #8: Reflection EPD-адаптеры, Stylus PDF-слои, BT-кликеры
│   ├── ai-engine/                     # API #9: llama.cpp (GGUF) + LAN Ollama/LM Studio (без спойлеров)
│   ├── search-engine/                 # API #11: FTS5 + sqlite-vec (общий ONNX Runtime), глоссарий, Readwise-дайджест
│   ├── utility-engine/                # API #12: Book Doctor, Ambient Mixer, Смарт-контекст, Autopilot, Diagnostics
│   └── database/                      # API #10: Room + SQLCipher + FTS5 + Backup + Obsidian/Anki + Migrator
├── server/
│   └── omnisync-server/               # Автономный self-hosted сервер (Kotlin Ktor или Rust, 1 бинарник/Docker, БЕЗ Python)
├── assets/
│   ├── catalogs/                      # default_opds.json, book_sources.json
│   ├── ambient/                       # 5 бесшовных CC0 .opus лупов (<5 МБ)
│   ├── hyphenation/                   # TeX-паттерны переносов (40+ языков)
│   ├── fonts/                         # Literata, PT Serif, Atkinson Hyperlegible, JetBrains Mono
│   ├── tts_rules/default_ru.json      # Правила ударений и очистки текста TTS
│   └── models_manifest.json           # Манифест готовых ONNX/GGML/Bergamot моделей (зеркало в Releases models-v1)
├── LICENSE                            # GNU AGPLv3
├── THIRD_PARTY_NOTICES.md             # Автогенерируемый реестр лицензий всех доноров
└── README.md                          # Документация, скриншоты, кнопка скачивания из Releases
```

---

## 7. Целевые бюджеты качества и производительности (SLA приемки)

* **Холодный старт:** `<1.2 с` на современном смартфоне, `<2.0 с` на E-Ink читалке.
* **Перелистывание страницы:** `<35 мс` (плавный текстовый рендер), `0` кадров анимации в E-Ink Turbo Mode.
* **Потребление ОЗУ:** `einkLite` flavor строго `<100 МБ` при чтении EPUB/FB2; `full` flavor `<220 МБ` без активных локальных LLM.
* **Размер APK:** `eink-lite.apk` `<35 МБ`; `arm64-v8a.apk` `<85 МБ` (веса нейромоделей скачиваются по требованию из Releases `models-v1`).
* **Надёжность автообновления:** детерминированная единая подпись release keystore, проверка SHA-256 и отпечатка сертификата перед установкой.
