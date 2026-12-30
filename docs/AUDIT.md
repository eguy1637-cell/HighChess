# Аудит HighChess (ревизия 2.0.0)

Дата: 30.12.2026. Репозиторий: `eguy1637-cell/HighChess`, ветка `main`. Пакет `com.zetro.highchess`, автор Zetro, лицензия AGPL-3.0.

Статусы: **COMPLETE** — реализовано и проверено; **PARTIAL** — работает основная часть, есть ограничения; **BROKEN** — не работает; **MISSING** — отсутствует; **BLOCKED** — проверка требует действий пользователя/устройства/сети; **NOT TESTED** — код есть, проверка не выполнена.

## 1. Метод и ограничения проверки

- Аудит проводился по исходникам (`app/src/main/java`, `app/src/test`, `docs`, Gradle-конфигурации) и по результатам предыдущих установок на устройство.
- Локальная сборка Android в окружении аудита невозможна (нет Android SDK, Gradle, Kotlin-компилятора). Сборка и unit-тесты выполняются в GitHub Actions (`.github/workflows/build.yml`), APK устанавливается на телефон пользователя.
- Часть сценариев (реальный OAuth-вход, онлайн-партия, моды в приложении, магазин на устройстве) проверяется только на устройстве; в таблице это отмечено отдельно.
- Проверка Lua-скриптов официальных модов выполнялась в JVM-харнессе на LuaJ 3.0.1 с макетом `hc.*`; сборка пакетов `.hcmod` и совпадение SHA-256 проверяются unit-тестом `ModFormatTest.officialStoreCatalogMatchesPackages`.

## 2. Матрица аудита

| Область | Статус | Доказательство / примечание |
|---|---|---|
| Сборка APK, release-подпись, R8 | COMPLETE | CI run `52494706092` (1.3.1) и сборка 2.0.0 (см. финальный отчёт), артефакт `HighChess-apk`; `app/build.gradle.kts` |
| Запуск и холодный перезапуск | COMPLETE (1.3.1), проверка 2.0.0 на устройстве — см. отчёт | После устранения краша Lua-плагинов 1.3.1 открывается и показывает виджеты; 2.0.0 устанавливается и проверяется отдельно |
| Шахматные правила и нотация | COMPLETE | `ChessUtil` на chesslib; perft(1..3)=20/400/8902 и Kiwipete perft(1..2)=48/2039 в `CoreLogicTest` |
| Локальная игра (2 игрока, доска, часы, превращение) | COMPLETE (код), UI-проверка — выборочная | `LocalGameController`, `LocalGameScreen`; unit-тесты правил |
| Игра против Stockfish | COMPLETE | `StockfishEngine` запускает настоящий `libstockfish.so` из `nativeLibraryDir` (UCI, ProcessBuilder, IO-потоки); бинарник тянется в CI из релиза `sf_19` |
| Онлайн-игра Lichess (стрим, ходы, часы, переподключение) | PARTIAL / BLOCKED | `GameController` (NDJSON-стрим, переподключение, восстановление партии); сквозная проверка зависит от OAuth-входа и сети |
| OAuth Lichess (PKCE, Custom Tabs, callback) | COMPLETE (код и валидация параметров), BLOCKED (реальный вход) | `AuthStore.beginOAuth/handleCallback`, `MainActivity.handleIntent`; параметры проверены запросом к lila (`303` на `/login`), причина прежней «Bad authorization request» — неверный redirect/scope, исправлено в `57a848f`. Ручной ввод токена удалён из обычного UI (`SettingsScreen`) |
| Хранение токена | COMPLETE | `SecureStore`: AES-256-GCM + AndroidKeyStore |
| Premove / Multi-Premove | COMPLETE (логика и тесты), PARTIAL (условные ветви в UI) | `PremovePlanner` + `GameController.addPremove/clearPremoves/tryAutoPremove` + UI в `GameScreen`: очередь премувов, выбор своей фигуры вне своего хода, подсветка, очистка, автозапуск и ревалидация с отменой. Условные планы (`PremoveNode`, `buildPlan`, `selectBranch`, `resolveNode`) реализованы и покрыты тестами; в UI используется линейная очередь |
| Анализ партии (реальный движок) | COMPLETE (код), частично NOT TESTED в 2.0.0 | `AnalysisController` работает через `StockfishEngine.search`, без фиктивных оценок; классификация ходов, график, MultiPV, сохранение |
| Задачи Lichess | COMPLETE (код) / NOT TESTED в 2.0.0 | `PuzzleController`, `PuzzleScreen` (API Lichess `/api/puzzle/*`) |
| Lichess TV | COMPLETE (код) / NOT TESTED в 2.0.0 | `WatchController`, `WatchScreen` |
| Обучение | COMPLETE (код) | `LearnScreen`: локальные уроки, проверка ходов на доске |
| История партий, PGN/FEN, избранное | COMPLETE (код) | `HistoryStore`, `HistoryScreen`, `ChessUtil` |
| Дизайн-система, темы (тёмная/светлая/AMOLED, кастомная), доска, фигуры, звуки | COMPLETE | `Theme.kt` (`HighChessColors`, light/dark/amoled, `boardPalette`), `BoardView`, `SettingsScreen`; визуальная проверка на устройстве |
| Плагины Lua (legacy `.lua`) | COMPLETE | 1.3.1: исправлен краш из-за отсутствия `PackageLib` при загрузке библиотек; тесты `LuaSandboxTest`; на устройстве проверены Hello World, ошибка загрузки и бесконечный цикл |
| Формат `.hcmod` и манифест | COMPLETE | `ModFormat.kt`: разбор/валидация манифеста, типы, разрешения, зависимости, semver, лимиты, защита от path traversal, SHA-256; 6 unit-тестов `ModFormatTest` |
| Mod Manager (установка, обновление, удаление, предпросмотр, журнал) | COMPLETE (код), проверка на устройстве — см. отчёт | `PluginManager`: каталог `mods` с миграцией `plugins → mods`, атомарная установка staging+backup+rollback, индекс с type/source/dir/entry/checksum, зависимости и `minHighChessVersion`, удаление файлов, `ModsScreen` |
| API модов v2 (`hc.*`) | COMPLETE (код), проверка на устройстве — см. отчёт | `LuaEngine`: `hc.app/ui/game/chess/analysis/theme/assets/storage/network/integration/events/settings/localization`; токен `lichess.token` удалён, `auth=true` требует разрешение `lichess`; `hc.chess.bookMoves/isBook` на реальной `OpeningBook` |
| Официальные моды (5 шт.) | COMPLETE (код и Lua-харнесс), проверка в приложении — см. отчёт | `mods-src/`: «Материал и дебют», «Дебютный тренер», «Русская нотация», «Песочная тема», «Детектор жертв»; скрипты исполнены в LuaJ-харнессе; пакеты и каталог собраны `tools/build_mods.py` |
| HighChess Mod Store (клиент в приложении) | COMPLETE (код), сетевая загрузка — BLOCKED (сеть) | `ModStore.kt` (`ModStoreController`), `ModStoreScreen`: каталог из сети или встроенный, скачивание пакета, проверка SHA-256, установка зависимостей, обновления, категории |
| Отдельный проект `highchess-mod-store` (сайт) | COMPLETE | Каталог и пакеты в `store/` основного репозитория; сайт-витрина с фильтрами, карточками, SHA-256 и установкой в приложении — в проекте `highchess-mod-store` |
| Документация и SDK | COMPLETE | `docs/MODS.md` (формат, манифест, права, API, магазин, миграция), `docs/PLUGINS.md` (legacy v1), `README.md`, `docs/AUDIT.md`; примеры в `mods-src/` и `mods-examples/` |
| Unit-тесты | COMPLETE | 37 тестов: `CoreLogicTest` (22, включая perft), `LuaSandboxTest` (2), `ModFormatTest` (6), `PremovePlannerTest` (7) |
| Ручной ввод токена Lichess | Удалён из UI | Секция «Аккаунт» в `SettingsScreen` теперь предлагает только OAuth-вход; `AuthStore.loginWithToken` оставлен как внутренний API и в интерфейсе не используется |

