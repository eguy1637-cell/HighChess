import 'package:lichess_mobile/src/model/plugin/lua_plugin_runtime.dart';

/// Runs the active Lua plugins and dispatches hooks to them in order.
///
/// The engine only holds enabled plugins: the controller adds and removes runtimes as the user
/// enables, disables, reorders or removes them.
class PluginEngine() {
  /// Active runtimes, in execution order.
  final Map<String, LuaPluginRuntime> _runtimes = <String, LuaPluginRuntime>{};

  /// Ids of the active plugins, in execution order.
  List<String> get pluginIds => List<String>.unmodifiable(_runtimes.keys);

  /// Whether no plugin is active.
  bool get isEmpty => _runtimes.isEmpty;

  /// Number of active plugins.
  int get length => _runtimes.length;

  /// Adds [runtime], replacing the one with the same id in place if it exists.
  ///
  /// Returns the replaced runtime, if any; the caller is responsible for disposing it.
  LuaPluginRuntime? put(LuaPluginRuntime runtime) {
    final replaced = _runtimes[runtime.id];
    _runtimes[runtime.id] = runtime;
    return replaced;
  }

  /// Removes and returns the runtime with [id], if any.
  LuaPluginRuntime? remove(String id) => _runtimes.remove(id);

  /// Returns the runtime with [id], if any.
  LuaPluginRuntime? runtimeFor(String id) => _runtimes[id];

  /// Removes every runtime without disposing them.
  void clear() {
    _runtimes.clear();
  }

  /// Reorders the active runtimes according to [orderedIds].
  ///
  /// Ids that are not active are ignored; active runtimes missing from [orderedIds] are kept at
  /// the end in their previous relative order.
  void setOrder(Iterable<String> orderedIds) {
    final ordered = <String, LuaPluginRuntime>{};
    for (final id in orderedIds) {
      final runtime = _runtimes.remove(id);
      if (runtime != null) {
        ordered[id] = runtime;
      }
    }
    ordered.addAll(_runtimes);
    _runtimes
      ..clear()
      ..addAll(ordered);
  }

  /// Dispatches [hookName] to every active plugin, in order.
  ///
  /// A failing handler is logged through its runtime's error callback and does not stop the next
  /// plugins.
  void dispatch(String hookName, [Map<String, Object?> data = const {}]) {
    for (final runtime in List<LuaPluginRuntime>.of(_runtimes.values)) {
      runtime.dispatch(hookName, data);
    }
  }

  /// Disposes every active runtime and empties the engine.
  void dispose() {
    for (final runtime in _runtimes.values) {
      runtime.dispose();
    }
    _runtimes.clear();
  }
}
