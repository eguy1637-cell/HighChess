import 'dart:io';

import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:lichess_mobile/src/model/plugin/plugin_engine.dart';
import 'package:lichess_mobile/src/model/plugin/plugin_manager.dart';
import 'package:lichess_mobile/src/model/plugin/plugin_state.dart';
import 'package:lichess_mobile/src/model/plugin/plugin_store.dart';
import 'package:logging/logging.dart';
import 'package:path/path.dart' as p;
import 'package:path_provider/path_provider.dart';

final _logger = Logger('Plugins');

/// Directory where the Lua plugins are cached, inside the app cache directory.
///
/// Can be overridden in tests.
final pluginDirectoryProvider = FutureProvider<Directory>((Ref ref) async {
  final cacheDirectory = await getApplicationCacheDirectory();
  return Directory(p.join(cacheDirectory.path, kPluginCacheDirectoryName));
}, name: 'PluginDirectoryProvider');

/// Persistence for the Lua plugins. Can be overridden in tests.
final pluginStoreProvider = Provider<PluginStore>((Ref ref) {
  return FilePluginStore(() => ref.read(pluginDirectoryProvider.future));
}, name: 'PluginStoreProvider');

/// Engine that runs the enabled Lua plugins. Can be overridden in tests.
final pluginEngineProvider = Provider<PluginEngine>((Ref ref) {
  final engine = PluginEngine();
  ref.onDispose(engine.dispose);
  return engine;
}, name: 'PluginEngineProvider');

/// State of the Lua plugins, for the UI and the hooks dispatched across the app.
final pluginsControllerProvider = NotifierProvider<PluginsController, PluginsState>(
  PluginsController.new,
  name: 'PluginsControllerProvider',
);

/// Riverpod wrapper around [PluginManager].
///
/// The manager holds the plugin logic; this controller only exposes it to the widget tree and
/// mirrors its state into [state].
class PluginsController() extends Notifier<PluginsState> {
  late PluginManager _manager;

  @override
  PluginsState build() {
    final manager = PluginManager(
      store: ref.watch(pluginStoreProvider),
      engine: ref.watch(pluginEngineProvider),
      onLog: (pluginId, message) => _logger.info('[$pluginId] $message'),
      onError: (pluginId, context, message) => _logger.warning('[$pluginId] $context: $message'),
      onStateChanged: (next) {
        if (ref.mounted) {
          state = next;
        }
      },
    );
    _manager = manager;
    ref.onDispose(manager.dispose);
    return manager.state;
  }

  /// Loads the cached plugins and starts them. Safe to call more than once.
  Future<void> start() => _manager.start();

  /// Imports a plugin from the source of a `.lua` file picked on the device.
  Future<PluginImportResult> importPlugin({required String fileName, required String source}) {
    return _manager.importPlugin(fileName: fileName, source: source);
  }

  /// Enables or disables a plugin.
  ///
  /// Returns an error message if the plugin could not be loaded when enabling it.
  Future<String?> setEnabled(String id, bool enabled) {
    return _manager.setEnabled(id, enabled);
  }

  /// Enables or disables every plugin at once.
  ///
  /// Returns an error message if some plugins could not be loaded when enabling them.
  Future<String?> setAllEnabled(bool enabled) {
    return _manager.setAllEnabled(enabled);
  }

  /// Moves a plugin by [offset] positions in the execution order (negative is up).
  Future<void> movePlugin(String id, int offset) {
    return _manager.movePlugin(id, offset);
  }

  /// Removes a plugin and its cached files.
  Future<void> removePlugin(String id) {
    return _manager.removePlugin(id);
  }

  /// Dispatches a hook to every enabled plugin, in order.
  void dispatch(String hookName, [Map<String, Object?> data = const {}]) {
    _manager.dispatch(hookName, data);
  }
}
