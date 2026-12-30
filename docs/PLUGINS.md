# HighChess Plugin API v1 (legacy Lua)

> **Устаревший API.** Актуальный формат — пакеты `.hcmod` и API v2 `hc.*`, см. [MODS.md](MODS.md). Одиночные `.lua`-файлы и их глобальные таблицы (`plugin.*` и др.) поддерживаются для совместимости; `lichess.token` удалён — используйте `http.request(..., auth = true)` или `lichess.*` с разрешением `lichess`.

Плагины — это файлы `.lua`, которые устанавливаются в приложении через «Ещё → Моды → Вставить Lua-код из буфера» (или как `.hcmod`-пакет). Код выполняется в песочнице LuaJ: без файловой системы, без `os`/`io`/`luajava`/`debug`/`require`, в отдельном фоновом потоке, с ограничением времени и числа инструкций. Зависший или упавший плагин не роняет приложение: ошибка попадает в лог плагина, а при превышении лимита плагин автоматически отключается.

Версия API v1 (`PluginManager.API_VERSION` теперь равен 2; старые глобальные таблицы остаются алиасами `hc.*`).

## Метаданные

Заголовки задаются комментариями в начале файла:

```lua
-- name: Моё имя
-- version: 1.0
-- author: Автор
-- description: Что делает плагин
-- minApi: 1
-- permissions: network, lichess, theme
-- entry: main
-- dependencies: other_plugin_id
```

| Поле | Описание |
|---|---|
| `name`, `version`, `author`, `description` | Отображаются в списке плагинов |
| `minApi` | Минимальная версия API. Если больше версии приложения — плагин не запускается и показывает ошибку |
| `permissions` | Опасные возможности через запятую (см. ниже) |
| `entry` | Зарезервировано (точка входа для будущих версий) |
| `dependencies` | ID плагинов, которые должны быть установлены и включены (через запятую); иначе плагин не запускается и показывает ошибку |

### Разрешения

Без явного разрешения опасные функции возвращают `false`/`nil` и пишут предупреждение в лог.

| Разрешение | Что открывает |
|---|---|
| `network` | `http.request`, `http.get`, `http.post` |
| `lichess` | `lichess.*` (токен, API, ходы, вызовы) |
| `theme` | `theme.set` |
| `game` | `game.play`, `game.resign`, `game.offerDraw`, `game.abort` |
| `lobby` | `lobby.seek`, `lobby.cancelSeek` |
| `sound` | `ui.sound` |

Без разрешений доступны: `plugin.*`, `app.*`, `ui.toast`, `ui.addAction`, `ui.addMenuItem`, `ui.pieceSet`, `ui.boardTheme`, `storage.*`, `chess.*`, `game.current`, `localgame.current`, `puzzle.current`, `watch.current`, `analysis.*`, `theme.get/keys/reset`, `json.*`, `print`.

## Ограничения

- Размер файла — до 600 КБ.
- Загрузка плагина — до 3 с, каждый вызов хука/действия — до 1.5 с, правило классификации — до 0.4 с.
- Не более 30 000 проверок счётчика (примерно 15 млн инструкций Lua) за один вызов; бесконечный цикл прерывается, плагин отключается.
- Хуки и действия плагина выполняются последовательно в одном фоновом потоке. Исключение в плагине изолировано: логируется и не влияет на остальные плагины и приложение.
- Ошибки загрузки (синтаксис, `minApi`, выброшенное исключение) показываются в карточке плагина.
- `require`, `dofile`, `loadfile`, `package`, `debug`, `os`, `io`, `luajava` недоступны.

## Хуки (`plugin.on`)

```lua
plugin.on("game.start", function(data) ... end)
```

| Хук | Когда вызывается |
|---|---|
| `app.start`, `app.pause`, `app.resume`, `app.stop` | Жизненный цикл приложения |
| `auth.login`, `auth.logout` | Вход и выход из аккаунта Lichess |
| `game.start`, `game.state`, `game.move`, `game.end` | События онлайн-партии |
| `puzzle.start`, `puzzle.solved`, `puzzle.failed` | Задачи |
| `watch.featured`, `watch.move` | Lichess TV |
| `tab.change` | Смена вкладки |
| `plugin.enabled`, `plugin.disabled` | Включение/отключение плагина |
| `analysis.start`, `analysis.move`, `analysis.complete`, `analysis.navigate` | Анализ партий |
| `challenge.received` | Получен вызов на партию |

Хук получает один аргумент — таблицу с данными события.

## Глобальные таблицы

