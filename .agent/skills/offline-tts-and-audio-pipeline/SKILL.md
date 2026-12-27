---
name: offline-tts-and-audio-pipeline
description: "4-уровневый TTS OmniRead: Sherpa-ONNX (Kokoro/Piper/Silero ONNX), RHVoice, собственный Kotlin WebSocket-клиент Edge-TTS, системный Android TTS; PCM AudioTrack, караоке, диалоги, словарь ударений/regex, Ambient Mixer, M4B/OPUS."
---

# offline-tts-and-audio-pipeline

## Когда использовать
`core/tts-engine`, озвучка, экспорт аудиокниг, режим «За рулём», микшер звуков.

## Правила
- **Единый интерфейс `TtsEngine`**: `synthesize(text, voice, rate, pitch): Flow<PcmChunk>`, `voices()`. Уровни: 1) Sherpa-ONNX (Kokoro/Piper/Silero — только готовые ONNX из `models-v1`), 2) RHVoice (einkLite по умолчанию), 3) Edge-TTS (собственный WebSocket-клиент на Ktor/Java-WebSocket с Sec-MS-GEC-совместимыми заголовками; при недоступности — следующий уровень), 4) Android `TextToSpeech`.
- **Караоке:** `TtsChunk(textRange, pcmRange, phonemeOffsets)` — границы слов из токенизатора/эвристики; подсветка по `audioPositionMs`.
- **Диалоги:** определение реплик (`«...»`, `— ...`, имена персонажей) → назначение голосов из пресета книги; многоголосая очередь.
- **Правила произношения:** `assets/tts_rules/default_ru.json` (regex → замена/ударение/пауза/пропуск сносок); редактор ударений (acute `́` или `+гласная`) поверх текста.
- **PCM:** 16 kHz/22.05 kHz моно S16LE; `AudioTrack` streaming; для экспорта — WAV-заголовок; M4B/OPUS — через `MediaMuxer` (AAC) или нативный `libopus` (при наличии; иначе честный WAV/OGG-фолбэк).
- **Ambient Mixer:** 5 CC0-лупов в `assets/ambient/` (opus/ogg), циклы без шва, микшер с авто-приглушением под TTS (ducking -12 дБ).
- **Media3:** `MediaSessionService` для фонового воспроизведения; `MediaLibraryService` — для Android Auto (без `androidx.car.app`); Audio Focus Ducking + Smart Rewind (после transient loss — откат 5 сек).

## Чек-лист
- [ ] Голоса/правила/модели — из `models_manifest.json` с SHA-256, без Python.
- [ ] Работа без сети: минимум один офлайн-движок всегда доступен.
- [ ] Контрактные тесты: токенизация, regex-правила, диалоги, караоке-разметка, очередь.
