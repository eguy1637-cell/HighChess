# HighChess 2.0.0

Нативный Android-клиент для шахмат на Lichess API: онлайн-игра, игра против настоящего Stockfish, разбор партий, задачи, обучение, Lichess TV, премувы (включая цепочки ходов) и расширяемая система модов `.hcmod` с отдельным магазином HighChess Mod Store.

- Kotlin + Jetpack Compose
- Официальный Lichess API (`https://lichess.org/api`), OAuth 2.0 Authorization Code Flow с PKCE
- Stockfish 17.1 (release `sf_19`, GPLv3) как встроенный UCI-движок
- LuaJ-моды в песочнице: пакеты `.hcmod` (manifest.json, скрипты, ресурсы, локализация), API v2 `hc.*`, разрешения, лимиты времени, изоляция ошибок
- HighChess Mod Store: каталог с SHA-256, установка и обновление модов, зависимости; офлайн-копия в APK
- Premove/Multi-Premove: очередь ходов вне своей очереди с ревалидацией и отменой при нелегальности
- Лицензия: AGPL-3.0

Автор: Zetro

Оригинальная Lichess серверная часть и API принадлежат lichess.org. Исходный код приложения распространяется под лицензией GNU Affero General Public License v3.0 (см. `LICENSE`).

## Возможности

- **Онлайн-игра (нужен аккаунт Lichess)**: быстрый поиск и вызовы, Bullet/Blitz/Rapid/Classical, рейтинговые и нерейтинговые партии, выбор цвета, отмена поиска/партии, переподключение WebSocket, восстановление активной партии после перезапуска, синхронизация часов, PGN/FEN, сдача, предложение ничьей.
- **Против Stockfish**: уровни Skill Level 0–20, глубина, время на ход, потоки, Hash, выбор стороны, новая партия, отмена хода, подсказка и оценка, PGN/FEN.
- **Локальная игра** на одном устройстве.
- **Анализ партий**: оценка каждого хода движком, глубина, MultiPV до 5 линий, график оценки, классификация ходов (Brilliant, Great, Best, Excellent, Good, Book, Inaccuracy, Mistake, Blunder, Forced, Only Move) по порогам, зависящим от стиля (friendly / balanced / strict), собственные правила классификации и нотация из плагинов.
- **Задачи Lichess**: задача дня, случайные, сложность, темы, подсказка с подсветкой фигуры, пошаговая проверка комбинации, серия/рекорд, история решений.
- **Обучение**: интерактивные уроки с заданиями на доске, проверка хода, объяснение ошибки, подсказки, прогресс, продолжение с места.
- **Lichess TV**: каналы, прямые трансляции, ходы в реальном времени.
- **История и библиотека**: онлайн и локальные партии, импорт/экспорт PGN, импорт FEN, избранное, анализ сохранённых партий.
- **Моды `.hcmod`**: формат пакета с манифестом, типами (`UI`, `ANALYSIS`, `TRAINING`, `VISUAL`, …), разрешениями, зависимостями и настройками; атомарная установка с откатом; миграция старых `.lua`-плагинов; API v2 `hc.*` (приложение, игра, шахматы, анализ, темы, ресурсы, хранилище, сеть, интеграции, события, настройки, локализация). Старые `.lua`-плагины продолжают работать. Подробности — в [docs/MODS.md](docs/MODS.md) и [docs/PLUGINS.md](docs/PLUGINS.md).
- **Официальные моды**: «Материал и дебют», «Дебютный тренер», «Русская нотация», «Песочная тема», «Детектор жертв» — доступны в магазине и во встроенном каталоге.
- **Темы**: тёмная, светлая, системная, AMOLED, встроенные и собственная тема пользователя (цвета фона, поверхностей, акцента, текста, клеток доски), наборы фигур, текстуры и стили доски, шрифты, звуки, анимации.
- **Настройки**: поиск, экспорт/импорт конфигурации в JSON, сброс категорий и всех настроек, сохранение после перезапуска.

## Сборка

Локально нужны JDK 17, Android SDK (platform 35, build-tools 35.0.0) и интернет для загрузки зависимостей.

