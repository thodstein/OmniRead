# Правило 01 — 0 Python, 0 GMS, 0 Firebase, 0 трекеров

- Python запрещён везде: `.py`, `requirements.txt`, `pyproject.toml`, вызовы `python`/`python3`/`pip` в скриптах, workflow, Gradle-задачах, Dockerfile, плагинах.
- Разрешённые языки: Kotlin (Compose/Coroutines/Ktor/Glance), C/C++ (NDK/JNI), Rust (UniFFI/CLI), Gradle Kotlin DSL, Bash, PowerShell, GitHub Actions YAML, JavaScript/HTML только для встроенного LAN Web-Reader (`foliate-js` и обвязка), Node допустим только как dev-инструмент для guard-обвязок (не в горячем пути продукта).
- Запрещены зависимости: `com.google.android.gms`, `com.google.firebase`, `com.google.android.play`, рекламные/аналитические SDK (`com.google.android.gms.ads`, Adjust, AppsFlyer, Facebook, Yandex Ads, `androidx.car.app`).
- Исключение для моделей: только готовые предконвертированные ONNX/GGML-пакеты; никакой конвертации весов скриптами на Python.
- Гейт: `tools/policy-guard.sh` (Bash) / `tools/omni-guard` (Rust) / задача `./gradlew policyGuard`.
