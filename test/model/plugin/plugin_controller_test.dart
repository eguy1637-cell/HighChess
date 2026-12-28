import 'package:fast_immutable_collections/fast_immutable_collections.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:lichess_mobile/src/model/plugin/plugin_controller.dart';
import 'package:lichess_mobile/src/model/plugin/plugin_hooks.dart';
import 'package:lichess_mobile/src/model/plugin/plugin_store.dart';

class _MemoryPluginStore([final List<StoredPlugin> initial = const []]) implements PluginStore {
  IList<StoredPlugin> plugins = IList(initial);

  @override
  Future<IList<StoredPlugin>> loadAll() async => plugins;

  @override
  Future<void> saveAll(IList<StoredPlugin> plugins) async {
    this.plugins = plugins;
  }
}

StoredPlugin _stored(String id, {bool enabled = true}) {
  return StoredPlugin(
    id: id,
    name: 'Plugin $id',
    version: '1.0',
    author: 'Tester',
    description: 'Test plugin',
    fileName: '$id.lua',
    enabled: enabled,
    source:
        '''
      lichess.plugin({ id = '$id', name = 'Plugin $id' })
      lichess.hook('app.ready', function(event) print('$id ready') end)
      lichess.hook('move.played', function(event) print('$id', event.san) end)
    ''',
  );
}

void main() {
  test('controller loads plugins, mirrors state and dispatches hooks', () async {
    final store = _MemoryPluginStore([_stored('first'), _stored('second', enabled: false)]);
    final container = ProviderContainer(overrides: [pluginStoreProvider.overrideWithValue(store)]);
    addTearDown(container.dispose);

    final controller = container.read(pluginsControllerProvider.notifier);
    expect(container.read(pluginsControllerProvider).isStarted, isFalse);

    await controller.start();
    await controller.start();

    final state = container.read(pluginsControllerProvider);
    expect(state.isStarted, isTrue);
    expect(state.isLoading, isFalse);
    expect(state.plugins.map((plugin) => plugin.id), ['first', 'second']);
    expect(state.plugins.map((plugin) => plugin.enabled), [true, false]);
    expect(state.allEnabled, isFalse);
    expect(container.read(pluginEngineProvider).pluginIds, ['first']);

    await controller.setEnabled('second', true);
    expect(container.read(pluginsControllerProvider).allEnabled, isTrue);
    expect(container.read(pluginEngineProvider).pluginIds, ['first', 'second']);

    await controller.movePlugin('second', -1);
    expect(container.read(pluginEngineProvider).pluginIds, ['second', 'first']);

    await controller.setAllEnabled(false);
    expect(container.read(pluginsControllerProvider).plugins.every((p) => !p.enabled), isTrue);
    expect(container.read(pluginEngineProvider).isEmpty, isTrue);

    controller.dispatch(PluginHooks.movePlayed, {'san': 'e4'});
    expect(container.read(pluginsControllerProvider).plugins, hasLength(2));
  });

  test('controller imports and removes plugins through the store', () async {
    final store = _MemoryPluginStore([_stored('existing')]);
    final container = ProviderContainer(overrides: [pluginStoreProvider.overrideWithValue(store)]);
    addTearDown(container.dispose);
    final controller = container.read(pluginsControllerProvider.notifier);
    await controller.start();

    final invalid = await controller.importPlugin(fileName: 'bad.lua', source: 'function (');
    expect(invalid.isSuccess, isFalse);
    expect(invalid.error, isNotNull);

    final imported = await controller.importPlugin(
      fileName: 'New Plugin.lua',
      source: '''
        lichess.plugin({ name = 'New', version = '2.0' })
        lichess.hook('app.ready', function() print('new') end)
      ''',
    );
    expect(imported.isSuccess, isTrue);
    expect(imported.plugin?.id, 'new_plugin');
    expect(container.read(pluginsControllerProvider).plugins.map((plugin) => plugin.id), [
      'existing',
      'new_plugin',
    ]);
    expect(store.plugins.map((plugin) => plugin.id), ['existing', 'new_plugin']);
    expect(container.read(pluginEngineProvider).pluginIds, ['existing', 'new_plugin']);

    await controller.removePlugin('existing');
    expect(container.read(pluginsControllerProvider).plugins.map((plugin) => plugin.id), [
      'new_plugin',
    ]);
    expect(store.plugins.map((plugin) => plugin.id), ['new_plugin']);
    expect(container.read(pluginEngineProvider).pluginIds, ['new_plugin']);
  });

  test('controller keeps a plugin disabled with an error when loading fails', () async {
    final store = _MemoryPluginStore([
      const StoredPlugin(
        id: 'broken',
        name: 'Broken',
        version: '',
        author: '',
        description: '',
        fileName: 'broken.lua',
        enabled: false,
        source: "error('boom')",
      ),
    ]);
    final container = ProviderContainer(overrides: [pluginStoreProvider.overrideWithValue(store)]);
    addTearDown(container.dispose);
    final controller = container.read(pluginsControllerProvider.notifier);
    await controller.start();

    final error = await controller.setEnabled('broken', true);
    expect(error, contains('boom'));
    final entry = container.read(pluginsControllerProvider).plugins.single;
    expect(entry.enabled, isFalse);
    expect(entry.error, contains('boom'));
    expect(store.plugins.single.enabled, isFalse);
  });
}
