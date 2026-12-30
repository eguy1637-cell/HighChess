# HighChess Mods: формат `.hcmod` и API v2

Мод HighChess — это пакет `.hcmod` (обычный zip-архив) с манифестом `manifest.json`, Lua-скриптами и ресурсами. Моды устанавливаются из файла, из буфера обмена (устаревшие одиночные `.lua`) или из магазина HighChess Mod Store. Каждый мод работает в песочнице LuaJ: без файловой системы, сети в обход API, `os`/`io`/`luajava`/`debug`/`package`/`require`; токен Lichess модам не передаётся.

Актуальная версия API: **2** (`PluginManager.API_VERSION`). Устаревшие `.lua`-плагины и их API (`plugin.*`, `app.*`, `ui.*`, `chess.*`, …) продолжают работать; новым модам рекомендуется пространство `hc.*`.

## 1. Структура пакета

```
manifest.json          обязателен, в корне архива
README.md              необязателен, показывается в предпросмотре установки
LICENSE, CHANGELOG.md  необязательны
scripts/main.lua       входной скрипт (entry из манифеста)
assets/...             ресурсы мода (тексты, данные, изображения как текст)
config/default.json    значения настроек по умолчанию (JSON-объект)
localization/ru.json   переводы (JSON-объекты, ключ -> строка)
localization/en.json   запасной язык, если языка устройства нет
```

Ограничения пакета: архив — до 8 МБ, распакованные файлы — до 16 МБ, не более 128 файлов, один файл — до 4 МБ, `manifest.json` и входной скрипт — до 1 МБ. Пути с `..`, абсолютные пути, обратные слеши и файлы вне разрешённых каталогов (`scripts/`, `assets/`, `config/`, `localization/`) отклоняются при импорте и из магазина.

## 2. Манифест `manifest.json`

```json
{
  "id": "org.example.my-mod",
  "name": "Мой мод",
  "version": "1.0.0",
  "description": "Что делает мод",
  "author": "Автор",
  "type": "UI",
  "apiVersion": 2,
  "minHighChessVersion": "2.0.0",
  "entry": "scripts/main.lua",
  "permissions": ["theme"],
  "dependencies": ["org.example.base-mod"],
  "assets": ["assets/data.txt"],
  "settings": [
    {"key": "showHints", "type": "boolean", "default": true, "label": "Показывать подсказки"}
  ],
  "license": "AGPL-3.0",
  "homepage": "https://github.com/eguy1637-cell/HighChess"
}
```

| Поле | Обязательно | Описание |
|---|---|---|
| `id` | да | Уникальный идентификатор: `a-z0-9._-`, 2–50 символов, с маленькой буквы или цифры |
| `name` | да | Название, до 60 символов |
| `version` | да | Версия `X.Y` или `X.Y.Z` (допустим суффикс `-beta` / `+build`) |
| `type` | да | `VISUAL`, `AUDIO`, `UI`, `ENGINE`, `ANALYSIS`, `TRAINING`, `DATABASE`, `GAMEPLAY`, `INTEGRATION` |
| `apiVersion` | нет | Версия API, по умолчанию 2; больше текущей — мод не устанавливается/не запускается |
| `minHighChessVersion` | нет | Минимальная версия приложения (сравнение по semver); при несовпадении установка отклоняется |
| `entry` | нет | Путь к Lua-скрипту внутри `scripts/`, по умолчанию `scripts/main.lua` |
| `permissions` | нет | Список разрешений: `network`, `lichess`, `game`, `lobby`, `theme`, `sound` |
| `dependencies` | нет | Массив id или объектов `{"id": "...", "version": "1.2.0"}`; зависимости должны быть установлены и включены |
| `assets` | нет | Список ресурсов в `assets/`; при отсутствии файла в пакете установка отклоняется |
| `settings` | нет | Объявленные настройки: `key`, `type` (`string`/`number`/`boolean`), `default`, `label` |
| `description`, `author`, `license`, `homepage` | нет | Отображаются в карточке мода |

