---
name: ndk-jni-native-bridge
description: "Сборка C/C++ и Rust (NDK, CMake, cargo-ndk), единая libonnxruntime.so без дублей, Gradle Product Flavors full/einkLite, strip+LTO, JNI-мосты с безопасной деградацией."
---

# ndk-jni-native-bridge

## Когда использовать
Нативные библиотеки (`Sherpa-ONNX`, `whisper.cpp`, `RHVoice`, `slimt`, `sqlite-vec`, `llama.cpp`, `MuPDF`), UniFFI-обёртки, изменение `core/*-engine` нативной части.

## Правила
- **Один `libonnxruntime.so`**: кладётся в `app/src/main/jniLibs/<abi>/` или общий AAR; Sherpa-ONNX собирается с уже собранным ORT (`SHERPA_ONNX_ENABLE_PYTHON=OFF`, без бандла своей копии). `omni-guard` ищет дубли `libonnxruntime.so` в дереве и APK.
- Flavors: `full` → `arm64-v8a` + перечисленные движки; `einkLite` → `arm64-v8a`, `armeabi-v7a`, без llama.cpp/whisper.cpp/sqlite-vec, лёгкий RHVoice. Включать нативные зависимости через `fullImplementation`/`einkLiteImplementation`.
- CMake + Ninja из Android SDK; Rust — `cargo-ndk` (ABI 21+), `panic = "abort"`, `lto = true`, `strip`.
- JNI-мост: тонкий Kotlin `object XxxNative` с `external fun`; при `UnsatisfiedLinkError` — `isAvailable = false` и честная деградация в Kotlin-реализацию, не краш.
- В JVM-тестах нативные вызовы не требуются: логика разделяется на чистый Kotlin + адаптер.

## Чек-лист
- [ ] `tools/build-native-libs.sh` идемпотентен, кэширует исходники в `third_party/`.
- [ ] В APK нет двух `libonnxruntime.so` и нет `.so` из `full` в `einkLite`.
- [ ] Размеры: `eink-lite.apk < 35 МБ`, `arm64-v8a.apk < 85 МБ`.
