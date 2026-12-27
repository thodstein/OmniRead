---
name: book-parsers-and-reflow
description: "Всеядный ридер OmniRead: Readium Kotlin, быстрый FB2/FB2.ZIP, MuPDF/DjVuLibre, MOBI/AZW3, CBZ/CBR/CBT, DOCX, TXT/MD, PDF Reflow, TeX-переносы, PDF-слои аннотаций."
---

# book-parsers-and-reflow

## Когда использовать
`core/reader-engine`, импорт книг, оглавление, пагинация, reflow PDF/DJVU, комиксы, техкниги.

## Правила
- Форматы: `EPUB` (Readium), `PDF/DJVU` (MuPDF + DjVuLibre), `FB2/FB2.ZIP` (собственный быстрый парсер в `core/reader-engine`), `MOBI/AZW3` (KindleUnpack-подобный разбор + MuPDF fallback), `TXT/MD` (авто-кодировка через Book Doctor), `DOCX` (OOXML → HTML), `CBZ/CBR/CBT` (архивы изображений).
- **FB2-парсер** обязан быть потоковым (StAX/`XmlPullParser`) и читать `FB2.ZIP` напрямую из `ZipInputStream`, не разворачивая файл целиком; кодировки `windows-1251`/`koi8-r`/`utf-8` определяются по XML-декларации и байтовому префиксу.
- **Reflow** PDF/DJVU: извлечение текстовых блоков по колонкам (MuPDF `stext`), сортировка по колонкам и Y, склейка дефисов, повторная вёрстка в HTML/Compose; при отсутствии текстового слоя — OCR (навык `offline-translate-ocr-dictionaries`).
- **Переносы:** `assets/hyphenation/` (TeX-паттерны Liang, RU/EN + 40 языков), чистая Kotlin-реализация (без `libhyphen`).
- **Комиксы:** режимы страница/разворот/RTL, кадр-за-кадром (эвристика по светлым промежуткам), обрезка полей; техкниги — моноширинный шрифт и подсветка кода/формул.
- Аннотации: `PdfAnnotationLayer` — стандартный PDF-слой поверх оригинала (не перезаписывать исходный файл).

## Чек-лист
- [ ] `tools/test-formats.kts` + JUnit-корпус на эталонных и битых файлах (`CP1251 FB2`, `EPUB3`, `PDF`, `CBZ`).
- [ ] Нет загрузки всего файла в память для >20 МБ книг.
- [ ] `Book Doctor` вызывается автоматически при ошибке парсинга.
