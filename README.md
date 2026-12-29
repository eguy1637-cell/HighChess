# HighChess

Нативный Android-клиент для шахмат на Lichess API: онлайн-игра, игра против настоящего Stockfish, разбор партий, задачи, обучение, Lichess TV и расширяемая система Lua-плагинов.

- Kotlin + Jetpack Compose
- Официальный Lichess API (`https://lichess.org/api`), OAuth 2.0 Authorization Code Flow с PKCE
- Stockfish 17.1 (release `sf_19`, GPLv3) как встроенный UCI-движок
- LuaJ-плагины в песочнице (разрешения, лимиты времени, изоляция ошибок)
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
- **Плагины Lua**: метаданные (`name`, `version`, `author`, `description`, `permissions`, `minApi`, `dependencies`), песочница, разрешения на опасные API, лимиты времени и защита от зависаний, хуки событий, виджеты на главном экране, вкладки, меню и кнопки, правила классификации ходов, кастомная нотация, кастомные звуки, темы, настройки. Подробности — в [docs/PLUGINS.md](docs/PLUGINS.md).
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
3. При обновлении поверх старой версии данные (настройки, история, плагины) сохраняются.

## Архитектура

- `App.kt` — ручное внедрение зависимостей (без DI-фреймворков): `Prefs`, `LichessApi`, `AuthStore`, `LobbyController`, `GameController`, `LocalGameController`, `StockfishEngine`, `AnalysisController`, `PuzzleController`, `WatchController`, `HistoryStore`, `PluginManager`, `SoundPlayer`.
- `net/` — HTTP-клиент OkHttp, OAuth PKCE, `SecureStore` (AES-256-GCM + AndroidKeyStore), стримы NDJSON.
- `game/` — онлайн-лобби и партия (WebSocket-стримы, переподключение, ходы, часы), локальная партия против движка.
- `engine/` — интерфейс `ChessEngine` и реализация `StockfishEngine` (UCI через дочерний процесс, вне главного потока).
- `analysis/` — анализ партии, классификация ходов, дебютная книга.
- `board/` — отрисовка доски, фигуры, темы, drag&drop, превращение, звуки.
- `plugins/` — `PluginManager` (хранение, хуки, права, лимиты, зависимости) и `LuaEngine` (LuaJ-песочница и API).
- `ui/` — экраны Jetpack Compose и навигация.

## Разработка плагинов

Примеры `.lua`-плагинов и документация API находятся в `docs/PLUGINS.md`. Установить плагин можно на экране «Ещё → Плагины»: выбрать `.lua`-файл или вставить код из буфера обмена. Перед установкой показывается предпросмотр метаданных и разрешений.

## Тестирование

```bash
./gradlew testDebugUnitTest
```

Unit-тесты (`app/src/test/java/com/zetro/highchess/CoreLogicTest.kt`) покрывают правила и легальность ходов, FEN/SAN/PGN, классификацию ходов и пороги, пользовательские правила плагинов, дебютную книгу, разбор ответов Lichess API (аккаунт, задачи).
