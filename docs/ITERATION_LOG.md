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

**Итерации 1–5 (v0.2.0 … v1.0.0):** выполняются следующими коммитами; каждая запись будет добавляться сюда с фактическим перечнем сделанного и результатами `policy-guard` / `test-apis` / `./gradlew test`.
