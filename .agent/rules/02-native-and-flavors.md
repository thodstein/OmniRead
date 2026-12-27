# Правило 02 — Нативные библиотеки, flavors и API-гигиена

- **Flavors:** `full` (`arm64-v8a`; Sherpa-ONNX, whisper.cpp, Bergamot/slimt, PaddleOCR, sqlite-vec, llama.cpp, Android Auto, Glance) и `einkLite` (`arm64-v8a` + `armeabi-v7a`; RHVoice, Edge-TTS, Bergamot, без llama.cpp/whisper.cpp/sqlite-vec; ОЗУ <100 МБ, APK <35 МБ).
- **Один `libonnxruntime.so`:** Sherpa-ONNX и эмбеддинги используют одну библиотеку; дубликат в APK/модулях запрещён (проверка `policy-guard`).
- **Android Auto:** только `androidx.media3` `MediaLibraryService` + собственный водительский экран; `androidx.car.app` запрещён.
- **OEM E-Ink:** Onyx/Meebook/Bigme/Hisense — только Reflection или `compileOnly` заглушки; никаких проприетарных JAR в CI.
- **Чистое ядро:** бизнес-логика API живёт в JVM-модулях `core/*` (Kotlin/JVM 17), Android-модуль даёт тонкую обвязку (Context, PackageInstaller, AudioTrack, Canvas). Так тесты идут быстро и без эмулятора.
- **Сеть:** `HttpURLConnection`/Ktor-клиент; никаких вызовов `java.net.http.HttpClient` в коде, попадающем в APK (недоступен на Android < API 34 без desugaring).