- `plugin` — `id`, `name`, `version`, `author`, `on(event, fn)`, `action(label, fn)`, `menu(label, fn)`, `toast(text)`, `log(...)`.
- `app` — `name`, `version`, `toast(text)`, `openUrl(url)`, `currentTab()`, `openTab(name)` (`home`, `puzzles`, `learn`, `watch`, `more`), `now()` (миллисекунды).
- `ui` — `toast`, `addAction(label, fn)`, `addMenuItem(label, fn)`, `addWidget(title, fn)`, `addTab(id, title, fn)`, `notation(fn)`, `sound(name)` (`move`, `capture`, `castle`, `check`, `end`, `promote`; нужно разрешение `sound`), `pieceSet()`, `boardTheme()`.
  - `addWidget(title, fn)` — карточка на главном экране. `fn()` возвращает строку или таблицу строк (каждая с новой строки); вызывается в фоне при открытии экрана и по кнопке «Обновить».
  - `addTab(id, title, fn)` — вкладка в разделе «Ещё → Вкладки плагинов». `fn()` возвращает строку или таблицу строк.
  - `notation(fn)` — кастомная нотация ходов для списка партии в анализе. `fn(move)` получает `{san, uci, mover, from, to, promotion, piece}` и возвращает строку (до 24 символов). Повторный вызов заменяет форматтер, `ui.notation(nil)` отключает.
- `theme` — `set(key, value)` (нужно разрешение `theme`; цвета в формате `#RRGGBB` или `#AARRGGBB`, некорректные значения отклоняются), `reset()`, `get(key)`, `keys()`. Ключи: `background`, `surface`, `surfaceHigh`, `primary`, `onPrimary`, `text`, `muted`, `error`, `success`, `brown`, `brownDark`, `boardLight`, `boardDark`, `highlight`, `selected`, `legalDot`, `check`, `lightPiece`, `darkPiece`. Пользовательская тема из настроек применяется поверх темы плагина; при сбое загрузки плагина его цвета автоматически снимаются.
- `storage` — `get(key, default)`, `set(key, value)`, `remove(key)`, `keys()`, `clear()`. Изолировано для каждого плагина.
- `http` — `request(method, url, headers?, body?, auth?)`, `get(url, headers?)`, `post(url, body?, contentType?, headers?)`; возвращают `{ ok, status, body }`. Нужно разрешение `network`.
- `lichess` — `token()`, `api(method, path, body?, contentType?)`, `get(path, headers?)`, `post(path, body?, contentType?)`, `postForm(path, form)`, `account()`, `playMove(gameId, uci)`, `resign(gameId)`, `abort(gameId)`, `offerDraw(gameId)`, `challenge(user, time, inc, rated, color)`, `acceptChallenge(id)`, `declineChallenge(id)`. Нужно разрешение `lichess`.
- `chess` — `startFen`, `legalMoves(fen)`, `move(fen, uci)` (FEN или `nil`), `afterMoves(fen, movesString)`, `sideToMove(fen)`, `isCheck(fen)`, `isCheckmate(fen)`, `isStalemate(fen)`.
- `game` — `current()` (онлайн-партия, иначе локальная), `play(uci)`, `resign()`, `offerDraw()`, `abort()`, `isMyTurn()`. Действия требуют разрешение `game`.
- `localgame.current()`, `puzzle.current()`, `watch.current()` — снимки состояния или `nil`.
- `lobby` — `seek(timeMinutes, incSeconds, rated)`, `cancelSeek()` (нужно разрешение `lobby`).
- `json` — `encode(value)`, `decode(text)`.
- `analysis` — пользовательская классификация ходов (см. ниже).
- `print(...)` — пишет в лог плагина.

## Своя классификация ходов

```lua
-- Плагин может пометить ход своей категорией на основе оценки движка.
-- fn(ctx) возвращает true, чтобы применить правило.
-- ctx: uci, san, mover ("white"/"black"), ply, before, after (сантипешки с точки зрения ходящего), cpLoss
analysis.registerRule("my_blunder", "Мой зевок", "BLUNDER", function(ctx)
  return ctx.cpLoss ~= nil and ctx.cpLoss > 200
end)
analysis.unregisterRule("my_blunder")
```

Базовые классы: `BRILLIANT`, `GREAT`, `BEST`, `EXCELLENT`, `GOOD`, `BOOK`, `INACCURACY`, `MISTAKE`, `BLUNDER`, `FORCED`, `ONLY`. Правила плагинов проверяются раньше встроенных. Подпись правила (`label`) показывается в разборе хода рядом с цветом класса.

## Установка

При выборе файла `.lua` приложение сначала показывает предпросмотр: имя, версию, автора, описание, минимальную версию API и запрашиваемые разрешения. Установка происходит только после подтверждения. Плагин исполняется в фоне, его можно перезагрузить кнопкой «Перезагрузить» без перезапуска приложения.

## Примеры

Готовые примеры лежат в папке `plugins-examples/` рядом с репозиторием:
`hello-world.lua`, `theme-forest.lua`, `puzzle-streak.lua`, `lichess-profile.lua`, `game-greeting.lua`, `widget-info.lua`, `custom-classification.lua`, `custom-sound.lua`, `plugin-settings.lua`, `tab-and-widget.lua`, `custom-notation.lua`, а также тестовые `broken-error.lua` и `invalid-meta.lua`.

Минимальный плагин:

```lua
-- name: Hello World
-- version: 1.0
-- author: Zetro
-- description: Приветствие при запуске
-- minApi: 1

plugin.on("app.start", function()
  plugin.toast("Привет из Lua-плагина!")
end)
```
