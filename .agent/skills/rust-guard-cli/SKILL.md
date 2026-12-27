---
name: rust-guard-cli
description: "Дополнительный навык OmniRead: нативный Rust CLI-страж tools/omni-guard для политик (No Python/GMS/дубли .so/лицензии/ассеты) + шелл-обёртки для CI."
---

# rust-guard-cli

## Когда использовать
Расширение `tools/omni-guard`, добавление новых guard-проверок, изменение `tools/policy-guard.sh`.

## Правила
- Crate `tools/omni-guard` (edition 2021, зависимости `regex`, `serde_json`, `sha2`; `target/` в `.gitignore`, `Cargo.lock` коммитится).
- Подкоманды: `policy` (сканирование дерева: `.py`, GMS/Firebase/ads, `androidx.car.app`, дубли `libonnxruntime.so`, маркеры BodyBuildHealth-стиля в UI), `assets` (манифест ассетов и SHA-256), `licenses` (наличие AGPLv3 и THIRD_PARTY_NOTICES), `all`.
- Обёртка `tools/policy-guard.sh` вызывает Rust-бинарь, если он собран, иначе собирает `cargo run --release --quiet --manifest-path tools/omni-guard/Cargo.toml -- policy`; на машинах без cargo — встроенный fallback на grep/find.
- Вывод: понятные строки `FAIL <правило>: путь: строка`, exit 1 при любом нарушении; исключения — только явные allowlist-пути (`third_party/` для вендоренных исходников с проверкой списка).

## Чек-лист
- [ ] `cargo test --manifest-path tools/omni-guard/Cargo.toml` зелёный.
- [ ] `bash tools/policy-guard.sh` возвращает 0 на чистом дереве и 1 при подброшенном `.py`-файле.
- [ ] Время работы на репозитории < 5 с.
