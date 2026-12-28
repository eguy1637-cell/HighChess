import 'dart:convert';
import 'dart:io';

import 'package:fast_immutable_collections/fast_immutable_collections.dart';
import 'package:lichess_mobile/src/model/plugin/plugin_ids.dart';
import 'package:logging/logging.dart';
import 'package:meta/meta.dart';
import 'package:path/path.dart' as p;

final _logger = Logger('PluginStore');

/// Directory name, inside the app cache directory, where Lua plugins are stored.
const String kPluginCacheDirectoryName = 'lua_plugins';

/// Name of the index file that keeps plugin order, enabled state and metadata.
const String kPluginIndexFileName = 'index.json';

const int _kIndexVersion = 1;

/// A plugin as persisted in the plugin cache directory.
@immutable
class const StoredPlugin({
  required final String id,
  required final String name,
  required final String version,
  required final String author,
  required final String description,

  /// Name of the `.lua` file the plugin was originally loaded from.
  required final String fileName,
  required final bool enabled,
  required final String source,
}) {
  Map<String, Object?> toIndexJson() => <String, Object?>{
    'id': id,
    'name': name,
    'version': version,
    'author': author,
    'description': description,
    'fileName': fileName,
    'enabled': enabled,
  };
}

/// Persistence for the Lua plugin cache.
abstract interface class PluginStore() {
  /// Reads every cached plugin, in the saved order.
  Future<IList<StoredPlugin>> loadAll();

  /// Persists [plugins], replacing the whole cache content.
  Future<void> saveAll(IList<StoredPlugin> plugins);
}

/// Stores plugins in the app cache directory: one `<id>.lua` file per plugin and an `index.json`.
///
/// If the index is missing or unreadable, the `.lua` files found in the directory are recovered as
/// enabled plugins, so a partially written cache does not lose the user's plugins.
class FilePluginStore(final Future<Directory> Function() directoryProvider) implements PluginStore {
  @override
  Future<IList<StoredPlugin>> loadAll() async {
    try {
      final Directory dir = await directoryProvider();
      if (!await dir.exists()) return const IListConst([]);

      final File indexFile = File(p.join(dir.path, kPluginIndexFileName));
      if (await indexFile.exists()) {
        final List<StoredPlugin>? indexed = await _loadFromIndex(dir, indexFile);
        if (indexed != null) return IList<StoredPlugin>(indexed);
      }

      return IList<StoredPlugin>(await _recoverFromSources(dir));
    } catch (error, stackTrace) {
      _logger.warning('Could not load cached plugins', error, stackTrace);
      return const IListConst([]);
    }
  }

  Future<List<StoredPlugin>?> _loadFromIndex(Directory dir, File indexFile) async {
    try {
      final Object? parsed = jsonDecode(await indexFile.readAsString());
      final Object? entries = parsed is Map<String, Object?> ? parsed['plugins'] : null;
      if (entries is! List<Object?>) return null;

      final result = <StoredPlugin>[];
      for (final Object? entry in entries) {
        if (entry is! Map<String, Object?>) continue;
        final Object? rawId = entry['id'];
        if (rawId is! String) continue;
        // Reject ids that could escape the plugin directory.
        final id = sanitizePluginId(rawId);
        if (id.isEmpty || id != rawId) continue;

        final File sourceFile = File(p.join(dir.path, '$id.lua'));
        if (!await sourceFile.exists()) continue;
        final source = await sourceFile.readAsString();
        final stored = _storedPluginFromIndex(entry, id: id, source: source);
        if (stored != null) result.add(stored);
      }
      return result;
    } catch (error, stackTrace) {
      _logger.warning('Could not read plugin index, recovering from sources', error, stackTrace);
      return null;
    }
  }

  StoredPlugin? _storedPluginFromIndex(
    Map<String, Object?> json, {
    required String id,
    required String source,
  }) {
    String stringOr(Object? value, String fallback) =>
        value is String && value.trim().isNotEmpty ? value : fallback;
    String stringOrEmpty(Object? value) => value is String ? value : '';
    bool boolOr(Object? value, bool fallback) => value is bool ? value : fallback;

    return StoredPlugin(
      id: id,
      name: stringOr(json['name'], id),
      version: stringOrEmpty(json['version']),
      author: stringOrEmpty(json['author']),
      description: stringOrEmpty(json['description']),
      fileName: stringOr(json['fileName'], '$id.lua'),
      enabled: boolOr(json['enabled'], true),
      source: source,
    );
  }

  Future<List<StoredPlugin>> _recoverFromSources(Directory dir) async {
    final files = await dir
        .list()
        .where((entity) => entity is File && entity.path.toLowerCase().endsWith('.lua'))
        .cast<File>()
        .toList();
    files.sort((a, b) => a.path.compareTo(b.path));

    final result = <StoredPlugin>[];
    for (final File file in files) {
      try {
        final name = p.basename(file.path);
        final id = sanitizePluginId(name.substring(0, name.length - 4));
        if (id.isEmpty) continue;
        result.add(
          StoredPlugin(
            id: id,
            name: id,
            version: '',
            author: '',
            description: '',
            fileName: name,
            enabled: true,
            source: await file.readAsString(),
          ),
        );
      } catch (error, stackTrace) {
        _logger.warning('Could not recover plugin source ${file.path}', error, stackTrace);
      }
    }
    return result;
  }

  @override
  Future<void> saveAll(IList<StoredPlugin> plugins) async {
    final Directory dir = await directoryProvider();
    await dir.create(recursive: true);

    final ids = <String>{};
    for (final StoredPlugin plugin in plugins) {
      ids.add(plugin.id);
      final File sourceFile = File(p.join(dir.path, '${plugin.id}.lua'));
      await sourceFile.writeAsString(plugin.source, flush: true);
    }

    // Remove sources of plugins that were deleted.
    await for (final entity in dir.list()) {
      if (entity is! File) continue;
      final name = p.basename(entity.path);
      if (!name.toLowerCase().endsWith('.lua')) continue;
      final id = name.substring(0, name.length - 4);
      if (ids.contains(id)) continue;
      try {
        await entity.delete();
      } catch (error, stackTrace) {
        _logger.warning('Could not delete removed plugin source ${entity.path}', error, stackTrace);
      }
    }

    final File indexFile = File(p.join(dir.path, kPluginIndexFileName));
    await indexFile.writeAsString(
      jsonEncode(<String, Object?>{
        'version': _kIndexVersion,
        'plugins': [for (final StoredPlugin plugin in plugins) plugin.toIndexJson()],
      }),
      flush: true,
    );
  }
}
