import 'package:fast_immutable_collections/fast_immutable_collections.dart';
import 'package:lichess_mobile/src/model/plugin/lua_plugin_runtime.dart';
import 'package:lichess_mobile/src/model/plugin/plugin_engine.dart';
import 'package:lichess_mobile/src/model/plugin/plugin_hooks.dart';
import 'package:lichess_mobile/src/model/plugin/plugin_ids.dart';
import 'package:lichess_mobile/src/model/plugin/plugin_state.dart';
import 'package:lichess_mobile/src/model/plugin/plugin_store.dart';
import 'package:logging/logging.dart';
import 'package:meta/meta.dart';

final _logger = Logger('Plugins');

/// Receives text written by a plugin with `print(...)` or `lichess.log(...)`.
typedef PluginLogHandler = void Function(String pluginId, String message);

/// Receives errors raised by a plugin while handling a hook.
typedef PluginErrorHandler = void Function(String pluginId, String context, String message);

/// Outcome of importing a plugin from a `.lua` file.
@immutable
class const PluginImportResult({
  /// The installed plugin on success, `null` on failure.
  final PluginEntry? plugin,

  /// Why the plugin was rejected, `null` on success.
  final String? error,
}) {
  factory success(PluginEntry plugin) => PluginImportResult(plugin: plugin);

  factory failure(String error) => PluginImportResult(error: error);

  bool get isSuccess => error == null;
}

