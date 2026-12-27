---
name: github-releases-and-autoupdate
description: "GitHub Releases и автообновление OmniRead: единый release keystore, release.yml (arm64-v8a, eink-lite, universal, omnisync-server, SHA256SUMS.txt), models-v1, core/updater с проверкой SHA-256 и сертификата."
---

# github-releases-and-autoupdate

## Когда использовать
Релизы, подпись, `core/updater`, `release.yml`, `models_manifest.json`, зеркало моделей.

## Правила
- **Keystore:** `tools/setup-signing.sh` (или `.ps1`) создаёт `omniread-release.jks` (RSA 4096, 10000 дней), кодирует в Base64 и через `gh secret set` кладёт `KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`; файл — в `.gitignore`, отпечаток SHA-256 — в `app/signing-fingerprint.txt`.
- **versionCode:** `major*1_000_000 + minor*1_000 + patch` (`0.1.0` → 1000). Считается `tools/bump-version.sh` и Gradle одинаково.
- **release.yml:** по тегу `v*`: guard → JVM-тесты → сборка flavor-APK → `apksigner verify` → переименование в `OmniRead-arm64-v8a.apk`, `OmniRead-eink-lite.apk`, `OmniRead-universal.apk` → `SHA256SUMS.txt` → `omnisync-server` → `gh release create/upload`. Без секретов — явная ошибка-инструкция (кроме bootstrap-режима с явным флагом).
- **core/updater:** `GitHubReleasesClient` (`/repos/{owner}/{repo}/releases/latest`, `/releases/tags/{tag}`, ETag, `Accept: application/vnd.github+json`, таймаут, прокси) → `AssetSelector` (einkLite → `OmniRead-eink-lite.apk`, иначе `OmniRead-arm64-v8a.apk`, universal-фолбэк; ABI arm64 vs armeabi) → загрузка с прогрессом → `Sha256` + парсинг `SHA256SUMS.txt` → `CertificateVerifier` (сравнение SHA-256 отпечатка подписи APK) → `PackageInstaller`/`FileProvider` на Android.
- **models-v1:** `tools/build-models-manifest.sh` считает SHA-256 готовых ONNX/GGML/Bergamot и загружает в релиз тега `models-v1`.

## Чек-лист
- [ ] Тег → зелёный release.yml, в релизе 3 APK + `SHA256SUMS.txt`.
- [ ] JVM-тесты updater: выбор ассета, сравнение версий, SHA-256 (совпал/не совпал), парсинг SHA256SUMS.
- [ ] Кнопка «Проверить и установить обновление» в Настройках вызывает updater.
