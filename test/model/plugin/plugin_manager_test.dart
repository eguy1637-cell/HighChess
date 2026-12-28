import 'package:fast_immutable_collections/fast_immutable_collections.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:lichess_mobile/src/model/plugin/plugin_engine.dart';
import 'package:lichess_mobile/src/model/plugin/plugin_hooks.dart';
import 'package:lichess_mobile/src/model/plugin/plugin_manager.dart';
import 'package:lichess_mobile/src/model/plugin/plugin_state.dart';
import 'package:lichess_mobile/src/model/plugin/plugin_store.dart';

class MemoryPluginStore([List<StoredPlugin> initial = const []]) implements PluginStore {
  IList<StoredPlugin> plugins = IList<StoredPlugin>(initial);
  int saveCount = 0;

  @override
  Future<IList<StoredPlugin>> loadAll() async => plugins;

  @override
  Future<void> saveAll(IList<StoredPlugin> plugins) async {
    this.plugins = plugins;
    saveCount++;
  }
}

StoredPlugin stored(String id, String source, {bool enabled = true, String? name}) {
  return StoredPlugin(
    id: id,
    name: name ?? id,
    version: '',
    author: '',
    description: '',
    fileName: '$id.lua',
    enabled: enabled,
    source: source,
  );
}

String hookSource(String name) {
  return '''
    lichess.plugin({ id = '$name', name = 'Plugin $name' })
    lichess.hook('app.ready', function(e)
      print('$name:ready', e.value)
    end)
    lichess.hook('move.played', function(e)
      print('$name:move', e.san)
    end)
  ''';
}

PluginManager makeManager(
  MemoryPluginStore store, {
  List<String>? logs,
  List<String>? errors,
  List<PluginsState>? states,
}) {
  return PluginManager(
    store: store,
    engine: PluginEngine(),
    onLog: (id, message) {
      logs?.add('$id:$message');
    },
    onError: (id, context, message) {
      errors?.add('$id:$context:$message');
    },
    onStateChanged: states?.add,
  );
}

