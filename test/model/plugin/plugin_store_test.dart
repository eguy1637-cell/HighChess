import 'dart:convert';
import 'dart:io';

import 'package:fast_immutable_collections/fast_immutable_collections.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:lichess_mobile/src/model/plugin/plugin_ids.dart';
import 'package:lichess_mobile/src/model/plugin/plugin_store.dart';
import 'package:path/path.dart' as p;

void main() {
  group('plugin ids', () {
    test('sanitizePluginId', () {
      expect(sanitizePluginId('My Plugin!!'), 'my_plugin');
      expect(sanitizePluginId('  --Hello__World-- '), 'hello__world');
      expect(sanitizePluginId('--hello-world--'), 'hello-world');
      expect(sanitizePluginId('...'), '');
      expect(sanitizePluginId('a' * 80), hasLength(64));
    });

    test('pluginIdFromFileName', () {
      expect(pluginIdFromFileName('Cool Plugin.LUA'), 'cool_plugin');
      expect(pluginIdFromFileName('/some/dir/move-helper.lua'), 'move-helper');
      expect(pluginIdFromFileName(r'C:\dir\move-helper.lua'), 'move-helper');
      expect(pluginIdFromFileName('.lua'), 'plugin');
      expect(pluginIdFromFileName('!!!.lua'), 'plugin');
    });
  });

  group('FilePluginStore', () {
    late Directory temp;

    setUp(() async {
      temp = await Directory.systemTemp.createTemp('plugin_store_test');
    });

    tearDown(() async {
      if (await temp.exists()) await temp.delete(recursive: true);
    });

    test('loadAll returns empty when the directory does not exist', () async {
      final store = FilePluginStore(() async => Directory(p.join(temp.path, 'missing')));
      expect(await store.loadAll(), isEmpty);
    });

    test('saves, loads and keeps order and enabled state', () async {
      final store = FilePluginStore(() async => Directory(p.join(temp.path, 'lua_plugins')));
      const plugins = [
        StoredPlugin(
          id: 'z_plugin',
          name: 'Z Plugin',
          version: '1.0',
          author: 'A',
          description: 'First',
          fileName: 'Z Plugin.lua',
          enabled: true,
          source: "print('z')",
        ),
        StoredPlugin(
          id: 'a_plugin',
          name: 'A Plugin',
          version: '',
          author: '',
          description: '',
          fileName: 'a.lua',
          enabled: false,
          source: "print('a')",
        ),
      ];
      await store.saveAll(const IListConst(plugins));

      final loaded = await store.loadAll();
      expect(loaded.map((plugin) => plugin.id), ['z_plugin', 'a_plugin']);
      expect(loaded[0].name, 'Z Plugin');
      expect(loaded[0].version, '1.0');
      expect(loaded[0].author, 'A');
      expect(loaded[0].description, 'First');
      expect(loaded[0].fileName, 'Z Plugin.lua');
      expect(loaded[0].enabled, isTrue);
      expect(loaded[0].source, "print('z')");
      expect(loaded[1].enabled, isFalse);
      expect(loaded[1].source, "print('a')");
    });

    test('saveAll removes sources of deleted plugins', () async {
      final dir = Directory(p.join(temp.path, 'lua_plugins'));
      final store = FilePluginStore(() async => dir);
      await store.saveAll(
        const IListConst([
          StoredPlugin(
            id: 'one',
            name: 'One',
            version: '',
            author: '',
            description: '',
            fileName: 'one.lua',
            enabled: true,
            source: 'a',
          ),
          StoredPlugin(
            id: 'two',
            name: 'Two',
            version: '',
            author: '',
            description: '',
            fileName: 'two.lua',
            enabled: true,
            source: 'b',
          ),
        ]),
      );
      await store.saveAll(
        const IListConst([
          StoredPlugin(
            id: 'two',
            name: 'Two',
            version: '',
            author: '',
            description: '',
            fileName: 'two.lua',
            enabled: true,
            source: 'updated',
          ),
        ]),
      );
      expect(await File(p.join(dir.path, 'one.lua')).exists(), isFalse);
      expect(await File(p.join(dir.path, 'two.lua')).readAsString(), 'updated');
      final loaded = await store.loadAll();
      expect(loaded.map((plugin) => plugin.id), ['two']);
      expect(loaded.single.source, 'updated');
    });

    test('recovers plugins from sources when the index is broken', () async {
      final dir = Directory(p.join(temp.path, 'lua_plugins'));
      final store = FilePluginStore(() async => dir);
      await dir.create(recursive: true);
      await File(p.join(dir.path, 'alpha.lua')).writeAsString("print('alpha')");
      await File(p.join(dir.path, 'beta.lua')).writeAsString("print('beta')");
      await File(p.join(dir.path, 'notes.txt')).writeAsString('ignored');
      await File(p.join(dir.path, kPluginIndexFileName)).writeAsString('{not json');

      final loaded = await store.loadAll();
      expect(loaded.map((plugin) => plugin.id), ['alpha', 'beta']);
      expect(loaded.every((plugin) => plugin.enabled), isTrue);
      expect(loaded.first.source, "print('alpha')");
    });

    test('skips unsafe and missing entries in the index', () async {
      final dir = Directory(p.join(temp.path, 'lua_plugins'));
      final store = FilePluginStore(() async => dir);
      await dir.create(recursive: true);
      await File(p.join(dir.path, 'safe.lua')).writeAsString('safe source');
      await File(p.join(dir.path, kPluginIndexFileName)).writeAsString(
        jsonEncode({
          'version': 1,
          'plugins': [
            {'id': '../escape', 'enabled': true},
            {'id': 'missing', 'enabled': true},
            {'id': 'safe', 'name': '', 'version': 4, 'enabled': 'yes'},
            'not a map',
          ],
        }),
      );

      final loaded = await store.loadAll();
      expect(loaded.map((plugin) => plugin.id), ['safe']);
      expect(loaded.single.name, 'safe');
      expect(loaded.single.version, '');
      expect(loaded.single.enabled, isTrue);
      expect(loaded.single.source, 'safe source');
    });
  });
}
