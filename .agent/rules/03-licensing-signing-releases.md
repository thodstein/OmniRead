# Правило 03 — Лицензия, подпись, релизы

- Лицензия проекта — **GNU AGPLv3** (`LICENSE`), совместима с MuPDF (AGPLv3), KOReader, Readest. `THIRD_PARTY_NOTICES.md` обновляется `tools/sync-donors.sh`.
- Все ассеты (шрифты OFL, CC0-лупы, TeX-переносы, каталоги) — только со свободными лицензиями; фиксируем источник, лицензию и SHA-256 в `assets/ASSETS_MANIFEST.json`.
- **Подпись:** единый `omniread-release.jks` (никогда не коммитится), секреты GitHub: `KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`. Отпечаток SHA-256 сертификата хранится в `app/signing-fingerprint.txt`.
- Если секреты не заданы, `release.yml` печатает понятную инструкцию; CI-сборка без подписи не публикуется как стабильный релиз (допускается только явный bootstrap-артефакт с пометкой `unsigned`).
- **Релиз:** тег `vX.Y.Z` → `release.yml` собирает `OmniRead-arm64-v8a.apk`, `OmniRead-eink-lite.apk`, `OmniRead-universal.apk`, `omnisync-server` (jar/zip), `SHA256SUMS.txt`, Release Notes. `versionCode = major*1e6 + minor*1e3 + patch`.
- **Автообновление:** `core/updater` проверяет `/releases/latest`, подбирает вариант, качает с прогрессом, сверяет SHA-256 и отпечаток сертификата, затем `PackageInstaller`/`FileProvider`.
