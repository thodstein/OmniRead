---
name: editorial-book-ui-compose
description: "Editorial Book Design на Material 3 для OmniRead (НЕ стиль BodyBuildHealth): палитры бумага/сепия/OLED/E-Ink, типографика, Multi-Book Tabs, Quote Cards на Canvas, 0 GMS."
---

# editorial-book-ui-compose

## Когда использовать
Любая работа в `app/` (Compose UI, темы, экраны библиотеки/ридера/настроек), Quote Cards, Glance-виджет.

## Правила
- Только собственные токены OmniRead: бумага `#F7F3EA`, чернила `#1C1A17`, сепия `#F3E6CE`, OLED `#000000`/`#E8E4DA`, акцент — приглушённый книжный (терракота/бордо), без неона и градиентов.
- Типографика: Literata / PT Serif / Atkinson Hyperlegible для текста, JetBrains Mono для кода и формул; межстрочный интервал и выключка настраиваются.
- Запрещено: любые цвета/компоненты/компоновки из BodyBuildHealth, фитнес-иконки, «дашбордные» карточки с метриками.
- Только Material 3 + Compose; никаких `com.google.android.gms`/`androidx.car.app`; иконки — `material-icons-core` или векторные drawable.
- Multi-Book Tabs: TabRow с 3–5 книгами, состояние каждой вкладки (позиция, тема) сохраняется.
- Quote Cards: рисуем на `Canvas` (`drawText`/`Paragraph`), экспорт PNG в `CacheDir/quotes/`, без внешних библиотек.
- E-Ink режим переключает тему на монохром и отключает анимации (см. навык `eink-turbo-and-epd`).

## Чек-лист
- [ ] Нет hex-литералов вне `ui/theme/`; нет анимаций в E-Ink.
- [ ] Контраст текст/фон ≥ 7:1 в E-Ink и ≥ 4.5:1 в остальных темах.
- [ ] Все строки — в `res/values/strings.xml` (RU/EN).
