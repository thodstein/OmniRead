---
name: kotlin-pure-jvm-core-for-android
description: "Дополнительный навык OmniRead: бизнес-логика API в чистых Kotlin/JVM-модулях с внедряемым HTTP-транспортом, пригодная и для Android, и для JVM-тестов, и для сервера."
---

# kotlin-pure-jvm-core-for-android

## Когда использовать
Проектирование нового `core/*` модуля, рефакторинг логики из `app/` в ядро, написание быстрых тестов.

## Правила
- Модуль `core/<name>` — `kotlin("jvm")` + `jvmToolchain(17)`; зависимости: `kotlinx-coroutines-core`, `kotlinx-serialization-json` (по необходимости), тесты JUnit 4.
- Сеть: `fun interface HttpTransport { fun execute(HttpRequest): HttpResponse }` + `JdkHttpTransport` (HttpURLConnection, работает и на Android) + `FakeHttpTransport` в тестах. Никаких статических синглтонов сети.
- Время/ID: `Clock`/`Random` параметры с дефолтами; детерминизм в тестах.
- Android-специфика (Context, PackageInstaller, AudioTrack, Canvas, SQLite) — в `app/` или отдельном `androidMain`-адаптере, не в ядре.
- Сериализация: JSON-строки/DSL, без рефлексии и без kotlinx-serialization-плагина там, где можно обойтись — меньше связанность сборки.

## Чек-лист
- [ ] `./gradlew :core:<name>:test` проходит без Android SDK.
- [ ] Нет `android.*`, `java.net.http.*`, `androidx.*` импортов в ядре.
- [ ] Каждый публичный API-класс имеет хотя бы один контрактный тест.
