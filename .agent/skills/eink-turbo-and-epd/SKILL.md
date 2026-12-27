---
name: eink-turbo-and-epd
description: "Профиль einkLite: LocalIsEInkMode, 0 анимаций/теней, #000/#FFF, рамки 1.dp, Reflection EPD-адаптеры (Boox/Meebook/Bigme/Hisense), low-latency стилус, 9 зон тапа, BT-кликеры."
---

# eink-turbo-and-epd

## Когда использовать
E-Ink Turbo Mode, `core/eink-engine`, стилус и PDF-слои, аппаратные кнопки/кликеры, профиль `einkLite`.

## Правила
- `EInkMode.LocalIsEInk` — CompositionLocal; при true: `EInkTurbo` включает `#FFFFFF` фон, `#000000` текст/линии, рамки `1.dp`, 0 анимаций, 0 теней/градиентов, скругления 0–2.dp.
- Анти-гостинг: полноэкранная инверсия каждые N перелистываний (настраиваемо) + принудительная перерисовка через адаптер.
- OEM-адаптеры (`OnyxEpdAdapter`, `BigmeEpdAdapter`, `GenericEpdAdapter`): только Reflection по имени класса/метода; отсутствие класса — тихий fallback на `GenericEpdAdapter`, без проприетарных JAR.
- Стилус: `MotionEvent` (`TOOL_TYPE_STYLUS`), сглаживание точек, сохранение штрихов в отдельный слой; экспорт PDF-слоя — `PdfAnnotationLayer.exportOverlay()` (стандартный PDF content stream поверх страницы).
- 9 зон тапа: матрица 3×3, профили «одна рука», «диван», «беговая дорожка»; действия: пред./след. страница, меню, яркость, TTS, закладка, оглавление, перевод, скролл.
- Кнопки: `KeyEvent` (громкость, PageUp/Down, D-pad, media keys) + Bluetooth-кликеры (KEYCODE_BUTTON_*/геймпад) без задержек: обрабатывать в `Activity.dispatchKeyEvent`.

## Чек-лист
- [ ] В E-Ink 0 анимаций (проверка `profile-eink.sh` / UI-тест).
- [ ] `einkLite` не тянет llama.cpp/whisper.cpp/sqlite-vec.
- [ ] Reflection-адаптеры не падают при отсутствии OEM SDK.
