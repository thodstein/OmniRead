# Каталог Open-Source доноров и бесплатных ресурсов для OmniRead (v1.3 FINAL — 45 доноров)

Все 45 ресурсов имеют открытые лицензии, совместимы с итоговой лицензией проекта **GNU AGPLv3**, не требуют платных подписок и **не используют Python** (включая отказ от Python-конвертации весов моделей — используются только готовые предконвертированные ONNX/GGML пакеты).

> **Важно по `BodyBuildHealth`:** из `https://github.com/thodstein/BodyBuildHealth` берутся **ТОЛЬКО навыки агента, плагины, CLI/CI-инструменты и механика релизов**. Визуальный стиль, цвета и дизайн-система **НЕ копируются**.

---

## 1. Инженерные навыки и инструменты (БЕЗ копирования стиля)

| № | Проект / Донор | Репозиторий GitHub | Что берём / Что НЕ берём |
|---|---|---|---|
| 1 | **BodyBuildHealth** *(только навыки и инструменты)* | https://github.com/thodstein/BodyBuildHealth | **БЕРЁМ ТОЛЬКО:** `.agent/skills`, правила, скрипты, CLI-тулинг, GitHub Actions CI/CD, подписание APK и релизные пайплайны. **НЕ БЕРЁМ:** визуальный стиль, цвета, шрифты, верстку экранов и UI-паттерны. |

---

## 2. Ядро читалки, книжный UI, парсеры форматов, стилус и E-Ink

| № | Проект / Донор | Репозиторий GitHub | Стек / Лицензия | Что именно берём в OmniRead |
|---|---|---|---|---|
| 2 | **Book's Story** | https://github.com/Acclorite/book-story | Kotlin, Compose / GPLv3 | **Ориентир книжного Material 3 UI**, библиотека, полки, настройки чтения, EPUB/FB2/PDF/TXT/HTML/MD, 100% GMS-free. |
| 3 | **Readium Kotlin Toolkit** | https://github.com/readium/kotlin-toolkit | Kotlin / BSD-3 | Индустриальный стандарт парсинга и рендеринга EPUB 2/3, PDF, CBZ, аудиокниг, OPDS 1.2/2.0 и Media Navigator. |
| 4 | **Librera Reader** | https://github.com/foobnix/LibreraReader | Java, C++ / GPLv3 | Парсеры FB2, FB2.ZIP, DJVU, MOBI, AZW3, DOCX, RTF, CBZ/CBR; алгоритмы RSVP и E-Ink профилей. |
| 5 | **KOReader** | https://github.com/koreader/koreader | Lua, C/C++ / AGPLv3 | PDF/DJVU Reflow, обрезка полей, управление EPD-экранами, спецификация **KOSync**, StarDict. |
| 6 | **Anx Reader** | https://github.com/Anxcye/anx-reader | Flutter / GPLv3 | Референс книжных UX-фич: heatmap-статистика, параллельный перевод, конспекты, WebDAV. |
| 7 | **Readest** | https://github.com/readest/readest | Rust (Tauri v2) / AGPLv3 | Референс книжной типографики и Parallel Read (2 книги рядом); возможная база для опционального Windows-компаньона на Фазе 2. |
| 8 | **Foliate-js** | https://github.com/johnfactotum/foliate-js | JavaScript / MIT | Лёгкий веб-рендер для самостоятельно написанного **LAN Web-Reader** (доступ с Windows в браузере). |
| 9 | **MuPDF** | https://github.com/ArtifexSoftware/mupdf | C / AGPLv3 | Высокоскоростной нативный рендер PDF, XPS, CBZ, FB2, EPUB, сохранение аннотаций в PDF-слой и извлечение текста. |
| 37 | **Onyx Android SDK** *(Reflection / stub)* | https://github.com/onyx-intl/OnyxAndroidSdk | Java, Kotlin / MIT | Low-latency стилус и точное управление EPD-контроллером (подключается через Reflection / `compileOnly` без проприетарных блобов в CI). |

---

## 3. Огромный каталог книг (OPDS, книжные источники, INPX, self-hosted)