`config/default.json` дополняет значения по умолчанию из `settings` (ключ → значение). Настройки, не объявленные ни в манифесте, ни в `config/default.json`, через `hc.settings.set` не принимаются (в лог пишется предупреждение).

## 3. Разрешения

Без явного разрешения опасные вызовы возвращают `false`/`nil`/ошибку запроса и пишут предупреждение в журнал мода.

| Разрешение | Что открывает |
|---|---|
| `network` | `hc.network.request/get/post` — произвольные HTTP-запросы без авторизации Lichess |
| `lichess` | `hc.network.*` с `auth=true`, `hc.integration.lichess.*` — запросы к API Lichess от имени пользователя |
| `theme` | `hc.theme.set` |
| `sound` | `hc.ui.sound` |
| `game` | `hc.game.play/resign/offerDraw/abort` |
| `lobby` | `hc.integration.lobby.seek/cancelSeek` |

Токен OAuth Lichess никогда не попадает в Lua-переменные: авторизованный запрос выполняет приложение по флагу `auth=true`, только если у мода есть разрешение `lichess`.

## 4. API мода (`hc.*`)

Все таблицы доступны как поля глобальной таблицы `hc`. Для совместимости старые глобальные таблицы (`plugin`, `app`, `ui`, `theme`, `storage`, `http`, `lichess`, `chess`, `game`, `localgame`, `puzzle`, `watch`, `lobby`, `analysis`) указывают на те же реализации.

### `hc.apiVersion`, `hc.mod`
`hc.apiVersion` — число 2. `hc.mod` — `id`, `name`, `version`, `author`, `type`.

### `hc.app`
`name`, `version`, `toast(text)`, `openUrl(url)` (только `http(s)://`), `currentTab()`, `openTab(name)` (`home`, `puzzle`, `learn`, `watch`, `more`, а также `play`, `settings`, `mods`, `store`, `local`, `engine`, `history`, `analysis`), `now()` (мс).

### `hc.ui`
- `toast(text)`, `addAction(label, fn)`, `addMenuItem(label, fn)` — кнопка в карточке мода и пункт в «Ещё».
- `addWidget(title, fn)` — карточка на главном экране. `fn()` возвращает строку или таблицу строк; выполняется в фоне с лимитом времени, есть кнопка «Обновить».
- `addTab(id, title, fn)` — вкладка в «Ещё → Вкладки модов».
- `notation(fn)` — пользовательская нотация ходов для анализа. `fn(ctx)` получает `san`, `uci`, `mover`, `from`, `to`, `promotion`, `piece` и возвращает строку (до 24 символов). `notation(nil)` снимает нотацию.
- `sound(name)` (`move`, `capture`, `castle`, `check`, `end`, `promote`) — требуется `sound`.
- `pieceSet()`, `boardTheme()` — текущие значения из настроек.

### `hc.game`
`current()` — снимок активной партии (онлайн, иначе локальной) или `nil`: `gameId`, `fen`, `initialFen`, `moves`, `lastMove`, `turn`, `myColor`, `myTurn`, `status`, `winner`, `finished`, `resultLabel`, `white`/`black`, `wtime`/`btime`, `premoves`. `isMyTurn()`, `play(uci)`, `resign()`, `offerDraw()`, `abort()` (три последних и `play` требуют `game`).

### `hc.chess`
`startFen`, `legalMoves(fen)`, `move(fen, uci)` (новый FEN или `nil`), `afterMoves(initialFen, moves)` (строка ходов через пробел), `sideToMove(fen)`, `isCheck(fen)`, `isCheckmate(fen)`, `isStalemate(fen)`, `bookMoves(initialFen, movesString)` — теоретические продолжения из встроенной книги, `isBook(initialFen, movesBeforeString, uci)` — есть ли ход в книге.

