# Правило 01 — Python разрешён в инструментах, 0 GMS, 0 Firebase, 0 рекламы

- Python (v1.4.0+): разрешён для скриптов, утилит, сборки, интеграции доноров, обработки ассетов и конвертации (`tools/*.py`, CI-шаги). Приложение и сервер остаются Kotlin/C++/JS.
- Допустимые технологии: Kotlin (Compose/Coroutines/Ktor/Glance), C/C++ (NDK/JNI), Rust (UniFFI/CLI), Gradle Kotlin DSL, Bash, PowerShell, Python, GitHub Actions YAML, JavaScript/HTML для LAN Web-Reader.
- Запрещённые зависимости: `com.google.android.gms`, `com.google.firebase`, `com.google.android.play`, реклама/трекеры (`com.google.android.gms.ads`, Adjust, AppsFlyer, Facebook, Yandex Ads, `androidx.car.app`).
- Исключения для моделей: только готовые предобученные ONNX/GGML-пакеты; доступен любой открытый ресурс с атрибуцией в `THIRD_PARTY_NOTICES.md`.
- Гейт: `tools/policy-guard.sh` (Bash) / `tools/omni-guard` (Rust) — проверяет отсутствие GMS/Firebase/рекламы, дизайн-изоляцию, лицензии и ассеты.