| № | Проект / Донор | Репозиторий GitHub | Стек / Лицензия | Что именно берём в OmniRead |
|---|---|---|---|---|
| 10 | **Legado (阅读)** | https://github.com/gedoor/legado | Kotlin / GPLv3 | Спецификация и движок **JSON Book Sources** + regex-правила TTS. |
| 11 | **freeLib-Web** | https://github.com/Kwull/freeLib-Web | Rust / GPLv3 | Сверхбыстрый парсер баз **`.inpx`** (600 000+ книг за 16 сек, поиск <100 мс), генерация EPUB/KEPUB/AZW3 и OPDS. |
| 12 | **OPDS Catalog Guide** | https://github.com/getbookshelves/opds-catalog | Open Spec / MIT | Предустановленная база бесплатных OPDS 1.2 / 2.0 каталогов в `assets/catalogs/default_opds.json`. |
| 13 | **Kavita** | https://github.com/Kareadita/Kavita | C# / GPLv3 | Совместимость API/OPDS с домашними библиотеками книг и манги. |
| 14 | **Komga** | https://github.com/gotson/komga | Kotlin / MIT | Референс Kotlin-клиента OPDS и API серий/комиксов. |
| 15 | **Mihon** | https://github.com/mihonapp/mihon | Kotlin, Compose / Apache-2.0 | Архитектура подключаемых источников, очереди загрузок, Series Radar и ридер комиксов/манги. |

---

## 4. Текст в голос (TTS), Android Auto и фоновые звуки

| № | Проект / Донор | Репозиторий GitHub | Стек / Лицензия | Что именно берём в OmniRead |
|---|---|---|---|---|
| 16 | **Sherpa-ONNX** | https://github.com/k2-fsa/sherpa-onnx | C++, Kotlin JNI / Apache-2.0 | Главный офлайн нейро-движок TTS (`Kokoro-82M`, `Piper`, `VITS`, `Matcha`) и потоковый STT. **Использует общий `libonnxruntime.so` с RAG-эмбеддингами (без дублирования!).** |
| 17 | **VoxSherpa-TTS** | https://github.com/CodeBySonu95/VoxSherpa-TTS | Kotlin / GPLv3 | Референс интеграции `Kokoro-82M` + `Piper` на Android: витрина голосов, диалоги, AudioTrack PCM, экспорт WAV. |
| 18 | **Kokoro-82M (Pre-exported ONNX)** | https://github.com/hexgrad/kokoro | ONNX / Apache-2.0 | Готовые ONNX-веса студийной TTS-модели (50+ голосов, без Python-конвертации). |
| 19 | **Piper Voices (Pre-exported ONNX)** | https://github.com/rhasspy/piper | C++, ONNX / MIT | Готовые ONNX-голоса для 40+ языков, включая русские (`ruslan`, `irina`, `dmitri`, `denis`). |
| 20 | **Silero Community ONNX Pack** | https://github.com/snakers4/silero-models | Pre-exported ONNX / MIT | **Исправлено в v1.3:** используются готовые предконвертированные ONNX-пакеты русских голосов (`aidar`, `baya`, `kseniya`, `xenia`, `eugene`) — 0 Python при сборке и зеркалировании. |
| 21 | **RHVoice** | https://github.com/RHVoice/RHVoice | C++, JNI / LGPLv2.1 | Сверхлёгкий (<40 МБ ОЗУ) офлайн TTS — базовый движок для `einkLite` flavor. |
| 22 | **TTS-Server-Android** | https://github.com/jing332/tts-server-android | Kotlin / GPLv3 | Референс собственного Kotlin WebSocket-клиента бесплатного **Edge-TTS** (`SvetlanaNeural`, `DmitryNeural`). |
| 38 | **AndroidX Media3** | https://github.com/androidx/media | Kotlin / Apache-2.0 | Фоновый плеер + GMS-free Android Auto `MediaLibraryService` (Audio Focus Ducking + Smart Rewind). |
| 39 | **CC0 Ambient Audio Pack** | Freesound / OpenGameArt (CC0 1.0) | `.opus` / CC0 | 5 бесшовных офлайн-лупов (<5 МБ: дождь, камин, поезд, библиотека, brown noise) в `assets/ambient/`. |

---

## 5. Голос в текст (STT), переводчик, OCR, словари и локальный RAG

