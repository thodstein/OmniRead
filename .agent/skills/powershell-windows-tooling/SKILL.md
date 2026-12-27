---
name: powershell-windows-tooling
description: "Дополнительный навык OmniRead: надёжные PowerShell 5.1-скрипты и Bash-скрипты в Git Bash на Windows — кодировки, stderr нативных команд, exit codes, отсутствие Python."
---

# powershell-windows-tooling

## Когда использовать
Написание/правка `tools/*.ps1`, `tools/*.sh`, отладка локальных запусков на Windows.

## Правила
- PowerShell 5.1: файлы сохранять в UTF-8 **с BOM**, если в них кириллица (иначе 5.1 читает как ANSI); в командах вывода — `[Console]::OutputEncoding = [Text.Encoding]::UTF8`.
- Нативные команды: временно ставить `$ErrorActionPreference = 'Continue'`, проверять `$LASTEXITCODE`; не использовать `2>&1` при `Stop` (stderr становится terminating error).
- Всегда `exit 0/1` по итогам проверок; никаких `python`/`python3`/`pip` вызовов; для JSON — `ConvertFrom-Json`/`ConvertTo-Json`.
- Bash-скрипты: `#!/usr/bin/env bash`, `set -euo pipefail` (или аккуратная обработка кодов), переводы строк LF, работа в Git Bash (`C:\Program Files\Git\bin\bash.exe`), пути через `"$ROOT"`, `cygpath` при необходимости.
- Дублирование логики: канонический вариант — Bash (Linux CI) + зеркало `.ps1` (локальный Windows), поведение идентично.

## Чек-лист
- [ ] Скрипт запускается из корня и из любой директории (пути от `$PSScriptRoot`/`dirname "$0"`).
- [ ] Ненулевой exit code при провале проверки.
- [ ] Нет интерактивных запросов в CI-режиме.
