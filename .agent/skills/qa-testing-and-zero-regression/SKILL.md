---
name: qa-testing-and-zero-regression
description: "Приёмка итераций: тесты парсеров и всех 13 API, контроль ОЗУ (<100 МБ einkLite), запрет Python/GMS, лицензионный аудит AGPLv3 и THIRD_PARTY_NOTICES.md, отчёт с доказательствами."
---

# qa-testing-and-zero-regression

## Когда использовать
Перед каждым коммитом-релизом, при приёмке итерации, при добавлении зависимости/ассета.

## Правила
- Обязательный прогон: `bash tools/policy-guard.sh` (или Rust `omni-guard`), `bash tools/test-apis.sh`, `./gradlew test` (`gradlew.bat test` на Windows), при возможности `./gradlew assembleDebug` / `assembleRelease`.
- **DoD итерации:** все гейты зелёные; новые API описаны в `docs/API_CONTRACTS.md`; тесты есть для каждого нового поведения; реестр арсенала обновлён; релиз опубликован (если итерация релизная); отчёт — с коммитом/тегом и списком изменений.
- **Бюджеты:** `einkLite` ОЗУ <100 МБ, APK <35 МБ; `full` APK <85 МБ; холодный старт <1.2 с (<2.0 с E-Ink); перелистывание <35 мс.
- **Лицензии:** новые доноры — только AGPLv3-совместимые; `THIRD_PARTY_NOTICES.md` и `assets/ASSETS_MANIFEST.json` обновлены.
- Тесты не должны требовать сети/эмулятора по умолчанию; сетевые — за интерфейсом транспорта с моками.

## Чек-лист
- [ ] Логи проверок приложены в `docs/ITERATION_LOG.md`.
- [ ] Нет `.py`, GMS, дублей `libonnxruntime.so`, стиля BodyBuildHealth.
