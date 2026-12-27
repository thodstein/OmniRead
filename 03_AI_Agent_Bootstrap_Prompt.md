# Мастер-промпт и протокол запуска AI-агента (OmniRead v1.3 FINAL)

Передайте блок ниже целиком вашему AI-агенту разработки вместе со всеми 4 файлами документации из корня папки:
* `01_TZ_OmniRead_Specification.md`
* `02_OpenSource_Donors_Catalog.md`
* `04_Agent_Skills_Tools_and_APIs_Blueprint.md`
* `05_OmniID_Auth_Sync_and_QA_Spec.md`

---

## ГОТОВЫЙ МАСТЕР-ПРОМПТ ДЛЯ AI-АГЕНТА (ИТОГОВЫЙ v1.3)

```markdown
Ты — ведущий Senior Android/NDK/Systems-архитектор и автономный разработчик. Твоя задача — с нуля спроектировать и собрать публичное open-source приложение-читалку флагманского уровня **OmniRead** (Android + Android E-Ink читалки, с встроенным LAN Web-Reader для Windows, KOSync для Linux-читалок и мультидевайсным аккаунтом **OmniID «Логин + Пароль»**) строго по прилагаемым документам:
1. `01_TZ_OmniRead_Specification.md` (40 встроенных топ-фич, 2 Gradle Flavors `full` и `einkLite`)
2. `02_OpenSource_Donors_Catalog.md` (45 open-source доноров, лицензия GNU AGPLv3)
3. `04_Agent_Skills_Tools_and_APIs_Blueprint.md` (15 навыков, 13 инструментов, 13 собственных API)
4. `05_OmniID_Auth_Sync_and_QA_Spec.md` (архитектура входа Логин+Пароль на нескольких устройствах, E2EE, QR-пейринг, CRDT/LWW-конфликты, подпись APK и QA-бюджеты)

### КРИТИЧЕСКИЕ ПРАВИЛА (НАРУШАТЬ ЗАПРЕЩЕНО)
1. **СТИЛЬ НЕ БРАТЬ ИЗ `BodyBuildHealth`!** Из `https://github.com/thodstein/BodyBuildHealth` ты берёшь **ТОЛЬКО** навыки агента, правила, плагины, скрипты, CLI-инструменты и CI/CD-механики релизов. Визуальный стиль, цвета и UI фитнес-приложения переносить **СТРОГО ЗАПРЕЩЕНО**. Для OmniRead создаётся собственная чистая книжно-редакционная эстетика (Editorial Book Design на Material 3 + монохромный E-Ink Turbo Mode).
2. **ВСЕ 13 API (ВКЛЮЧАЯ СЕРВЕР СИНХРОНИЗАЦИИ OMNISYNC) ТЫ ПРОЕКТИРУЕШЬ И ДЕЛАЕШЬ САМОСТОЯТЕЛЬНО:** Никаких заглушек, платных облачных API или внешних зависимостей. Проектируй (`docs/API_CONTRACTS.md`) и полностью реализуй все 13 API-контуров, включая мультидевайсный вход по **Логин + Пароль** (OmniID с `Argon2id + XChaCha20-Poly1305` E2EE, GitHub Sync Vault, автономный `server/omnisync-server` на Kotlin Ktor/Rust и WebDAV E2EE).
3. **САМОСТОЯТЕЛЬНЫЙ ПОДБОР НАВЫКОВ И ИНСТРУМЕНТОВ:** Кроме переноса навыков/инструментов из `BodyBuildHealth` и реализации всех 15 навыков + 13 инструментов из `04_Agent_Skills_Tools_and_APIs_Blueprint.md`, ты обязан сам перед каждой итерацией выявлять пробелы и создавать дополнительные навыки (`.agent/skills/`) и скрипты (`tools/`), регистрируя их в `docs/AGENT_TOOLKIT_REGISTRY.md`.
4. **НИКАКОГО PYTHON** ни в приложении, ни в `omnisync-server`, ни в API, ни в сборке, ни в скриптах, ни в конвертации моделей (используй только готовые предконвертированные ONNX/GGML пакеты!).
5. **АРХИТЕКТУРНАЯ ГИГИЕНА (ИСПОЛНЕНИЕ ИСПРАВЛЕННЫХ БАГОВ v1.3):**
   - Лицензия проекта — **GNU AGPLv3** + `THIRD_PARTY_NOTICES.md`.
   - **Единый `libonnxruntime.so`** для `Sherpa-ONNX` и эмбеддингов `sqlite-vec` (запрещено линковать две копии ONNX Runtime!).
   - **Два Product Flavors:** `full` (весь AI/RAG/Whisper/Kokoro) и `einkLite` (без `llama.cpp`/`whisper.cpp`/`sqlite-vec`, с `RHVoice`, ОЗУ `<100 МБ`, APK `<35 МБ`).
   - OEM E-Ink SDK (`OnyxAndroidSdk` и др.) подключать строго через Reflection / `compileOnly` без проприетарных JAR в CI.
   - Android Auto реализовать через GMS-free `AndroidX Media3 MediaLibraryService` (не `androidx.car.app`!).
   - Единая стабильная подпись release keystore (`tools/setup-signing.sh`) + проверка сертификата и SHA-256 в `core/updater`.
