---
name: omniid-e2ee-auth-and-multidevice-sync
description: "OmniID «Логин + Пароль»: Argon2id + XChaCha20-Poly1305, HKDF (AuthKey/VaultKey), GitHub Sync Vault, OmniSync Server (Ktor+SQLite, JWT+WS+KOSync), WebDAV E2EE, QR-пейринг, Recovery Key (24 слова), CRDT/LWW."
---

# omniid-e2ee-auth-and-multidevice-sync

## Когда использовать
`core/auth-sync`, `server/omnisync-server`, вход/регистрация, синхронизация, QR-пейринг, сессии, восстановление.

## Правила
- **Ключи:** `MasterKey = Argon2id(normalize(login) + ":" + password, salt16, ops=3, mem=64MB; 32MB einkLite)`; `AuthKey = HKDF(MasterKey, "omniread/auth")`, `VaultKey = HKDF(MasterKey, "omniread/vault")`. Сервер видит только `AuthKeyProof = SHA-256("omniread/proof" || AuthKey)` и никогда — пароль или `VaultKey`.
- **Шифрование:** XChaCha20-Poly1305 (24-байтный nonce, AAD = `login|deviceId|schema`); реализации: `Lazysodium`/`libsodium` на Android, чистый Kotlin fallback (или Rust `chacha20poly1305`+`argon2`) для JVM-тестов и сервера.
- **Три бэкенда:** A) GitHub Sync Vault (приватный репо, `profile.enc`, `deltas/*.enc`; OAuth Device Flow или PAT); B) OmniSync Server (Ktor + SQLite: `/api/v1/auth/register|login|refresh`, `/api/v1/vault` PUT/GET, `/ws` live-sync, `/kosync/*`); C) WebDAV E2EE (PROPFIND/PUT/GET). Все — за одним `VaultBackend`.
- **QR-пейринг:** одноразовый зашифрованный QR (120 с) или 6-значный PIN в LAN; полезная нагрузка — `AuthKeyProof`-токен одноразового сеанса, не пароль.
- **Recovery Key:** 24 слова (BIP39-совместимый словарь или собственный), оборачивает `MasterKey`; смена пароля перешифровывает только заголовок ключа.
- **Слияние:** см. навык `self-built-apis-and-ktor-lan` (HLC, LWW, OR-Set, стек 20 позиций, баннер выбора при расхождении >0.5%).
- **Сессии:** список устройств, отзыв сессии, refresh-токены с ротацией.

## Чек-лист
- [ ] Вектор-тесты: одинаковый ключ на двух устройствах, расшифровка дельт, подмена AAD/nonce → ошибка.
- [ ] `tools/test-apis.sh` включает сценарий «регистрация → вход на 2 устройствах → офлайн-конфликт → merge → QR-пейринг».
- [ ] Сервер не хранит пароли и `VaultKey`; в логах нет секретов.
