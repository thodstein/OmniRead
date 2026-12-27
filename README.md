# OmniRead

**Свободная флагманская читалка для Android, Android E-Ink читалок, Windows (LAN Web-Reader) и Linux-читалок (KOSync).**
0 ₽ подписок · 0 рекламы · 0 телеметрии · 0 Google Play Services · 0 Python · только свободные лицензии (GNU AGPLv3).

> **English (short):** OmniRead is a free, open-source (AGPLv3), GMS-free ebook reader for Android and E-Ink devices with a built-in Ktor LAN Web-Reader, KOSync/WebDAV/SMB sync, multi-device E2EE account (OmniID), offline TTS/STT/translation/dictionaries, local RAG search and GitHub Releases auto-update. No Python, no paid cloud APIs, no trackers.

## Статус

Проект развивается итерациями по ТЗ v1.3 FINAL (`01_TZ_OmniRead_Specification.md`, `02_OpenSource_Donors_Catalog.md`, `04_Agent_Skills_Tools_and_APIs_Blueprint.md`, `05_OmniID_Auth_Sync_and_QA_Spec.md`). Честный журнал итераций и объём реализованного — в [`docs/ITERATION_LOG.md`](docs/ITERATION_LOG.md).

| Релиз              | Содержимое                                                                                                                                                                                                                              | Статус        |
| ------------------ | --------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- | ------------- |
| `v0.1.0-bootstrap` | Editorial Material 3 UI (4 темы + E-Ink Turbo), flavors `full`/`einkLite`/`universal`, API #7 GitHub Releases Auto-Update с SHA-256 и проверкой сертификата, CI/CD release-пайплайн, агентский арсенал (15+5 навыков, 13+ инструментов) | см. Releases  |
| `v0.2.0`           | E-Ink EPD/Stylus/Keys API, всеядный ридер, Book Doctor, библиотека/полки                                                                                                                                                                | запланировано |
| далее              | см. `docs/ITERATION_LOG.md`                                                                                                                                                                                                             | запланировано |

## Скачать

Готовые APK публикуются во вкладке **[Releases](../../releases/latest)**:

- `OmniRead-arm64-v8a.apk` — полный flavor `full` для ARM64;
- `OmniRead-eink-lite.apk` — лёгкий `einkLite` для E-Ink читалок;
- `OmniRead-universal.apk` — универсальный;
- `SHA256SUMS.txt` — контрольные суммы для встроенного автообновления.

## Возможности (целевой продукт по ТЗ v1.3 — 40 фич)

- **E-Ink Turbo Mode:** монохром `#FFF/#000`, рамки 1 dp, 0 анимаций, Reflection-адаптеры EPD, стилус и PDF-слои, 9 зон тапа, BT-кликеры.
- **Всеядный ридер:** EPUB, FB2/FB2.ZIP, PDF, DJVU, MOBI, AZW3, TXT, MD, DOCX, CBZ/CBR/CBT; PDF/DJVU Reflow; TeX-переносы; Multi-Book Tabs.
- **Каталоги:** OPDS 1.2/2.0, Legado JSON Book Sources, `.inpx` (600k+), Series & Author Radar, зеркала + SOCKS5/DoH.
- **TTS/STT:** Sherpa-ONNX (Kokoro/Piper/Silero), RHVoice, собственный Edge-TTS WebSocket-клиент, системный TTS; караоке, диалоги, режим «За рулём» (Media3 Android Auto), Smart Rewind, Ambient Mixer, экспорт M4B; whisper.cpp + sherpa-onnx ASR, Whispersync, Audio-to-Book.
- **Перевод и словари:** Bergamot/slimt, PaddleOCR/MNN, StarDict/MDict/DSL/Wiktionary, Vocabulary Builder и % понятности, билингвальное чтение.
- **Local RAG:** `sqlite-vec` + FTS5, спойлер-фри глоссарий и «Карта книги», «Дайджест памяти».
- **Синхронизация:** OmniID «Логин + Пароль» (Argon2id + XChaCha20-Poly1305, GitHub Sync Vault / собственный OmniSync Server / WebDAV E2EE), QR-пейринг, CRDT/LWW-слияние, KOSync, WebDAV, SMB, Syncthing-инбокс, LAN Web-Reader на Ktor + foliate-js.
- **Автообновление:** кнопка «Проверить и установить обновление» в Настройках — GitHub Releases, подбор варианта, прогресс, SHA-256 и проверка сертификата, `PackageInstaller`.
- **Утилиты:** Book Doctor, Quote Cards Studio, Glance-виджет, плитка Quick Settings, Backup ZIP, миграторы KOReader/Moon+/ReadEra, Obsidian/Anki, Health Console.