void main() {
  group('PluginManager.start', () {
    test('loads stored plugins in order, runs only enabled ones, then fires hooks', () async {
      final logs = <String>[];
      final store = MemoryPluginStore([
        stored('first', hookSource('first')),
        stored('off', '''
            print('off top-level ran')
            lichess.plugin({ id = 'off' })
          ''', enabled: false),
        stored('third', hookSource('third')),
      ]);
      final manager = makeManager(store, logs: logs);

      expect(manager.state.isStarted, isFalse);
      await manager.start();
      expect(manager.state.isStarted, isTrue);
      expect(manager.state.isLoading, isFalse);
      expect(manager.state.plugins.map((p) => p.id), ['first', 'off', 'third']);
      expect(manager.state.plugins.map((p) => p.enabled), [true, false, true]);
      expect(manager.state.allEnabled, isFalse);
      // The stored names were refreshed from the manifests.
      expect(store.saveCount, 1);
      expect(store.plugins.map((p) => p.name), ['Plugin first', 'off', 'Plugin third']);

      // Both enabled plugins got app.ready in order. The disabled plugin never ran.
      expect(logs, ['first:first:ready\tnil', 'third:third:ready\tnil']);

      logs.clear();
      manager.dispatch(PluginHooks.movePlayed, {'san': 'e4'});
      expect(logs, ['first:first:move\te4', 'third:third:move\te4']);

      // Calling start again is a no-op.
      await manager.start();
      expect(logs, ['first:first:move\te4', 'third:third:move\te4']);
    });

    test('disables and persists plugins that fail to load', () async {
      final store = MemoryPluginStore([
        stored('good', hookSource('good')),
        stored('broken', "licreash.plugin({ id = 'broken' })"),
      ]);
      final manager = makeManager(store);
      await manager.start();

      expect(manager.state.plugins.map((p) => p.id), ['good', 'broken']);
      expect(manager.state.plugins[1].enabled, isFalse);
      expect(manager.state.plugins[1].error, contains('nil'));
      expect(store.saveCount, 1);
      expect(store.plugins[1].enabled, isFalse);
    });

    test('enabled plugins define hooks with their manifest id', () async {
      final logs = <String>[];
      final store = MemoryPluginStore([
        stored('from_file_name', '''
            lichess.plugin({ id = 'from_manifest', name = 'Manifest' })
            lichess.hook('app.ready', function() print('hi') end)
          '''),
      ]);
      final manager = makeManager(store, logs: logs);
      await manager.start();
      expect(manager.state.plugins.single.id, 'from_manifest');
      expect(manager.state.plugins.single.name, 'Manifest');
      expect(manager.state.plugins.single.enabled, isTrue);
      expect(store.saveCount, 1);
      expect(store.plugins.single.id, 'from_manifest');
      expect(logs, ['from_manifest:hi']);
    });
  });

  group('PluginManager.importPlugin', () {
    test('rejects invalid sources without touching installed plugins', () async {
      final store = MemoryPluginStore([stored('existing', hookSource('existing'))]);
      final manager = makeManager(store);
      await manager.start();

      final empty = await manager.importPlugin(fileName: 'e.lua', source: '  ');
      expect(empty.isSuccess, isFalse);
      expect(empty.error, contains('empty'));

      final syntax = await manager.importPlugin(fileName: 'bad.lua', source: 'function (');
      expect(syntax.isSuccess, isFalse);
      expect(syntax.error, isNotNull);

      final runtimeError = await manager.importPlugin(
        fileName: 'boom.lua',
        source: "error('nope')",
      );
      expect(runtimeError.isSuccess, isFalse);
      expect(runtimeError.error, contains('nope'));

      expect(manager.state.plugins.map((p) => p.id), ['existing']);
      expect(store.plugins.map((p) => p.id), ['existing']);
    });

    test('appends a new plugin, enables it and persists it', () async {
      final logs = <String>[];
      final store = MemoryPluginStore([stored('a', hookSource('a'))]);
      final manager = makeManager(store, logs: logs);
      await manager.start();
      logs.clear();

      final result = await manager.importPlugin(
        fileName: 'Cool Plugin.lua',
        source: '''
          print('imported top-level')
          lichess.plugin({ name = 'Cool', version = '1.0', author = 'Me', description = 'Desc' })
          lichess.hook('app.ready', function() print('cool ready') end)
        ''',
      );
      expect(result.isSuccess, isTrue);
      expect(result.plugin?.id, 'cool_plugin');
      expect(result.plugin?.name, 'Cool');
      expect(result.plugin?.version, '1.0');
      expect(result.plugin?.author, 'Me');
      expect(result.plugin?.description, 'Desc');
      expect(result.plugin?.fileName, 'Cool Plugin.lua');
      expect(manager.state.plugins.map((p) => p.id), ['a', 'cool_plugin']);
      expect(manager.state.plugins.last.enabled, isTrue);
      expect(manager.state.allEnabled, isTrue);
      expect(store.plugins.map((p) => p.id), ['a', 'cool_plugin']);
      expect(store.plugins.last.source, contains('Cool'));

      logs.clear();
      manager.dispatch(PluginHooks.appReady);
      expect(logs, ['a:a:ready\tnil', 'cool_plugin:cool ready']);
    });

    test('replaces a plugin by id, keeping its position and enabled state', () async {
      final logs = <String>[];
      final store = MemoryPluginStore([
        stored('first', hookSource('first')),
        stored('second', hookSource('second'), enabled: false),
      ]);
      final manager = makeManager(store, logs: logs);
      await manager.start();
      logs.clear();

      final replaced = await manager.importPlugin(
        fileName: 'other_file.lua',
        source: '''
          lichess.plugin({ id = 'second', name = 'Second v2', version = '2' })
          lichess.hook('app.ready', function() print('second v2 ready') end)
        ''',
      );
      expect(replaced.isSuccess, isTrue);
      expect(replaced.plugin?.id, 'second');
      expect(manager.state.plugins.map((p) => p.id), ['first', 'second']);
      expect(manager.state.plugins[1].name, 'Second v2');
      expect(manager.state.plugins[1].version, '2');
      expect(manager.state.plugins[1].enabled, isFalse);
      logs.clear();
      manager.dispatch(PluginHooks.appReady);
      expect(logs, ['first:first:ready\tnil']);

      // Replacing an enabled plugin keeps it enabled and active.
      final replacedFirst = await manager.importPlugin(
        fileName: 'first.lua',
        source: '''
          lichess.plugin({ id = 'first', name = 'First v2' })
          lichess.hook('app.ready', function() print('first v2 ready') end)
        ''',
      );
      expect(replacedFirst.isSuccess, isTrue);
      expect(manager.state.plugins.first.enabled, isTrue);
      expect(manager.state.plugins.first.name, 'First v2');
      logs.clear();
      manager.dispatch(PluginHooks.appReady);
      expect(logs, ['first:first v2 ready']);
    });
  });

  group('PluginManager.setEnabled', () {
    test('enables, disables, and keeps order for an intermediate plugin', () async {
      final logs = <String>[];
      final store = MemoryPluginStore([
        stored('a', hookSource('a')),
        stored('b', hookSource('b'), enabled: false),
        stored('c', hookSource('c')),
      ]);
      final manager = makeManager(store, logs: logs);
      await manager.start();
      logs.clear();

      final error = await manager.setEnabled('b', true);
      expect(error, isNull);
      expect(manager.state.plugins.map((p) => p.enabled), [true, true, true]);
      expect(manager.state.allEnabled, isTrue);
      expect(store.plugins.map((p) => p.enabled), [true, true, true]);
      logs.clear();
      manager.dispatch(PluginHooks.movePlayed, {'san': 'Nf3'});
      expect(logs, ['a:a:move\tNf3', 'b:b:move\tNf3', 'c:c:move\tNf3']);

      await manager.setEnabled('b', false);
      expect(manager.state.plugins[1].enabled, isFalse);
      expect(store.plugins[1].enabled, isFalse);
      logs.clear();
      manager.dispatch(PluginHooks.movePlayed, {'san': 'Bb5'});
      expect(logs, ['a:a:move\tBb5', 'c:c:move\tBb5']);
    });

    test('keeps a plugin disabled with an error when enabling it fails', () async {
      final store = MemoryPluginStore([
        stored(
          'bad',
          "lichess.hook('app.ready', function() error('late') end) error('now')",
          enabled: false,
        ),
      ]);
      final manager = makeManager(store);
      await manager.start();

      final error = await manager.setEnabled('bad', true);
      expect(error, contains('now'));
      expect(manager.state.plugins.single.enabled, isFalse);
      expect(manager.state.plugins.single.error, contains('now'));
      expect(store.plugins.single.enabled, isFalse);
    });

    test('returns null for unknown ids or unchanged states', () async {
      final store = MemoryPluginStore([stored('a', hookSource('a'))]);
      final manager = makeManager(store);
      await manager.start();
      final saveCount = store.saveCount;
      expect(await manager.setEnabled('missing', false), isNull);
      expect(await manager.setEnabled('a', true), isNull);
      expect(store.saveCount, saveCount);
    });
  });

  group('PluginManager.setAllEnabled', () {
    test('enables all and reports failures while keeping failed plugins disabled', () async {
      final logs = <String>[];
      final store = MemoryPluginStore([
        stored('a', hookSource('a'), enabled: false),
        stored('bad', "error('broken')", enabled: false),
        stored('c', hookSource('c'), enabled: false),
      ]);
      final manager = makeManager(store, logs: logs);
      await manager.start();
      expect(manager.state.allEnabled, isFalse);

      final error = await manager.setAllEnabled(true);
      expect(error, contains('1 plugin'));
      expect(error, contains('bad'));
      expect(manager.state.plugins.map((p) => p.enabled), [true, false, true]);
      expect(manager.state.plugins[1].error, contains('broken'));
      expect(manager.state.allEnabled, isFalse);
      expect(store.plugins.map((p) => p.enabled), [true, false, true]);

      logs.clear();
      manager.dispatch(PluginHooks.appReady, {'value': 1});
      expect(logs, ['a:a:ready\t1', 'c:c:ready\t1']);

      expect(await manager.setAllEnabled(true), contains('1 plugin'));
    });

    test('disables all plugins and fires plugin.disabled', () async {
      final logs = <String>[];
      final store = MemoryPluginStore([stored('a', hookSource('a')), stored('b', hookSource('b'))]);
      final manager = makeManager(store, logs: logs);
      await manager.start();
      expect(manager.state.allEnabled, isTrue);

      expect(await manager.setAllEnabled(false), isNull);
      expect(manager.state.plugins.map((p) => p.enabled), [false, false]);
      expect(manager.state.allEnabled, isFalse);
      expect(store.plugins.map((p) => p.enabled), [false, false]);
      logs.clear();
      manager.dispatch(PluginHooks.appReady);
      expect(logs, isEmpty);
    });

    test('does nothing when there are no plugins', () async {
      final store = MemoryPluginStore();
      final manager = makeManager(store);
      await manager.start();
      expect(await manager.setAllEnabled(true), isNull);
      expect(store.saveCount, 0);
    });
  });

  group('PluginManager.movePlugin and removePlugin', () {
    test('moves plugins in the state, store and engine order', () async {
      final logs = <String>[];
      final store = MemoryPluginStore([
        stored('a', hookSource('a')),
        stored('b', hookSource('b'), enabled: false),
        stored('c', hookSource('c')),
      ]);
      final manager = makeManager(store, logs: logs);
      await manager.start();

      await manager.movePlugin('c', -1);
      expect(manager.state.plugins.map((p) => p.id), ['a', 'c', 'b']);
      expect(store.plugins.map((p) => p.id), ['a', 'c', 'b']);

      await manager.movePlugin('b', -2);
      expect(manager.state.plugins.map((p) => p.id), ['b', 'a', 'c']);
      await manager.setEnabled('b', true);
      logs.clear();
      manager.dispatch(PluginHooks.movePlayed, {'san': 'e4'});
      expect(logs, ['b:b:move\te4', 'a:a:move\te4', 'c:c:move\te4']);

      // Out-of-range moves are ignored.
      await manager.movePlugin('b', -1);
      await manager.movePlugin('c', 1);
      await manager.movePlugin('missing', 1);
      expect(manager.state.plugins.map((p) => p.id), ['b', 'a', 'c']);
    });

    test('removes a plugin from the engine and the store', () async {
      final logs = <String>[];
      final store = MemoryPluginStore([stored('a', hookSource('a')), stored('b', hookSource('b'))]);
      final manager = makeManager(store, logs: logs);
      await manager.start();

      await manager.removePlugin('a');
      expect(manager.state.plugins.map((p) => p.id), ['b']);
      expect(store.plugins.map((p) => p.id), ['b']);
      logs.clear();
      manager.dispatch(PluginHooks.appReady);
      expect(logs, ['b:b:ready\tnil']);

      await manager.removePlugin('missing');
      await manager.removePlugin('b');
      expect(manager.state.plugins, isEmpty);
      expect(store.plugins, isEmpty);
      expect(manager.state.allEnabled, isFalse);
    });
  });

  test('logs plugin output and hook errors without stopping other plugins', () async {
    final logs = <String>[];
    final errors = <String>[];
    final store = MemoryPluginStore([
      stored('noisy', '''
          lichess.hook('app.ready', function() error('kaboom') end)
        '''),
      stored('quiet', hookSource('quiet')),
    ]);
    final manager = makeManager(store, logs: logs, errors: errors);
    await manager.start();
    expect(errors, hasLength(1));
    expect(errors.single, startsWith('noisy:hook app.ready:'));
    expect(errors.single, contains('kaboom'));
    expect(logs.any((line) => line.startsWith('quiet:quiet:ready')), isTrue);
  });

  test('notifies state listeners in order', () async {
    final states = <PluginsState>[];
    final store = MemoryPluginStore([stored('a', hookSource('a'), enabled: false)]);
    final manager = makeManager(store, states: states);
    await manager.start();
    expect(states.map((s) => s.isLoading), [true, false]);
    expect(states.last.isStarted, isTrue);

    await manager.setEnabled('a', true);
    expect(states.last.plugins.single.enabled, isTrue);
    expect(manager.state, same(states.last));
  });
}
