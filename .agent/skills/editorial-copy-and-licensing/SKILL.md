---
name: editorial-copy-and-licensing
description: "Дополнительный навык OmniRead: лицензионная гигиена AGPLv3, ведение THIRD_PARTY_NOTICES.md и ASSETS_MANIFEST.json, проверка лицензий шрифтов/лупов/каталогов, README и релизные заметки."
---

# editorial-copy-and-licensing

## Когда использовать
Добавление донора, ассета, зависимости, шрифта, звука, каталога; подготовка релиза.

## Правила
- Совместимость с AGPLv3: разрешены AGPLv3/GPLv3/LGPL (динамическая линковка), Apache-2.0, MIT, BSD, MPL-2.0, OFL, CC0, Unlicense; запрещены проприетарные, NC/ND-лицензии, GPL-2.0-only (несовместима с AGPLv3), лицензии с field-of-use ограничениями.
- Каждый донор — строка в `docs/DONORS_VENDORING.md` (имя, URL, commit/tag, лицензия, что взято, что не взято) и в `THIRD_PARTY_NOTICES.md`.
- Каждый ассет — запись в `assets/ASSETS_MANIFEST.json`: `path`, `source`, `license`, `sha256`, `bytes`. Проверяется `tools/omni-guard assets` / `tools/verify-assets.sh`.
- Веса >50 МБ не коммитятся: только `assets/models_manifest.json` (URL, SHA-256, размер, лицензия, тег `models-v1`).
- README и Release Notes — на русском и английском, честно отражают фактическое состояние (без заявлений о нереализованном).

## Чек-лист
- [ ] `LICENSE` = AGPLv3 полный текст; `THIRD_PARTY_NOTICES.md` соответствует `third_party/` и `assets/`.
- [ ] Нет ассетов без лицензии/SHA-256.
- [ ] В релизных заметках перечислены APK, контрольные суммы и изменения.
