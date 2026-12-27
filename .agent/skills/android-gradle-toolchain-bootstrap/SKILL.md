---
name: android-gradle-toolchain-bootstrap
description: "Дополнительный навык OmniRead: локальная сборка Android без Studio — wrapper Gradle 8.14.3, AGP 8.13.0, Kotlin 2.2.20, JDK 21, compileSdk 36, flavors full/einkLite, подпись из env."
---

# android-gradle-toolchain-bootstrap

## Когда использовать
Любая работа с Gradle/Android-сборкой, обновление зависимостей, добавление модуля.

## Правила
- Базовые версии: Gradle **8.14.3**, AGP **8.13.0**, Kotlin **2.2.20**, Compose BOM **2025.12.01**, JDK 21 (toolchain 17 для Kotlin/Java), compileSdk/targetSdk 36, minSdk 26. Версии — только в `gradle/libs.versions.toml`.
- `local.properties` (`sdk.dir=...`) — в `.gitignore`; в CI SDK ставится `android-actions/setup-android` или предустановлен на `ubuntu-latest`.
- Flavors задаются в `app/build.gradle.kts`: `flavorDimensions += "edition"`, `productFlavors { create("full"); create("einkLite") }`, `abiFilters` внутри flavor; зависимости — `"fullImplementation"(...) `.
- Подпись: `signingConfigs.release` создаётся, только если заданы env `OMNIREAD_KEYSTORE_PATH|BASE64`, `OMNIREAD_KEYSTORE_PASSWORD`, `OMNIREAD_KEY_ALIAS`, `OMNIREAD_KEY_PASSWORD` и файл существует; иначе release-сборка без подписи (CI публикует только подписанные).
- Чистое ядро: `kotlin("jvm")`-модули без Android-зависимостей → быстрые тесты `./gradlew test`.
- Известные ловушки: не использовать `java.net.http.HttpClient` в Android-коде; `namespace` обязателен в AGP 8+; `buildFeatures { compose = true }` + плагин `kotlin.plugin.compose` (Kotlin 2.x); при нехватке памяти — `org.gradle.jvmargs=-Xmx3g`.

## Чек-лист
- [ ] `gradlew.bat --version` показывает 8.14.3.
- [ ] `gradlew.bat test` зелёный без Android SDK (для JVM-модулей).
- [ ] CI и локальная сборка используют один и тот же wrapper.
