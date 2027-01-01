# AGENTS.md — инженерный устав OmniRead (v1.3 FINAL)

> Источник истины по продукту: `01_TZ_OmniRead_Specification.md`, `02_OpenSource_Donors_Catalog.md`, `04_Agent_Skills_Tools_and_APIs_Blueprint.md`, `05_OmniID_Auth_Sync_and_QA_Spec.md`.
> Мастер-промпт и порядок итераций: `03_AI_Agent_Bootstrap_Prompt.md`. При расхождении с более старыми промптами (32 фичи / 12 API / GPLv3) действует v1.3 FINAL: **40 фич, 13 API, 45 доноров, 15 навыков, 13 инструментов, GNU AGPLv3**.

## 1. Незыблемые правила

1. **Дизайн-изоляция.** Визуальный стиль, цвета, шрифты, компоненты и компоновка `BodyBuildHealth` ЗАПРЕЩЕНЫ. Из `BodyBuildHealth` берутся только навыки, правила, плагины, скрипты, CLI и CI/CD-механики (см. `docs/BODYBUILDHEALTH_TOOLS_AUDIT.md`). Стиль OmniRead — Editorial Book Design (Material 3) + монохромный E-Ink Turbo Mode.
2. **Все 13 API — собственные.** Никаких заглушек, платных SaaS и «магических» внешних зависимостей. Контракты — в `docs/API_CONTRACTS.md`, контрактные тесты — `tools/test-apis.sh`.
3. **Python разрешён в инструментах (v1.4.0).** Скрипты, утилиты, сборка, интеграция доноров, обработка ассетов и конвертация могут использовать Python (только stdlib или явно зафиксированные зависимости). Android-приложение и сервер остаются Kotlin/C++/JS; запрет Python снят в `tools/policy-guard.sh` (`tools/omni-guard`).
4. **0 GMS / Firebase / рекламы / трекеров.** Гейт тот же.
5. **Нативная гигиена.** Единая разделяемая `libonnxruntime.so` (без дублей); два flavor: `full` и `einkLite` (`<100 МБ` ОЗУ, `<35 МБ` APK); OEM E-Ink SDK — только Reflection/`compileOnly`; Android Auto — `Media3 MediaLibraryService` (не `androidx.car.app`).
6. **Лицензия и подпись.** GNU AGPLv3 + живой `THIRD_PARTY_NOTICES.md`. Единый release keystore (`tools/setup-signing.sh`), SHA-256 + сертификат в `core/updater`.
7. **0 ₽.** Всё бесплатно, всё в публичном репозитории; крупные веса (>50 МБ) — в GitHub Releases тега `models-v1` с SHA-256.

## 2. Структура

- `.agent/rules/` — устав и рабочие договорённости; `.agent/skills/` — навыки (15 базовых + дополнительные); `docs/AGENT_TOOLKIT_REGISTRY.md` — реестр.
- `tools/` — CLI/скрипты (Bash/PowerShell/Kotlin/Rust, без Python); `tools/omni-guard` — Rust CLI-страж политик.
- `core/*` — 13 API-контуров; `app/` — Android UI (Compose, Material 3, Glance, Drive Mode); `server/omnisync-server/` — Ktor-сервер OmniSync.
- `third_party/` — вендоренные доноры (манифест + пины); `assets/` — каталоги, шрифты, переносы, ambient-лупы, правила TTS, `models_manifest.json`.

## 3. Команды

```bash
# Windows: используйте tools/*.ps1 или Git Bash (C:\Program Files\Git\bin\bash.exe)
powershell -ExecutionPolicy Bypass -File tools/env-doctor.ps1
bash tools/policy-guard.sh              # запрет Python/GMS/дублей .so + лицензии
bash tools/test-apis.sh                 # JUnit/контрактные тесты всех модулей + сервера
./gradlew test assembleDebug            # JVM-тесты и отладочная сборка
./gradlew :app:assembleFullRelease :app:assembleEinkLiteRelease
bash tools/release.sh 0.2.0             # бамп версии, коммит, тег vX.Y.Z, push → GitHub Release
```

## 4. Рабочий цикл итерации

1. Прочитать релевантный навык в `.agent/skills/` и контракт API.
2. Реализовать/обновить контракт + код + тесты (чистое ядро — в JVM-модулях, Android-обвязка — тонкая).
3. Прогнать `policy-guard`, `test-apis`, `./gradlew test`, при возможности `assembleRelease`.
4. Автономно добавить недостающие навыки/инструменты и вписать их в реестр.
5. Обновить `docs/ITERATION_LOG.md`, выпустить релиз, отчитаться со ссылками.

## 5. Известные ограничения среды

- В текущей среде OpenCode инструменты `project_learn` / `project_learn_skill` не зарегистрированы: факты и уроки пишем вручную в `docs/AGENTS_MEMORY.md` по тем же правилам (дата · область — факт · источник).
- Локальный `gradle` в PATH может отсутствовать — используйте `gradlew.bat` / `./gradlew` (wrapper 8.14.3).
- PowerShell 5.1: stderr нативных команд при `2>&1` и `ErrorActionPreference=Stop` становится terminating error — проверяйте `$LASTEXITCODE` вручную.
