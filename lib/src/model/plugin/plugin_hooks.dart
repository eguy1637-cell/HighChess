/// Hook names a Lua plugin can subscribe to.
///
/// A plugin registers handlers with:
///
/// ```lua
/// lichess.plugin({
///   id = 'my_plugin',
///   name = 'My Plugin',
///   version = '1.0.0',
///   hooks = {
///     ['move.played'] = function(event)
///       print(event.san, event.variant)
///     end,
///   },
/// })
///
/// -- Or outside of the manifest, as many times as needed:
/// lichess.hook('app.resume', function(event)
///   lichess.log('back to the app')
/// end)
/// ```
///
/// Handlers receive a single `event` table. Handlers run once per hook, in the order the user set
/// in the plugins screen (and, within a plugin, in registration order). Handler errors are logged
/// and do not stop other handlers.
abstract final class PluginHooks() {
  /// Fired once after the cached plugins have been loaded at app start.
  ///
  /// Event: `{}`.
  static const String appReady = 'app.ready';

  /// Fired when the app goes to the background.
  ///
  /// Event: `{}`.
  static const String appPause = 'app.pause';

  /// Fired when the app comes back to the foreground.
  ///
  /// Event: `{}`.
  static const String appResume = 'app.resume';

  /// Fired when a plugin is enabled and its source has been loaded.
  ///
  /// Event: `{ plugin = { id, name, version, author, description } }`.
  static const String pluginEnabled = 'plugin.enabled';

  /// Fired when a plugin is about to be disabled, removed, or replaced.
  ///
  /// Event: `{ plugin = { id, name, version, author, description } }`.
  static const String pluginDisabled = 'plugin.disabled';

  /// Fired when a move is played (games, puzzles, analysis, studies, computer games...).
  ///
  /// Event: `{ san, uci, from, to, promotion, variant, isCapture, isCheck, isCheckmate }`.
  /// `from` and `promotion` are `nil` when they do not apply (e.g. a drop move).
  static const String movePlayed = 'move.played';

  /// Fired when a new online game starts (not when it is reloaded).
  ///
  /// Event: `{ gameId, variant, speed, myColor }`. `myColor` is `nil` when spectating.
  static const String gameStart = 'game.start';

  /// Fired when an online game ends.
  ///
  /// Event: `{ gameId, status, winner, aborted, myColor }`. `winner` and `myColor` may be `nil`.
  static const String gameEnd = 'game.end';

  /// Fired when a puzzle is solved.
  ///
  /// Event: `{ puzzleId, rating, isStreak, hintShown }`.
  static const String puzzleSolved = 'puzzle.solved';

  /// Fired when a puzzle is failed.
  ///
  /// Event: `{ puzzleId, rating, isStreak, hintShown }`.
  static const String puzzleFailed = 'puzzle.failed';

  /// Every hook name dispatched by the app.
  static const Set<String> all = {
    appReady,
    appPause,
    appResume,
    pluginEnabled,
    pluginDisabled,
    movePlayed,
    gameStart,
    gameEnd,
    puzzleSolved,
    puzzleFailed,
  };
}