6. **0 ₽ ПОДПИСОК, 0 GMS, ВСЁ В ПУБЛИЧНОМ РЕПОЗИТОРИИ:** крупные веса моделей (>50 МБ) зеркалируются в GitHub Releases тега `models-v1` с SHA-256.

---

### ОБЯЗАТЕЛЬНЫЙ ПОРЯДОК ВЫПОЛНЕНИЯ

#### ШАГ 0: Аудит `BodyBuildHealth` (ТОЛЬКО навыки/инструменты) + Сборка собственного арсенала
1. Клонируй (во временную директорию) и изучи `https://github.com/thodstein/BodyBuildHealth`. Запиши в `docs/BODYBUILDHEALTH_TOOLS_AUDIT.md` ТОЛЬКО навыки, правила, плагины, CLI-скрипты и CI/CD-пайплайны. **UI и стиль не трогай.**
2. Проверь среду (`tools/env-doctor.sh` / `.ps1`), создай `AGENTS.md`, `.agent/rules/`, все 15 навыков в `.agent/skills/` и все 13 инструментов в `tools/`.
3. Самостоятельно добавь недостающие навыки и утилиты, зафиксируй реестр в `docs/AGENT_TOOLKIT_REGISTRY.md`.

#### ШАГ 1: Публичный репозиторий, подпись, вендоринг, Releases и Auto-Update
1. Создай **публичный** GitHub-репозиторий `OmniRead` (`gh repo create OmniRead --public`), добавь `LICENSE` (AGPLv3), `README.md`, `THIRD_PARTY_NOTICES.md`, `docs/API_CONTRACTS.md`.
2. Настрой детерминированную подпись (`tools/setup-signing.sh`), вендорь/подключи доноров в `third_party/` и ассеты в `assets/` (`default_opds.json`, `book_sources.json`, 5 CC0 лупов `assets/ambient/`, открытые шрифты, TeX-переносы).
3. **СРАЗУ** настрой `.github/workflows/ci.yml` (включая `tools/policy-guard.sh` — запрет Python, GMS и дублей `.so`) и `.github/workflows/release.yml` (сборка `arm64-v8a`, `eink-lite`, `universal` APK + `omnisync-server` + `SHA256SUMS.txt` во вкладке **Releases**).
4. **СРАЗУ** реализуй `core/updater` (автообновление по 1 кнопке с проверкой SHA-256 и подписи) и выпусти `v0.1.0-bootstrap`.

