---
name: offline-translate-ocr-dictionaries
description: "Offline Translate, OCR & Dictionary API: Bergamot/slimt, PaddleOCR/MNN, парсеры StarDict/MDict/DSL/Wiktionary, Vocabulary Builder и % понятности, билингвальное чтение, LibreTranslate fallback по собственному HTTP-протоколу."
---

# offline-translate-ocr-dictionaries

## Когда использовать
`core/translate-engine`, перевод абзацев/книг, OCR сканов, словари, изучение языков.

## Правила
- **Перевод:** `Translator` → `BergamotTranslator` (модели `*.bin`/`config` из `models-v1`, нативный мост `slimt` через JNI; при отсутствии — `LibreTranslateClient` на собственный HTTP-клиент к выбранному пользователем инстансу; в офлайне — `DictionaryTranslator`). Никаких проприетарных API.
- **OCR:** `OcrEngine` → PaddleOCR (MNN, ONNX-модели det/rec/cls), препроцессинг: deskew, бинаризация, масштаб; постобработка RU/EN.
- **Словари:** `StarDict` (`.ifo/.idx/.dict[.dz]` c `dictzip`-распаковкой), `MDict` (`.mdx` заголовки/ключи), `DSL` (DSL-теги), `Wiktionary` (JSONL Kaikki). Единый индекс в SQLite FTS5.
- **Vocabulary Builder:** слово из словаря + контекст → карточка SRS; статусы `NEW/LEARNING/KNOWN`; **% понятности** = доля токенов текста в словаре/известных словах; подсветка в ридере.
- **Параллельное чтение:** абзац-в-абзац (оригинал + перевод), перевод по требованию и кэш переводов в БД.

## Чек-лист
- [ ] Парсеры словарей не требуют нативных библиотек, кроме опционального JNI перевода/OCR.
- [ ] Контрактные тесты: StarDict-фикстура, DSL-разбор, % понятности, кэш переводов, LibreTranslate-клиент на моке.
- [ ] Модели — только готовые, с SHA-256.
