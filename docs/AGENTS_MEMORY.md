# Память агента OmniRead

> Формат: `- YYYY-MM-DD · **область** — факт (источник)`. Инструменты `project_learn`/`project_learn_skill` в текущей среде OpenCode не зарегистрированы — записи добавляются вручную по тем же правилам. Полный реестр арсенала: `docs/AGENT_TOOLKIT_REGISTRY.md`.

- 2026-12-28 · **environment** — В среде OpenCode этой сессии инструменты `project_learn` / `project_learn_skill` отсутствуют (вызов `tools.project_learn` → `Unknown tool`), хотя на них ссылается `commands/max.md`. Уроки фиксируем вручную в этом файле (`.opencode/utils/learning.ts`-механика из BodyBuildHealth не подключена).
- 2026-12-28 · **environment** — Локально: JDK 21 (`D:\tools\jdk-21`), Android SDK в `C:\Users\thods\AppData\Local\Android\Sdk` (platforms 35/36/36.1/37, build-tools 35/36, NDK 28.2/30.0, CMake 3.22.1), `cargo-ndk` 4.1.2, `gh` 2.92.0 залогинен как `thodstein` (scopes: gist, read:org, repo, workflow). `gradle` и `kotlinc` в PATH отсутствуют, `bash` доступен только как `C:\Program Files\Git\bin\bash.exe`.
- 2026-12-28 · **process** — Документы в корне репозитория — это v1.3 FINAL (40 фич, 13 API, 45 доноров, 15 навыков, 13 инструментов, AGPLv3, OmniID), а текст `/max` в автоматизации — устаревший v1.2 (32 фичи, 12 API, GPLv3). Приоритет у документов v1.3.
