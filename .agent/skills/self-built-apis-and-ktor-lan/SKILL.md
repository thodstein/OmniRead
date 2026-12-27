---
name: self-built-apis-and-ktor-lan
description: "Собственные API на Ktor и локальные протоколы: LAN Web-Reader REST/WS + foliate-js, KOSync, WebDAV, SMB, OpenAI-совместимый LAN-клиент (Ollama/LM Studio), CRDT/LWW."
---

# self-built-apis-and-ktor-lan

## Когда использовать
`core/sync-engine`, `server/omnisync-server`, LAN Web-Reader, синхронизация, локальный LLM.

## Правила
- **LAN Web-Reader:** `embeddedServer(CIO, port = 0)` на устройстве; REST: `/api/health`, `/api/auth/login` (OmniID), `/api/books`, `/api/books/{id}/file`, `/api/progress`, `/api/notes`; WebSocket `/ws/sync` для live-обновлений; статика `web/` с вендоренным `foliate-js`. Авторизация — сессионный токен (cookie/Bearer), привязка к LAN-интерфейсу, QR со ссылкой.
- **KOSync:** `/users/create`, `/users/auth`, `/sync` (поля `document`, `progress`, `percentage`, `device`, `device_id`) — совместимость с KOReader; MD5-хеш пароля как в протоколе KOSync (только для KOSync-совместимости).
- **WebDAV:** PROPFIND/GET/PUT/MKCOL/DELETE, Basic Auth, ETag; **SMB/CIFS:** клиент через `smbj`/аналог или документированный адаптер; **Syncthing** — обмен через папку-инбокс (файлы `.omniread`).
- **CRDT/LWW:** реплики — `Hlc(ts, counter, deviceId)`; регистры LWW для прогресса/настроек, OR-Set с tombstone для заметок/закладок/словаря; merge идемпотентен и коммутативен; позиция — «Машина времени» (стек 20 позиций).
- **OpenAI-compat LAN клиент:** `GET /v1/models`, `POST /v1/chat/completions` (stream SSE), без облака по умолчанию; адрес задаёт пользователь (Ollama/LM Studio/llama.cpp server).

## Чек-лист
- [ ] Тесты Ktor `testApplication` для LAN API и OmniSync-сервера; property-тест коммутативности merge.
- [ ] Сервер не логирует пароли/токены; `server/` собирается без Python (Gradle/Ktor или Rust).