### `hc.analysis`
`registerRule(id, label, baseClass, fn)` — правило классификации ходов (высший приоритет). `baseClass`: `brilliant`, `great`, `best`, `excellent`, `good`, `book`, `inaccuracy`, `mistake`, `blunder`, `forced`, `only_move`; `fn(ctx)` получает `uci`, `san`, `mover`, `ply`, `before`, `after`, `cpLoss` и возвращает `true`, если правило сработало. `unregisterRule(id)`.

### `hc.theme`
`set(key, "#RRGGBB" | "#AARRGGBB")`, `reset()`, `get(key)`, `keys()`. Допустимые ключи: `background`, `surface`, `surfaceHigh`, `primary`, `onPrimary`, `text`, `muted`, `error`, `success`, `brown`, `brownDark`, `boardLight`, `boardDark`, `highlight`, `selected`, `legalDot`, `check`, `lightPiece`, `darkPiece`. Требуется разрешение `theme`.

### `hc.assets`
Только собственный каталог `assets/` мода. `list()` — пути `assets/...`; `read(path)` — текст (до 512 КБ) или `nil`; `exists(path)`. Пути с `..` и выход за пределы `assets/` отклоняются.

### `hc.storage`
Личное хранилище мода (SharedPreferences): `get(key, default)`, `set(key, value)`, `remove(key)`, `keys()`, `clear()`. Хранятся строки.

### `hc.network`
`request(method, url, headers, body, auth)` → `{ok, status, body, error}`; `get(url, headers, auth)`, `post(url, body, contentType, auth)`. `url` — только `http(s)://`. Без `auth=true` нужно разрешение `network`; с `auth=true` — разрешение `lichess`, запрос подписывается токеном на стороне приложения. Ответ ограничен по размеру.

### `hc.integration`
`openUrl(url)`, `lichess.*` (`api`, `get`, `post`, `postForm`, `account`, `playMove`, `resign`, `abort`, `offerDraw`, `challenge`, `acceptChallenge`, `declineChallenge`; нужно `lichess`), `lobby.seek(minutes, increment, rated)` / `lobby.cancelSeek()` (нужно `lobby`).

### `hc.events`
`on(event, fn)` — подписка на события приложения (`game.start`, `game.move`, `game.end`, `game.state`, `game.premove`, `game.premove.cancelled`, `puzzle.solved`, `watch.move`, `tab.change`, `analysis.complete`, `auth.login`, `auth.logout`, `challenge.received`, `app.start`, …) или собственные события мода; короткое имя `myEvent` трактуется как `mod.myEvent`. `emit(name, data)` — широковещательное событие `mod.<name>` для всех включённых модов. `mod.enabled` / `mod.disabled` вызываются при включении/отключении.

### `hc.settings`
`get(key, default)`, `set(key, value)`, `all()`. Значения — строки, числа, логические; ключи должны быть объявлены в манифесте или `config/default.json`.

### `hc.localization`
`lang` — язык устройства (например `ru`), `t(key, vars)` — перевод из `localization/<lang>.json` с откатом на `en.json` и затем на сам ключ. Вложенные ключи допускаются через точку (`menu.title`). Подстановки: `t("hello", {name = "Мир"})` для строки `"Привет, {name}"`.

## 5. Хуки и события

`hc.events.on("game.move", function(e) ... end)`; данные события — таблица. Список событий приложения тот же, что в [PLUGINS.md](PLUGINS.md) (раздел «Хуки»), плюс `mod.enabled`, `mod.disabled`, `game.premove`, `game.premove.cancelled`. `hc.events.emit("refresh", {...})` вызовет обработчики `mod.refresh` у всех включённых модов (включая отправителя).

## 6. Безопасность и лимиты

