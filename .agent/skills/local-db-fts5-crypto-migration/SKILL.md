---
name: local-db-fts5-crypto-migration
description: "Room + FTS5 + SQLCipher, каноническая идентификация книг (SHA-256 + fuzzy author::title), Storage Autopilot, 1-click ZIP-бэкап, миграторы KOReader/Moon+/ReadEra, экспорт Obsidian/Anki."
---

# local-db-fts5-crypto-migration

## Когда использовать
`core/database`, хранение библиотеки/заметок/прогресса, бэкапы, миграции, приватные полки.

## Правила
- Схема: `books` (id, sha256, canonical_key, title, author, series, format, path, cover, added_at, status, hidden), `progress` (book_id, cfi, percent, paragraph, anchor32, stack_json), `notes`/`highlights`/`bookmarks`, `vocab`, `sync_outbox`, `radar_events`, FTS5-таблицы `books_fts` (при наличии — trigram/unicode61).
- **SQLCipher** — для приватной БД/скрытой полки; ключ запечатан Android Keystore, разблокировка `BiometricPrompt`.
- **Канонический ID:** SHA-256 файла (уровень 1) + `normalize(author)::normalize(title)` и текстовый якорь 32 символа вокруг курсора (уровень 2, кросс-форматный).
- **Бэкап:** 1-click ZIP (`manifest.json`, `library.json`, `notes/`, `progress.json`, опционально файлы книг и приватная БД в зашифрованном виде); экспорт совместим с импортом.
- **Миграторы:** KOReader (`metadata*.sqlite` или `*.lua` `["percent_finished"]`), Moon+ (`*.po`/бэкап), ReadEra (CSV/бэкап) — парсеры в Kotlin, устойчивые к отсутствию полей.
- **Obsidian:** `.md` с YAML frontmatter (title, author, tags, book_id) и подсветками/заметками; **Anki:** `.apkg`-совместимый экспорт или `notes.tsv` + `cards.tsv` (SM-2/FSRS поля).
- **Storage Autopilot:** выгрузка прочитанных тяжёлых книг в OmniSync/WebDAV/NAS, локально остаются метаданные/обложка/заметки; докачка в 1 тап.

## Чек-лист
- [ ] Экспорт → импорт бэкапа круговой тест.
- [ ] Миграторы тестируются на фикстурах форматов.
- [ ] Нет сырых SQL-конкатенаций с пользовательскими данными.
