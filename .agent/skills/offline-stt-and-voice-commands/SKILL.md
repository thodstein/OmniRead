---
name: offline-stt-and-voice-commands
description: "Offline STT & Audio-to-Book API: whisper.cpp + sherpa-onnx ASR, 16 kHz PCM, VAD, диктовка заметок, голосовой поиск, hands-free команды, Whispersync, лекции/подкасты → EPUB/MD."
---

# offline-stt-and-voice-commands

## Когда использовать
`core/stt-engine`, голосовой ввод, Whispersync, Audio-to-Book, голосовое управление в режиме «За рулём».

## Правила
- Вход: 16 кГц моно PCM16 (`AudioRecord`, source `VOICE_RECOGNITION`), кадры 20–30 мс; VAD (энергия + zero-crossing, опционально Silero VAD ONNX).
- Движки: `WhisperCppEngine` (JNI, модель GGML из `models-v1`), `SherpaOnnxAsrEngine` (zipformer/paraformer ONNX); выбор по доступности и `full`/`einkLite` (в einkLite — только облачные/системные или отключено, честно).
- **Команды:** грамматика `VoiceCommand` (intent + слоты: «открой книгу …», «дальше», «закладка», «пауза», «переведи абзац», «что значит …»), fuzzy-матчинг по нормализованному тексту; результат — `VoiceCommandResult` с уверенностью.
- **Audio-to-Book:** декодирование аудио (MediaExtractor/MediaCodec → PCM), сегментация по VAD, транскрипт с таймкодами, генерация EPUB3/Markdown (`AudioToBookExporter`).
- **Whispersync:** сопоставление транскрипта с текстом книги (нормализация, скользящее окно, DTW/пословное выравнивание) → таблица `audio_offset_ms ↔ char_offset`.
- Модели: только готовые GGML/ONNX, SHA-256, докачка из `models-v1`.

## Чек-лист
- [ ] Все движки за интерфейсом `SttEngine`; JVM-тесты используют `FakeSttEngine`.
- [ ] Нет `whisper.cpp`/тяжёлых моделей в `einkLite`.
- [ ] Команды и выравнивание покрыты unit-тестами на текстовых фикстурах.
