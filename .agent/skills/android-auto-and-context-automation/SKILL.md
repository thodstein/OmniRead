---
name: android-auto-and-context-automation
description: "GMS-free Android Auto через Media3 MediaLibraryService (не car.app), Audio Focus Ducking + Smart Rewind (5 с), автопрофили BT/время/Wi-Fi, Glance-виджет, плитка Quick Settings, Pomodoro/цели, режим «За рулём»."
---

# android-auto-and-context-automation

## Когда использовать
`app/` Drive Mode, Media3-сервис, Glance-виджет, Quick Settings Tile, сценарии «Смарт-контекст», Pomodoro.

## Правила
- **Android Auto:** только `androidx.media3.session.MediaLibraryService` + `MediaSession`; `androidx.car.app` запрещён. Проверка через Developer Mode головного устройства; полноэкранный «Водительский режим» в приложении (крупные кнопки, минимум текста) работает без Auto.
- **Smart Rewind:** `AudioFocusRequest` с `AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK`; при `LOSS_TRANSIENT`/`LOSS` запоминаем позицию и после возврата фокуса откатываем на 5 с (настраиваемо); при `LOSS_TRANSIENT_CAN_DUCK` — приглушаем (-12 дБ).
- **Смарт-контекст:** правила «условие → действие» (Bluetooth-устройство → запустить TTS; время 22:00–07:00 → OLED + янтарный фильтр + таймер сна; домашний Wi-Fi → синхронизация). Условия — через `BroadcastReceiver`/WorkManager, без фоновых сервисов-пустышек.
- **Glance-виджет:** «Продолжить», «TTS», «Цитата дня»; обновление из `GlanceAppWidget`; плитка `TileService` для TTS/сохранения URL.
- **Pomodoro:** таймер в сервисе с foreground-уведомлением, авто-пауза при `ACTION_USER_PRESENT`/экране; цели года в БД.
- Всё это GMS-free: WorkManager/AlarmManager/Media3, без Play Services.

## Чек-лист
- [ ] Нет ссылок на `androidx.car.app`, `PlayServices`.
- [ ] Манифест содержит `MediaLibraryService` с `android.media.browse.MediaBrowserService` intent-filter.
- [ ] Логика правил смарт-контекста — в JVM-модуле с тестами.