- Песочница LuaJ: `os`, `io`, `luajava`, `debug`, `package`, `require`, `dofile`, `loadfile` недоступны.
- Загрузка мода — до 3 с, вызов хука/действия — до 1.5 с, виджет/вкладка — до 1.2 с, нотация — до 0.3 с, правило классификации — до 0.4 с.
- Хук-счётчик инструкций (порог 30 000) прерывает бесконечные циклы; зависший мод автоматически отключается с ошибкой «превышен лимит выполнения».
- Исключение в моде логируется и не влияет на другие моды и приложение; ошибки загрузки показываются в карточке мода и очищают его виджеты, вкладки, темы и правила.
- Установка `.hcmod` атомарна: файлы пишутся в staging-каталог, прежняя версия переносится в backup; при ошибке на любом шаге выполняется откат. После установки сохраняется SHA-256 пакета.
- Каталог хранения — `filesDir/mods`; при первом запуске данные старых плагинов из `filesDir/plugins` переносятся автоматически. Index (`index.json`) хранит id, тип, источник, каталог, entry, контрольную сумму, разрешения, зависимости и порядок.

## 7. HighChess Mod Store

- Каталог: `store/catalog.json` (схема `schema: 1`), пакеты — `store/packages/<id>-<version>.hcmod`. Эти же файлы встроены в APK в `assets/store/` как офлайн-копия.
- Приложение загружает каталог с `Prefs.DEFAULT_STORE_URL` (raw GitHub `store/catalog.json`); при отсутствии сети использует встроенный каталог. Пакет скачивается по `file` относительно URL каталога, проверяется SHA-256 из каталога, затем устанавливается через Mod Manager (с предварительной установкой зависимостей и проверкой `minHighChessVersion`).
- Кнопка «Установить/Обновить» в «Магазин модов» предварительно ставит зависимости из каталога (с защитой от циклов).
- Официальные моды в каталоге: «Материал и дебют» (`org.highchess.mod.material-meter`), «Дебютный тренер» (`org.highchess.mod.opening-coach`), «Русская нотация» (`org.highchess.mod.russian-notation`), «Песочная тема» (`org.highchess.mod.sand-theme`), «Детектор жертв» (`org.highchess.mod.sacrifice-detector`).
- Исходники официальных модов — `mods-src/<id>/`; сборка пакетов и каталога — `python3 tools/build_mods.py` (пересобирает `app/src/main/assets/store/` и `store/`).
- Отдельный сайт магазина — проект `highchess-mod-store` (лежит рядом с репозиторием приложения); он читает `catalog.json` и `packages/` из `store/`.

## 8. Миграция со старых `.lua`-плагинов

- Одиночный `.lua` устанавливается как раньше (импорт из файла или буфера) и получает `type = SCRIPT`, `source = legacy`. Для перехода на `.hcmod` оберните скрипт в пакет с `manifest.json` и замените `plugin.*` на `hc.*` (по желанию — старые имена продолжат работать).
- `lichess.token` удалён: токен нельзя получить из Lua. Используйте `hc.network.request(..., auth = true)` или `hc.integration.lichess.*` с разрешением `lichess`.
- Метаданные из комментариев (`-- name:`, `-- version:`, …) по-прежнему читаются для legacy-файлов.

## 9. SDK и примеры

- Примеры исходников модов: `mods-src/` в репозитории (5 официальных модов) и `mods-examples/` в рабочей папке проекта (шаблон `example-mod`).
- Быстрый шаблон `.hcmod`:

```
example-mod/
  manifest.json
  scripts/main.lua
  localization/ru.json
  localization/en.json
  config/default.json
  README.md
```

```lua
local t = hc.localization.t
hc.ui.addWidget(t("widget_title"), function()
    local g = hc.game.current()
    if not g then return t("no_game") end
    return t("fen_line", { fen = g.fen })
end)
```

Собрать пакет вручную: `cd example-mod && zip -r ../example-mod.hcmod manifest.json scripts assets config localization README.md` (файлы должны лежать в корне архива). Для официальных модов используйте `tools/build_mods.py`.
