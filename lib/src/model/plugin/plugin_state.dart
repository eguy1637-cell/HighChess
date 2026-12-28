import 'package:fast_immutable_collections/fast_immutable_collections.dart';
import 'package:lichess_mobile/src/model/plugin/plugin_store.dart';
import 'package:meta/meta.dart';

const Object _unset = Object();

/// An installed Lua plugin, as shown in the plugins screen.
@immutable
class const PluginEntry({
  /// Stable identifier of the plugin, also the name of its cached `.lua` file.
  required final String id,

  /// Display name from the plugin manifest, or [id] when the manifest has no name.
  required final String name,
  final String version = '',
  final String author = '',
  final String description = '',

  /// Name of the file the plugin was originally loaded from.
  required final String fileName,

  /// Lua source code of the plugin.
  required final String source,

  /// Whether the plugin is loaded and receives hooks.
  final bool enabled = true,

  /// Why the plugin could not be loaded the last time it was enabled, if it failed.
  final String? error,
}) {
  factory fromStored(StoredPlugin stored) => PluginEntry(
    id: stored.id,
    name: stored.name,
    version: stored.version,
    author: stored.author,
    description: stored.description,
    fileName: stored.fileName,
    source: stored.source,
    enabled: stored.enabled,
  );

  PluginEntry copyWith({
    String? id,
    String? name,
    String? version,
    String? author,
    String? description,
    String? fileName,
    String? source,
    bool? enabled,
    Object? error = _unset,
  }) {
    return PluginEntry(
      id: id ?? this.id,
      name: name ?? this.name,
      version: version ?? this.version,
      author: author ?? this.author,
      description: description ?? this.description,
      fileName: fileName ?? this.fileName,
      source: source ?? this.source,
      enabled: enabled ?? this.enabled,
      error: identical(error, _unset) ? this.error : error as String?,
    );
  }

  StoredPlugin toStored() {
    return StoredPlugin(
      id: id,
      name: name,
      version: version,
      author: author,
      description: description,
      fileName: fileName,
      enabled: enabled,
      source: source,
    );
  }

  /// The `plugin` table passed to `plugin.enabled` and `plugin.disabled` hooks.
  Map<String, Object?> toHookInfo() {
    return <String, Object?>{
      'id': id,
      'name': name,
      'version': version,
      'author': author,
      'description': description,
    };
  }
}

/// Immutable state of the Lua plugins.
@immutable
class const PluginsState({
  /// Installed plugins, in execution order.
  final IList<PluginEntry> plugins = const IListConst<PluginEntry>([]),

  /// Whether cached plugins are being read from the store.
  final bool isLoading = false,

  /// Whether cached plugins have been loaded at least once.
  final bool isStarted = false,
}) {
  /// Whether every installed plugin is enabled. `false` when no plugin is installed.
  bool get allEnabled => plugins.isNotEmpty && plugins.every((plugin) => plugin.enabled);

  PluginsState copyWith({IList<PluginEntry>? plugins, bool? isLoading, bool? isStarted}) {
    return PluginsState(
      plugins: plugins ?? this.plugins,
      isLoading: isLoading ?? this.isLoading,
      isStarted: isStarted ?? this.isStarted,
    );
  }
}