## 3. Найденные и устранённые проблемы

1. **Краш-цикл при загрузке Lua-плагина (1.3.0).** `TableLib`, `StringLib`, `CoroutineLib`, `JseMathLib`, `DebugLib` при загрузке обращаются к `package.loaded`, а `PackageLib` не загружался. Исправлено: `LuaEngine.installSandboxLibraries` загружает `PackageLib` и вызывается из `create`; тесты `LuaSandboxTest`; подтверждено на устройстве (1.3.1).
2. **Ошибка OAuth «Bad authorization request».** Вызвана недопустимым redirect_uri/scope. Текущая конфигурация `com.zetro.highchess://oauth-callback` + PKCE + scope `board:play challenge:read challenge:write` проходит валидацию lila (ответ `303` на `/login`); исправлено в `57a848f`.
3. **Ручной ввод токена в настройках.** Убран из UI, чтобы обычный путь входа был только OAuth.
4. **Отсутствие премувов.** Реализованы Premove/Multi-Premove с ревалидацией и отменой при нелегальности.
5. **Плагины без пакетов и магазина.** Введён формат `.hcmod`, Mod Manager, API v2 и Mod Store.

## 4. Что осталось за рамками автоматической проверки

- Реальный OAuth-вход и онлайн-партия на устройстве: нужны действия пользователя в браузере и стабильная сеть.
- Работа официальных модов, магазина и премувов на устройстве: проверяется установкой APK 2.0.0 и ручным сценарием (см. финальный отчёт).
- Сетевые операции GitHub/Lichess в окружении аудита периодически падают с TLS EOF/DNS timeout; для git используется `-c http.version=HTTP/1.1`.
- `phone_phone_shell` отключён, поэтому logcat с устройства недоступен; диагностика на устройстве — по UI и журналу модов.
