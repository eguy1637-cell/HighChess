import 'package:lichess_mobile/src/model/plugin/plugin_ids.dart';
import 'package:lua_dardo_plus/lua.dart';

/// Receives text written by a Lua plugin through `print(...)` or `lichess.log(...)`.
typedef LuaPluginLogCallback = void Function(String message);

/// Receives errors raised by a plugin while loading or while handling a hook.
typedef LuaPluginErrorCallback = void Function(String context, String message);

/// Metadata declared by a plugin with `lichess.plugin({...})`.
class const LuaPluginMetadata({
  required final String id,
  required final String name,
  final String version = '',
  final String author = '',
  final String description = '',
});

/// A Lua plugin loaded in its own sandboxed Lua state.
///
/// The plugin can register hook handlers with `lichess.hook(name, fn)` or declare them in the
/// `hooks` table of `lichess.plugin({...})`. This class is pure Dart and keeps no Flutter
/// dependency, so it can be tested without the Flutter test runner.
class LuaPluginRuntime({
  /// Id to use when the plugin does not declare one in its manifest.
  ///
  /// Must already be sanitized with [sanitizePluginId].
  required final String fallbackId,

  /// Lua source code of the plugin.
  required final String source,

  /// Receives text written by the plugin with `print(...)` or `lichess.log(...)`.
  final LuaPluginLogCallback? onLog,

  /// Receives errors raised by the plugin while handling a hook.
  final LuaPluginErrorCallback? onError,
}) {
  LuaState? _lua;
  LuaPluginMetadata? _metadata;
  String? _loadError;
  String? _lastError;
  bool _disposed = false;

  /// Registered hook handlers, in registration order, for each hook name.
  final Map<String, List<int>> _hookRefs = <String, List<int>>{};

  /// The plugin id: the manifest id when the plugin declared one, otherwise [fallbackId].
  String get id => _metadata?.id ?? fallbackId;

  /// Metadata declared by the plugin, or a default one based on [fallbackId].
  LuaPluginMetadata get metadata =>
      _metadata ?? LuaPluginMetadata(id: fallbackId, name: fallbackId);

  /// Whether the plugin chunk was loaded successfully and the runtime is not disposed.
  bool get isLoaded => _lua != null && !_disposed;

  /// Why the last [load] failed, or `null` if it succeeded.
  String? get loadError => _loadError;

  /// The last error raised while handling a hook, or `null` if none occurred.
  String? get lastError => _lastError;

  /// Names of the hooks this plugin registered a handler for.
  List<String> get hooks => List<String>.unmodifiable(_hookRefs.keys);

  /// Number of handlers registered for [hookName].
  int hookCount(String hookName) => _hookRefs[hookName]?.length ?? 0;

  /// Executes the plugin source in a fresh Lua state.
  ///
  /// Returns `true` on success, `false` on a syntax or runtime error (available in [loadError]).
  /// This method never throws.
  bool load() {
    if (_disposed) {
      _loadError = 'Plugin has been disposed';
      return false;
    }
    if (_lua != null) {
      return true;
    }

    _loadError = null;
    _lastError = null;
    _metadata = null;
    _hookRefs.clear();

    try {
      final lua = LuaState.newState();
      lua.openLibs();
      _sandbox(lua);
      _registerApi(lua);

      final loadStatus = lua.loadString(source);
      if (loadStatus != ThreadStatus.luaOk) {
        _loadError = _errorMessage(lua);
        _resetOnFailure();
        return false;
      }

      final callStatus = lua.pCall(0, 0, 0);
      if (callStatus != ThreadStatus.luaOk) {
        _loadError = _errorMessage(lua);
        _resetOnFailure();
        return false;
      }

      lua.setTop(0);
      _lua = lua;
      return true;
    } catch (error) {
      _loadError = _cleanError(error);
      _resetOnFailure();
      return false;
    }
  }

  void _resetOnFailure() {
    _hookRefs.clear();
    _metadata = null;
  }

  /// Calls every handler registered for [hookName] with a table built from [data].
  ///
  /// Returns `true` when at least one handler ran and all of them succeeded. Handler errors are
  /// reported through [onError] and stored in [lastError]; they never throw and never prevent the
  /// remaining handlers from running.
  bool dispatch(String hookName, [Map<String, Object?> data = const {}]) {
    final lua = _lua;
    if (lua == null || _disposed) return false;
    final refs = _hookRefs[hookName];
    if (refs == null || refs.isEmpty) return false;

    var invoked = false;
    var allOk = true;
    for (final ref in List<int>.of(refs)) {
      if (!identical(_lua, lua)) break;
      invoked = true;
      final baseTop = lua.getTop();
      try {
        lua.rawGetI(luaRegistryIndex, ref);
        _pushValue(lua, data);
        final status = lua.pCall(1, 0, 0);
        if (status != ThreadStatus.luaOk) {
          allOk = false;
          _reportError('hook $hookName', _errorMessage(lua));
        }
      } catch (error) {
        allOk = false;
        _reportError('hook $hookName', _cleanError(error));
      } finally {
        if (lua.getTop() > baseTop) {
          lua.setTop(baseTop);
        }
      }
    }
    return invoked && allOk;
  }

  /// Releases the Lua state and unregisters all hooks.
  void dispose() {
    _disposed = true;
    _lua = null;
    _hookRefs.clear();
  }

  /// Removes standard libraries and globals that could touch the device, the file system or load
  /// arbitrary code. Plugins keep the base library (minus `load`/`dofile`/`loadfile`), `table`,
  /// `string`, `math` and `coroutine`.
  void _sandbox(LuaState lua) {
    for (final global in const [
      'os',
      'io',
      'package',
      'require',
      'dofile',
      'loadfile',
      'load',
      'collectgarbage',
      'debug',
    ]) {
      lua.pushNil();
      lua.setGlobal(global);
    }
  }

  void _registerApi(LuaState lua) {
    lua.pushDartFunction(_print);
    lua.setGlobal('print');

    lua.newTable();
    lua.pushDartFunction(_hook);
    lua.setField(-2, 'hook');
    lua.pushDartFunction(_plugin);
    lua.setField(-2, 'plugin');
    lua.pushDartFunction(_print);
    lua.setField(-2, 'log');
    lua.setGlobal('lichess');
  }

  /// `print(...)` and `lichess.log(...)`: forwards the arguments to [onLog].
  int _print(LuaState lua) {
    final count = lua.getTop();
    final parts = <String>[];
    for (var i = 1; i <= count; i++) {
      lua.toString2(i); // Pushes the string representation of the value at i.
      parts.add(lua.toStr(-1) ?? '');
      lua.pop(1);
    }
    onLog?.call(parts.join('\t'));
    return 0;
  }

  /// `lichess.hook(name, fn)`: registers [fn] for the hook [name].
  int _hook(LuaState lua) {
    if (lua.type(1) != LuaType.luaString) {
      return lua.error2('lichess.hook(name, fn): hook name must be a string');
    }
    if (!lua.isFunction(2)) {
      return lua.error2('lichess.hook(name, fn): handler must be a function');
    }
    final name = lua.toStr(1)?.trim();
    if (name == null || name.isEmpty) {
      return lua.error2('lichess.hook(name, fn): hook name cannot be empty');
    }
    _refHook(lua, name, 2);
    return 0;
  }

  /// `lichess.plugin({ id = ..., name = ..., version = ..., author = ..., description = ...,
  /// hooks = { [name] = fn, ... } })`: declares the plugin metadata and optional hooks.
  int _plugin(LuaState lua) {
    if (!lua.isTable(1)) {
      return lua.error2('lichess.plugin(manifest) expects a table');
    }

    final manifestId = _readStringField(lua, 1, 'id');
    final sanitizedId = manifestId == null ? '' : sanitizePluginId(manifestId);
    final id = sanitizedId.isEmpty ? fallbackId : sanitizedId;
    final name = _readStringField(lua, 1, 'name')?.trim();
    _metadata = LuaPluginMetadata(
      id: id,
      name: name == null || name.isEmpty ? id : name,
      version: _readStringField(lua, 1, 'version')?.trim() ?? '',
      author: _readStringField(lua, 1, 'author')?.trim() ?? '',
      description: _readStringField(lua, 1, 'description')?.trim() ?? '',
    );

    lua.getField(1, 'hooks');
    final hooksType = lua.type(-1);
    if (hooksType == LuaType.luaTable) {
      final hooksIndex = lua.getTop();
      lua.pushNil();
      while (lua.next(hooksIndex)) {
        // Key at -2, value at -1.
        if (lua.type(-2) != LuaType.luaString) {
          return lua.error2('lichess.plugin: hook names must be strings');
        }
        final hookName = lua.toStr(-2)?.trim();
        if (hookName == null || hookName.isEmpty) {
          return lua.error2('lichess.plugin: hook name cannot be empty');
        }
        if (!lua.isFunction(-1)) {
          return lua.error2('lichess.plugin: hook "%s" must be a function', [hookName]);
        }
        _refHook(lua, hookName, -1);
        lua.pop(1); // Pop the value, keep the key for the next iteration.
      }
    } else if (hooksType != LuaType.luaNil) {
      return lua.error2('lichess.plugin: hooks must be a table');
    }
    lua.pop(1); // Pop the hooks table (or nil).
    return 0;
  }

  void _refHook(LuaState lua, String name, int functionIndex) {
    lua.pushValue(functionIndex);
    final ref = lua.ref(luaRegistryIndex);
    if (ref >= 0) {
      _hookRefs.putIfAbsent(name, () => <int>[]).add(ref);
    }
  }

  String? _readStringField(LuaState lua, int tableIndex, String key) {
    lua.getField(tableIndex, key);
    String? value;
    if (lua.isString(-1) || lua.isNumber(-1)) {
      value = lua.toStr(-1);
    }
    lua.pop(1);
    return value;
  }

  void _reportError(String context, String message) {
    _lastError = '$context: $message';
    onError?.call(context, message);
  }

  /// Reads the error object at the top of the Lua stack and removes it.
  String _errorMessage(LuaState lua) {
    String? message;
    if (lua.getTop() > 0) {
      message = lua.toStr(-1);
    }
    return _cleanErrorMessage(message ?? 'Unknown Lua error');
  }

  /// Pushes [value] onto the Lua stack as a Lua value.
  ///
  /// Maps become tables with string keys, lists become sequence tables (1-based). Unsupported
  /// objects are converted with `toString()`.
  void _pushValue(LuaState lua, Object? value) {
    switch (value) {
      case null:
        lua.pushNil();
      case final bool v:
        lua.pushBoolean(v);
      case final int v:
        lua.pushInteger(v);
      case final double v:
        lua.pushNumber(v);
      case final String v:
        lua.pushString(v);
      case final List<Object?> list:
        lua.createTable(list.length, 0);
        for (var i = 0; i < list.length; i++) {
          _pushValue(lua, list[i]);
          lua.rawSetI(-2, i + 1);
        }
      case final Map<Object?, Object?> map:
        lua.createTable(0, map.length);
        for (final entry in map.entries) {
          lua.pushString(entry.key.toString());
          _pushValue(lua, entry.value);
          lua.rawSet(-3);
        }
      default:
        lua.pushString(value.toString());
    }
  }
}

String _cleanErrorMessage(String message) {
  var cleaned = message.trim();
  if (cleaned.startsWith('Exception: ')) {
    cleaned = cleaned.substring('Exception: '.length).trim();
  }
  if (cleaned.startsWith('[unknown] ')) {
    cleaned = cleaned.substring('[unknown] '.length).trim();
  }
  return cleaned.isEmpty ? 'Unknown Lua error' : cleaned;
}

String _cleanError(Object error) => _cleanErrorMessage(error.toString());
