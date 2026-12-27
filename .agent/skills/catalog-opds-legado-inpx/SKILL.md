---
name: catalog-opds-legado-inpx
description: "Unified Book Catalog API: OPDS 1.2/2.0 (Atom/JSON-навигация), JSON Book Sources в формате Legado, .inpx (600k+ книг) потоково, Series & Author Radar, резолвер зеркал, DoH/SOCKS5/HTTP-прокси."
---

# catalog-opds-legado-inpx

## Когда использовать
`core/catalog-engine`, поиск и загрузка книг, метапоиск, радар серий, обновление каталогов.

## Правила
- **OPDS 1.2** (Atom XML) и **OPDS 2.0** (JSON) — один интерфейс `CatalogSource`; парсинг потоково (StAX / kotlinx.serialization), рекурсивная навигация по `link rel="subsection"` с ограничением глубины.
- **Legado JSON Book Sources**: поля `bookSourceUrl`, `bookSourceName`, `searchUrl`, `ruleSearch` (`bookList`, `name`, `author`, `bookUrl`, `coverUrl`), `ruleBookInfo`, `ruleToc`, `ruleContent`; поддержка `{{key}}`, `searchKey`, `page`, `@css:`/`@json:` селекторов (собственный мини-движок правил, regex — по необходимости). Внешние источники подключаются пользователем, дефолтный набор — только свободные OPDS/JSON-каталоги.
- **.inpx**: ZIP-архив с `*.inp` (UTF-8, поля через `\x04`); парсить потоково, хранить индекс в SQLite (FTS5), поиск <100 мс; `.zip`-книги в каталоге источника скачиваются по HTTP Range при необходимости.
- **Зеркала:** список URL на источник, health-check, автопереключение при 5xx/таймауте; **прокси:** HTTP/SOCKS5 (`ProxySelector`), **DoH** — через собственный `DohResolver` (RFC 8484 POST `application/dns-message`, bootstrap-IP для Cloudflare/Quad9).
- **Series & Author Radar**: периодическая проверка источников на новые книги отслеживаемых авторов/серий; результаты в `radar_events` с кнопкой «Загрузить в 1 тап».
- Дедупликация книг: SHA-256 файла + fuzzy-ключ `normalize(author)::normalize(title)`.

## Чек-лист
- [ ] Контрактные тесты: OPDS 1.2/2.0 XML/JSON фикстуры, Legado-правило, .inpx-фикстура, зеркала, DoH-ответ.
- [ ] Нет сетевых вызовов в конструкторах/инициализации; всё через внедряемый `HttpTransport`.
- [ ] `assets/catalogs/default_opds.json` и `book_sources.json` валидируются `tools/validate-catalogs.kts`.