```bash
# 1. Положить бинарник Stockfish в jniLibs (в репозиторий он не входит)
mkdir -p app/src/main/jniLibs/arm64-v8a
# скачайте stockfish-android-arm64-universal.tar.gz из релиза sf_19
# https://github.com/official-stockfish/Stockfish/releases
cp stockfish-android-arm64-universal/libstockfish.so app/src/main/jniLibs/arm64-v8a/libstockfish.so

# 2. Тесты и сборка
./gradlew testDebugUnitTest
./gradlew assembleRelease
```

APK появится в `app/build/outputs/apk/release/`. Подпись release-сборки настроена в `app/build.gradle.kts` на `signing/highchess.p12`.

В CI (`.github/workflows/build.yml`) сборка выполняется автоматически на каждый push в `main`: скачивается Stockfish, запускаются unit-тесты и собирается release-APK, который прилагается к запуску как артефакт `HighChess-apk`.

## Установка

1. Скачайте APK из артефакта успешного запуска CI.
2. Откройте файл на Android-устройстве (arm64-v8a, Android 8.0+) и разрешите установку из этого источника.
3. При обновлении поверх старой версии данные (настройки, история, плагины и моды) сохраняются: каталог `plugins` автоматически переносится в `mods`.

## Архитектура

- `App.kt` — ручное внедрение зависимостей (без DI-фреймворков): `Prefs`, `LichessApi`, `AuthStore`, `LobbyController`, `GameController`, `LocalGameController`, `StockfishEngine`, `AnalysisController`, `PuzzleController`, `WatchController`, `HistoryStore`, `PluginManager`, `ModStoreController`, `SoundPlayer`.
- `net/` — HTTP-клиент OkHttp, OAuth PKCE, `SecureStore` (AES-256-GCM + AndroidKeyStore), стримы NDJSON.
- `game/` — онлайн-лобби и партия (WebSocket-стримы, переподключение, ходы, часы), `PremovePlanner` (пременовы и условные планы), локальная партия против движка.
- `engine/` — интерфейс `ChessEngine` и реализация `StockfishEngine` (UCI через дочерний процесс, вне главного потока).
- `analysis/` — анализ партии, классификация ходов, дебютная книга.
- `board/` — отрисовка доски, фигуры, темы, drag&drop, превращение, звуки.
- `plugins/` — `ModFormat` (формат `.hcmod`, валидация, SHA-256), `PluginManager` (Mod Manager: хранение, установка/откат, хуки, права, зависимости, настройки, ресурсы), `LuaEngine` (LuaJ-песочница и API v2 `hc.*`), `ModStore` (клиент магазина).
- `ui/` — экраны Jetpack Compose и навигация.

## Моды и магазин

- Установка: «Ещё → Моды → Магазин модов» (каталог из `store/catalog.json`, офлайн — встроенный) или «Загрузить мод с устройства» (`.hcmod` / `.lua`), либо вставка Lua-кода из буфера обмена. Перед установкой `.hcmod` показывается предпросмотр с SHA-256, разрешениями, зависимостями и README.
- Документация формата и API v2: [docs/MODS.md](docs/MODS.md). Устаревший API v1: [docs/PLUGINS.md](docs/PLUGINS.md).
- Исходники официальных модов — `mods-src/<id>/`; сборка пакетов и каталога: `python3 tools/build_mods.py` (обновляет `store/` и `app/src/main/assets/store/`).
- Отдельный проект витрины магазина — `highchess-mod-store`.
- Аудит и матрица готовности — [docs/AUDIT.md](docs/AUDIT.md).

## Тестирование

```bash
./gradlew testDebugUnitTest
```

Unit-тесты (`app/src/test/java/com/zetro/highchess/`) покрывают правила и легальность ходов (включая perft), FEN/SAN/PGN, классификацию ходов и пороги, пользовательские правила, дебютную книгу, разбор ответов Lichess API, песочницу Lua (`LuaSandboxTest`), формат `.hcmod` и каталог магазина (`ModFormatTest`), премувы и условные планы (`PremovePlannerTest`).


## Тестирование

```bash
./gradlew testDebugUnitTest
```

Unit-тесты (`app/src/test/java/com/zetro/highchess/CoreLogicTest.kt`) покрывают правила и легальность ходов, FEN/SAN/PGN, классификацию ходов и пороги, пользовательские правила плагинов, дебютную книгу, разбор ответов Lichess API (аккаунт, задачи).