| № | Проект / Донор | Репозиторий GitHub | Стек / Лицензия | Что именно берём в OmniRead |
|---|---|---|---|---|
| 23 | **whisper.cpp** | https://github.com/ggml-org/whisper.cpp | C/C++ JNI / MIT | Офлайн STT для диктовки заметок, Whispersync и `Audio-to-Book` (`full` flavor). |
| 24 | **Offline STT Android Guide** | https://github.com/simple-free-apps/offline-speech-to-text-android-guide | Kotlin, C++ / MIT | Проверенный 16 kHz PCM аудиопайплайн и переключение движков STT. |
| 25 | **Vosk Android** *(резерв)* | https://github.com/alphacep/vosk-android-demo | C++, Kotlin / Apache-2.0 | Компактные (<50 МБ) потоковые русские модели для слабых устройств. |
| 26 | **Offline Translator** | https://github.com/DavidVentura/offline-translator | Kotlin, C++ (`slimt`, `MNN`) / GPLv3 | Офлайн-перевод **Firefox/Bergamot** (`slimt`), **PaddleOCR** (`MNN`), словарь **Wiktionary/Kaikki**, `cld2`. |
| 27 | **Bergamot Translator** | https://github.com/browsermt/bergamot-translator | C++ / MPL-2.0 | Нейромодели офлайн-перевода Mozilla Firefox. |
| 28 | **GoldenDict-ng** | https://github.com/xiaoyifang/goldendict-ng | C++ / GPLv3 | Референс парсеров офлайн-словарей **StarDict**, **MDict (`.mdx/.mdd`)**, **DSL** и интеграции с Anki. |
| 29 | **LibreTranslate** *(опц. онлайн)* | https://github.com/LibreTranslate/LibreTranslate | REST API / AGPLv3 | Открытый протокол для собственного Kotlin HTTP-клиента (без Python). |
| 40 | **sqlite-vec** | https://github.com/asg017/sqlite-vec | C / MIT-Apache2 | Локальный векторный индекс внутри SQLite для семантического поиска (`full` flavor). |
| 41 | **Shared ONNX Runtime** | https://github.com/microsoft/onnxruntime | C++, Kotlin / MIT | **Исправлено в v1.3:** единая динамическая `libonnxruntime.so`, разделяемая между `Sherpa-ONNX` и эмбеддингами `multilingual-e5-small-int8` (ноль дублей и конфликтов символов). |

---

## 6. Мультидевайсная авторизация OmniID (Логин + Пароль), криптография, синк и утилиты

| № | Проект / Донор | Репозиторий GitHub | Стек / Лицензия | Что именно берём в OmniRead |
|---|---|---|---|---|
| 30 | **Obtainium** | https://github.com/ImranR98/Obtainium | Dart / GPLv3 | Референс логики парсинга GitHub Releases, выбора ABI и проверки хешей. |
| 31 | **AppUpdater** | https://github.com/jenly1314/AppUpdater | Kotlin / Apache-2.0 | Механика скачивания APK с прогрессом и запуска `PackageInstaller` / `FileProvider`. |
| 32 | **Syncthing-Fork** | https://github.com/Catfriend1/syncthing-android | Kotlin, Go / GPLv3 | P2P-синхронизация библиотеки и прогресса без облака. |
| 33 | **llama.cpp** | https://github.com/ggml-org/llama.cpp | C/C++ JNI / MIT | Локальный BYO LLM-движок (GGUF, `full` flavor) для пересказа глав без спойлеров. |
| 34 | **Readability4J** | https://github.com/dankito/Readability4J | Kotlin / Apache-2.0 | Очистка веб-статей и сохранение в чистый офлайн-EPUB. |
| 35 | **SQLCipher for Android** | https://github.com/sqlcipher/sqlcipher-android | C, Kotlin / BSD | Шифрование локальной БД, токенов и приватных полок с разблокировкой по биометрии. |
| 36 | **Open Fonts Pack** | `Literata`, `PT Serif`, `Atkinson Hyperlegible`, `JetBrains Mono` | OFL | Вшитые книжные шрифты (включая шрифт для слабовидящих и E-Ink). |
| 42 | **juniversalchardet** | https://github.com/albfernandez/juniversalchardet | Java, Kotlin / MPL | Автоопределение и починка кодировок (`CP1251`, `KOI8-R`, `CP866`) для Book Doctor. |
| 43 | **Lazysodium-Android (libsodium)** *(НОВОЕ в v1.3)* | https://github.com/terl/lazysodium-android | C, Kotlin / MPL-2.0 | Криптография **Argon2id** (вывод мастер-ключа из Логина+Пароля) и **XChaCha20-Poly1305** (E2EE-шифрование синхронизации OmniID). |
| 44 | **Ktor Server & Client** *(НОВОЕ в v1.3)* | https://github.com/ktorio/ktor | Kotlin / Apache-2.0 | Единый чистый Kotlin-движок для встроенного LAN Web-Reader и автономного self-hosted сервера авторизации/синхронизации `server/omnisync-server` (JWT + WebSocket + KOSync). |
| 45 | **ZXing-cpp / QRGen** *(НОВОЕ в v1.3)* | https://github.com/zxing-cpp/zxing-cpp | C++, Kotlin / Apache-2.0 | Мгновенная генерация и сканирование QR-кодов для быстрого входа OmniID на E-Ink читалках, LAN-обмена и бумажного Recovery Key (0 GMS!). |