/// Pure Dart manager for the Lua plugins: loads them from a [PluginStore], runs enabled plugins
/// in a [PluginEngine], applies the user's changes and persists them.
///
/// It has no Flutter or Riverpod dependency so its behavior can be tested without the Flutter
/// test runner. The Riverpod controller wraps it and mirrors [state] into a provider.
class PluginManager({
  required final PluginStore store,
  required final PluginEngine engine,
  final PluginLogHandler? onLog,
  final PluginErrorHandler? onError,
  final void Function(PluginsState state)? onStateChanged,
}) {
  PluginsState _state = const PluginsState();
  Future<void>? _startFuture;
  Future<void> _pendingPersist = Future<void>.value();
  bool _disposed = false;

  PluginsState get state => _state;

  void _setState(PluginsState next) {
    _state = next;
    onStateChanged?.call(next);
  }

  /// Loads the cached plugins and activates the ones marked as enabled, then fires `app.ready`.
  ///
  /// Safe to call more than once: only the first call loads the plugins. Every action awaits it.
  Future<void> start() => _startFuture ??= _start();

  Future<void> _start() async {
    if (_disposed) return;
    _setState(_state.copyWith(isLoading: true));

    IList<StoredPlugin> stored;
    try {
      stored = await store.loadAll();
    } catch (error, stackTrace) {
      _logger.warning('Could not load cached plugins', error, stackTrace);
      stored = const IListConst<StoredPlugin>([]);
    }
    if (_disposed) return;

    final entries = <PluginEntry>[];
    var changed = false;
    for (final StoredPlugin item in stored) {
      final entry = PluginEntry.fromStored(item);
      if (!entry.enabled) {
        _addOrReplace(entries, entry);
        continue;
      }

      final runtime = _createRuntime(entry.id, entry.source);
      if (!runtime.load()) {
        final error = runtime.loadError ?? 'Unknown Lua error';
        runtime.dispose();
        changed = true;
        _addOrReplace(entries, entry.copyWith(enabled: false, error: error));
        continue;
      }

      final metadata = runtime.metadata;
      final loadedEntry = entry.copyWith(
        id: metadata.id,
        name: metadata.name,
        version: metadata.version,
        author: metadata.author,
        description: metadata.description,
      );
      if (loadedEntry.id != entry.id ||
          loadedEntry.name != entry.name ||
          loadedEntry.version != entry.version ||
          loadedEntry.author != entry.author ||
          loadedEntry.description != entry.description) {
        changed = true;
      }
      _addOrReplace(entries, loadedEntry);
      engine.put(runtime);
    }

    final next = IList<PluginEntry>(entries);
    _syncEngineOrder(next);
    if (changed) {
      await _persist(next);
      if (_disposed) return;
    }
    final newlyEnabled = entries.where((entry) => entry.enabled).toList();
    _setState(_state.copyWith(plugins: next, isLoading: false, isStarted: true));
    for (final PluginEntry entry in newlyEnabled) {
      engine.dispatch(PluginHooks.pluginEnabled, {'plugin': entry.toHookInfo()});
    }
    engine.dispatch(PluginHooks.appReady);
  }

  void _addOrReplace(List<PluginEntry> entries, PluginEntry entry) {
    final index = entries.indexWhere((existing) => existing.id == entry.id);
    if (index >= 0) {
      entries[index] = entry;
    } else {
      entries.add(entry);
    }
  }

  /// Imports or replaces a plugin from [source], loaded from [fileName].
  ///
  /// The source is executed to validate it and read its manifest. Invalid plugins are rejected and
  /// leave the installed plugins untouched. A valid plugin replacing an existing id keeps its
  /// position and enabled state; a new plugin is appended and enabled.
  Future<PluginImportResult> importPlugin({
    required String fileName,
    required String source,
  }) async {
    await start();
    if (_disposed) {
      return PluginImportResult.failure('The plugin manager is disposed.');
    }
    if (source.trim().isEmpty) {
      return PluginImportResult.failure('The plugin file is empty.');
    }

    final runtime = _createRuntime(pluginIdFromFileName(fileName), source);
    if (!runtime.load()) {
      final error = runtime.loadError ?? 'Unknown Lua error';
      runtime.dispose();
      return PluginImportResult.failure(error);
    }

    final metadata = runtime.metadata;
    final plugin = PluginEntry(
      id: metadata.id,
      name: metadata.name,
      version: metadata.version,
      author: metadata.author,
      description: metadata.description,
      fileName: fileName,
      source: source,
    );

    final plugins = _state.plugins;
    final existingIndex = plugins.indexWhere((entry) => entry.id == plugin.id);
    final PluginEntry? existing = existingIndex >= 0 ? plugins[existingIndex] : null;
    final bool activate = existing?.enabled ?? true;
    final PluginEntry installed = plugin.copyWith(enabled: activate);

    final IList<PluginEntry> next;
    if (existing != null) {
      next = IList<PluginEntry>([
        for (var i = 0; i < plugins.length; i++)
          if (i == existingIndex) installed else plugins[i],
      ]);
    } else {
      next = plugins.add(installed);
    }

    if (existing != null && existing.enabled) {
      engine.dispatch(PluginHooks.pluginDisabled, {'plugin': existing.toHookInfo()});
      engine.remove(existing.id)?.dispose();
    }
    if (activate) {
      engine.put(runtime);
      _syncEngineOrder(next);
    } else {
      runtime.dispose();
    }

    _setState(_state.copyWith(plugins: next));
    if (activate) {
      engine.dispatch(PluginHooks.pluginEnabled, {'plugin': installed.toHookInfo()});
    }
    await _persist(next);
    return PluginImportResult.success(installed);
  }

  /// Enables or disables the plugin with [id].
  ///
  /// Returns why enabling failed, or `null` on success. On failure the plugin stays disabled and
  /// [PluginEntry.error] holds the reason.
  Future<String?> setEnabled(String id, bool enabled) async {
    await start();
    if (_disposed) return null;
    final plugins = _state.plugins;
    final index = plugins.indexWhere((entry) => entry.id == id);
    if (index < 0) return null;
    final entry = plugins[index];
    if (entry.enabled == enabled) return null;

    if (enabled) {
      final runtime = _createRuntime(entry.id, entry.source);
      if (!runtime.load()) {
        final error = runtime.loadError ?? 'Unknown Lua error';
        runtime.dispose();
        final updated = entry.copyWith(enabled: false, error: error);
        final next = plugins.replace(index, updated);
        _setState(_state.copyWith(plugins: next));
        await _persist(next);
        return error;
      }
      final updated = entry.copyWith(enabled: true, error: null);
      final next = plugins.replace(index, updated);
      engine.put(runtime);
      _syncEngineOrder(next);
      _setState(_state.copyWith(plugins: next));
      engine.dispatch(PluginHooks.pluginEnabled, {'plugin': updated.toHookInfo()});
      await _persist(next);
      return null;
    } else {
      engine.dispatch(PluginHooks.pluginDisabled, {'plugin': entry.toHookInfo()});
      engine.remove(id)?.dispose();
      final updated = entry.copyWith(enabled: false, error: null);
      final next = plugins.replace(index, updated);
      _setState(_state.copyWith(plugins: next));
      await _persist(next);
      return null;
    }
  }

  /// Enables every plugin, or disables every plugin.
  ///
  /// Enabling keeps going when a plugin fails to load: the failing plugins stay disabled with an
  /// error, and a summary of the failures is returned. Returns `null` when all went well.
  Future<String?> setAllEnabled(bool enabled) async {
    await start();
    if (_disposed) return null;
    final plugins = _state.plugins;
    if (plugins.isEmpty) return null;

    if (!enabled) {
      final active = plugins.where((entry) => entry.enabled).toList();
      for (final entry in active) {
        engine.dispatch(PluginHooks.pluginDisabled, {'plugin': entry.toHookInfo()});
      }
      for (final entry in active) {
        engine.remove(entry.id)?.dispose();
      }
      final next = IList<PluginEntry>([
        for (final entry in plugins) entry.copyWith(enabled: false, error: null),
      ]);
      _setState(_state.copyWith(plugins: next));
      await _persist(next);
      return null;
    }

    final updated = <PluginEntry>[];
    final newlyEnabled = <PluginEntry>[];
    var failures = 0;
    String? firstFailure;
    for (final entry in plugins) {
      if (entry.enabled) {
        updated.add(entry);
        continue;
      }
      final runtime = _createRuntime(entry.id, entry.source);
      if (!runtime.load()) {
        final error = runtime.loadError ?? 'Unknown Lua error';
        runtime.dispose();
        failures++;
        firstFailure ??= '${entry.name}: $error';
        updated.add(entry.copyWith(enabled: false, error: error));
        continue;
      }
      final enabledEntry = entry.copyWith(enabled: true, error: null);
      updated.add(enabledEntry);
      newlyEnabled.add(enabledEntry);
      engine.put(runtime);
    }

    final next = IList<PluginEntry>(updated);
    _syncEngineOrder(next);
    _setState(_state.copyWith(plugins: next));
    for (final entry in newlyEnabled) {
      engine.dispatch(PluginHooks.pluginEnabled, {'plugin': entry.toHookInfo()});
    }
    await _persist(next);
    if (failures == 0) return null;
    if (failures == 1) return 'Could not enable 1 plugin: $firstFailure';
    return 'Could not enable $failures plugins (first: $firstFailure)';
  }

  /// Moves the plugin with [id] by [offset] positions (-1 up, +1 down) in the execution order.
  Future<void> movePlugin(String id, int offset) async {
    await start();
    if (_disposed) return;
    final plugins = _state.plugins;
    final index = plugins.indexWhere((entry) => entry.id == id);
    if (index < 0) return;
    final target = index + offset;
    if (target < 0 || target >= plugins.length) return;

    final list = plugins.toList();
    final entry = list.removeAt(index);
    list.insert(target, entry);
    final next = IList<PluginEntry>(list);
    _syncEngineOrder(next);
    _setState(_state.copyWith(plugins: next));
    await _persist(next);
  }

  /// Removes the plugin with [id] from the cache and the engine.
  Future<void> removePlugin(String id) async {
    await start();
    if (_disposed) return;
    final plugins = _state.plugins;
    final index = plugins.indexWhere((entry) => entry.id == id);
    if (index < 0) return;
    final entry = plugins[index];

    if (entry.enabled) {
      engine.dispatch(PluginHooks.pluginDisabled, {'plugin': entry.toHookInfo()});
      engine.remove(id)?.dispose();
    }
    final next = IList<PluginEntry>([
      for (final plugin in plugins)
        if (plugin.id != id) plugin,
    ]);
    _setState(_state.copyWith(plugins: next));
    await _persist(next);
  }

  /// Dispatches [hookName] with [data] to every enabled plugin, in order.
  void dispatch(String hookName, [Map<String, Object?> data = const {}]) {
    engine.dispatch(hookName, data);
  }

  /// Persists the current plugins and disposes every runtime.
  void dispose() {
    _disposed = true;
    engine.dispose();
  }

  LuaPluginRuntime _createRuntime(String fallbackId, String source) {
    final sanitized = sanitizePluginId(fallbackId);
    late final LuaPluginRuntime runtime;
    return runtime = LuaPluginRuntime(
      fallbackId: sanitized.isEmpty ? 'plugin' : sanitized,
      source: source,
      onLog: (message) => onLog?.call(runtime.id, message),
      onError: (context, message) => onError?.call(runtime.id, context, message),
    );
  }

  void _syncEngineOrder(IList<PluginEntry> plugins) {
    engine.setOrder([
      for (final entry in plugins)
        if (entry.enabled) entry.id,
    ]);
  }

  /// Queues a snapshot of [plugins] to be written by the store, in order.
  Future<void> _persist(IList<PluginEntry> plugins) {
    final snapshot = IList<StoredPlugin>([for (final entry in plugins) entry.toStored()]);
    return _pendingPersist = _pendingPersist.then((_) async {
      try {
        await store.saveAll(snapshot);
      } catch (error, stackTrace) {
        _logger.warning('Could not save plugins', error, stackTrace);
      }
    });
  }
}