Точный объём реализованного на текущем коммите всегда указан в `docs/ITERATION_LOG.md` (без обещаний сверх сделанного).

## Структура репозитория

```
.agent/rules/        устав и рабочие договорённости агента
.agent/skills/       15 базовых + 5 собственных навыков (SKILL.md)
app/                 Android UI (Compose Material 3, Editorial Book Design, flavors full/einkLite/universal)
core/                API-модули (JVM-ядро): updater и последующие 12 контуров
server/              OmniSync Server (Ktor, self-hosted, без Python)
tools/               13+ инструментов: env-doctor, policy-guard (+ Rust omni-guard), test-apis, setup-signing,
                     release, sync-donors, build-models-manifest, validate-catalogs.kts, test-formats.kts, ...
assets/              каталоги OPDS/Legado, шрифты OFL, TeX-переносы, CC0-лупы, правила TTS, манифест моделей
third_party/         donors.json (45 доноров, пины коммитов); исходники вендорятся по требованию
docs/                ТЗ, аудит BodyBuildHealth (только тулинг), контракты API, реестр арсенала, журнал итераций
```

## Сборка

Требования: JDK 17+ (проверено на 21), Android SDK (platform 36, build-tools 36), Rust + cargo (для `omni-guard`). Python не нужен.

```bash
# Windows (PowerShell 5.1+ / cmd)
powershell -ExecutionPolicy Bypass -File tools\env-doctor.ps1
gradlew.bat test
gradlew.bat :app:assembleFullDebug :app:assembleEinkLiteRelease :app:assembleUniversalRelease

# Git Bash / Linux / CI
bash tools/policy-guard.sh
bash tools/test-apis.sh
./gradlew test
./gradlew :app:assembleFullRelease :app:assembleEinkLiteRelease :app:assembleUniversalRelease
```

### Релиз и подпись

```bash
# один раз: keystore + 4 секрета GitHub (KEYSTORE_BASE64, KEYSTORE_PASSWORD, KEY_ALIAS, KEY_PASSWORD)
bash tools/setup-signing.sh          # или: powershell -File tools\setup-signing.ps1

# релиз: бамп версии, коммит, тег vX.Y.Z, push → .github/workflows/release.yml
bash tools/release.sh 0.2.0 --notes "Что вошло в релиз"
```

`release.yml` собирает три подписанных APK, проверяет подпись через `apksigner` и совпадение отпечатка с `app/signing-fingerprint.txt`, формирует `SHA256SUMS.txt` и публикует GitHub Release. Без секретов подписи релиз не публикуется (кроме явного `allow_unsigned=true` для bootstrap-артефакта).

## Безопасность и приватность

- Нет GMS, Firebase, рекламных и аналитических SDK (`tools/policy-guard.sh` валит сборку при их появлении).
- OmniID: пароль никогда не покидает устройство; сервер/бэкенд видит только `AuthProof` и зашифрованные XChaCha20-Poly1305 дельты.
- Keystore и секреты никогда не коммитятся (`.gitignore`).

## Лицензия

GNU Affero General Public License v3.0 — см. [`LICENSE`](LICENSE). Уведомления сторонних компонентов — [`THIRD_PARTY_NOTICES.md`](THIRD_PARTY_NOTICES.md). Шрифты — OFL 1.1, фоновые лупы — CC0 1.0.