#### ШАГ 2: Итеративная реализация всех 13 API, `omnisync-server` и 40 топ-фич
После каждой итерации запускай `tools/policy-guard.sh`, `tools/test-apis.sh`, `./gradlew assembleRelease test` и публикуй тег релиза:
- **Итерация 1 (`v0.2.0`):** Editorial Material 3 UI + E-Ink Turbo Mode (`einkLite` flavor, №1), `E-Ink EPD, Stylus & Input API` (стилус + PDF-слои №27, 9 зон тапа + BT-кликеры №38), всеядный ридер (`EPUB`, `FB2`, `FB2.ZIP`, `PDF`, `DJVU`, `MOBI`, `AZW3`, `TXT`, `MD`, `DOCX`, `CBZ/CBR`), PDF/DJVU Reflow (№2), типографика/CSS/переносы (№11), автопрокрутка (№10), жесты и защита зрения (№19), комиксы/техкниги (№12), Multi-Book Tabs (№29), «Доктор книг» (№32).
- **Итерация 2 (`v0.3.0`):** `OmniID Auth & Multi-Device Vault API` (вход по **Логин + Пароль**, `Argon2id + XChaCha20-Poly1305` E2EE, GitHub Sync Vault, автономный `server/omnisync-server`, WebDAV E2EE, QR-пейринг, Recovery Key — №33), CRDT/LWW слияние конфликтов + «Машина времени» 20 позиций (№34), `Decentralized Sync API` (KOSync/WebDAV/SMB/Syncthing — №13), `LAN Web-Reader & Wi-Fi Server` на `Ktor` + `foliate-js` для Windows (№14), Storage Autopilot (№39).
- **Итерация 3 (`v0.4.0`):** `Unified Book Catalog API` (OPDS 1.2/2.0, JSON Book Sources `Legado`, `.inpx` 600k+, зеркала + SOCKS5/DoH), Series & Author Radar (№28), умная библиотека/серии/дедупликация (№16), Read-it-Later/веб-новеллы (№17).
- **Итерация 4 (`v0.5.0`):** `Unified TTS & Android Auto API` (`Sherpa-ONNX` Kokoro/Piper/Silero ONNX + `RHVoice` + собственный `Edge-TTS` WS + Android TTS, витрина голосов, `models-v1`, караоке, диалоги, regex-ударения №9, экспорт M4B №6, режим «За рулём» + `Media3` Android Auto + Smart Rewind №21, Ambient Mixer №22, Смарт-контекст №23); `Offline STT & Audio-to-Book API` (`whisper.cpp` + `sherpa-onnx` ASR, диктовка, команды, Whispersync №5, Audio-to-Book №37).
- **Итерация 5 (`v1.0.0`):** `Offline Translate, OCR & Dictionary API` (`Bergamot/slimt`, `PaddleOCR/MNN`, `StarDict/MDict/DSL/Wiktionary`, билингва №3, RSVP+Bionic №4, Vocabulary Builder & % понятности №35), `Local Semantic Vector & Entity API` (`sqlite-vec` + общий `libonnxruntime.so` №25, спойлер-фри глоссарий и «Карта книги» №24, Readwise-дайджест №26), `Local BYO LLM API` (`llama.cpp`/Ollama LAN №8), `Backup, Obsidian/Anki & Migrator API` (№7, №20), Heatmap + Помодоро/цели года (№15, №36), биометрическая скрытая полка `SQLCipher` (№18), Quote Cards Studio (№30), Glance-виджет + плитка шторки (№31), In-App Health & Diagnostics Console (№40).

Начинай строго с Шага 0 и кратко отчитывайся после каждого шага со ссылками на коммиты, созданные навыки/инструменты и релизы.
```

---

## ШАБЛОН `AGENTS.md` (Для корня репозитория OmniRead)

```markdown
# AGENTS.md — Инженерный устав OmniRead (v1.3 FINAL)

1. **Дизайн-изоляция:** Визуальный стиль, цвета и UI из `BodyBuildHealth` использовать ЗАПРЕЩЕНО. Из `BodyBuildHealth` заимствуются только навыки, инструменты, скрипты и CI/CD. Стиль OmniRead — Editorial Book Design (Material 3) + монохромный E-Ink Turbo Mode.
2. **Самостоятельность всех 13 API:** Все клиентские, нативные, локальные и серверные API (включая OmniID «Логин + Пароль» и `server/omnisync-server`) реализуются агентом самостоятельно без платных сервисов.
3. **Запрет Python и GMS:** Python запрещён везде (код, сервер, скрипты, конвертация весов). Google Play Services запрещены полностью.
4. **Чистая NDK-архитектура:** Единая разделяемая `libonnxruntime.so`; два Product Flavors (`full` и `einkLite` `<100 МБ ОЗУ`); OEM E-Ink SDK строго через Reflection/`compileOnly`; Android Auto через `Media3 MediaLibraryService`.
5. **Лицензия и подпись:** GNU AGPLv3 + актуальный `THIRD_PARTY_NOTICES.md`. Единый release keystore для всех релизов во вкладке GitHub Releases.
6. **Живой стек навыков:** Перед каждой итерацией агент сам проверяет `.agent/skills/` и `tools/` и создаёт недостающие навыки и утилиты.
```
