import 'dart:convert';
import 'dart:typed_data';

import 'package:fast_immutable_collections/fast_immutable_collections.dart';
import 'package:file_picker/file_picker.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:lichess_mobile/src/model/plugin/plugin_controller.dart';
import 'package:lichess_mobile/src/model/plugin/plugin_store.dart';
import 'package:lichess_mobile/src/view/settings/plugins_screen.dart';
import 'package:material_ui/material_ui.dart';

import '../../test_provider_scope.dart';

/// A [PlatformFile] backed by in-memory bytes, avoiding the need for a real file path in tests.
final class _FakePlatformFile({
  @override required final String name,
  required final Uint8List fileBytes,
}) extends PlatformFile {
  @override
  Uri get uri => Uri.file(name);

  @override
  Never get xFile => throw UnimplementedError();

  @override
  Future<int> length() async => fileBytes.length;

  @override
  Future<Uint8List> readAsBytes() async => fileBytes;

  @override
  Stream<Uint8List> readAsByteStream() => Stream.value(fileBytes);

  @override
  int? lengthSync() => fileBytes.length;
}

class _MemoryPluginStore([final List<StoredPlugin> initial = const []]) implements PluginStore {
  IList<StoredPlugin> plugins = IList(initial);

  @override
  Future<IList<StoredPlugin>> loadAll() async => plugins;

  @override
  Future<void> saveAll(IList<StoredPlugin> plugins) async {
    this.plugins = plugins;
  }
}

StoredPlugin _stored(String id, {bool enabled = true, String? source}) {
  return StoredPlugin(
    id: id,
    name: 'Plugin $id',
    version: '1.0',
    author: 'Tester',
    description: 'A test plugin',
    fileName: '$id.lua',
    enabled: enabled,
    source:
        source ??
        '''
      lichess.plugin({ id = '$id', name = 'Plugin $id', version = '1.0', author = 'Tester' })
      lichess.hook('app.ready', function() print('$id ready') end)
    ''',
  );
}

Future<Widget> _makeApp(
  WidgetTester tester,
  _MemoryPluginStore store, {
  Future<PlatformFile?> Function()? picker,
}) {
  return makeTestProviderScopeApp(
    tester,
    home: const PluginsScreen(),
    overrides: {
      pluginStoreProvider: pluginStoreProvider.overrideWithValue(store),
      pickPluginFileProvider: pickPluginFileProvider.overrideWithValue(picker ?? () async => null),
    },
  );
}

Finder _tile(String name) => find.widgetWithText(ListTile, name);

void main() {
  testWidgets('shows an empty state with the master switch disabled', (tester) async {
    final store = _MemoryPluginStore();
    await tester.pumpWidget(await _makeApp(tester, store));
    await tester.pumpAndSettle();

    expect(find.text('Plugins'), findsOneWidget);
    expect(find.text('Load plugin from device'), findsOneWidget);
    expect(
      find.text('No plugins installed. Load a .lua file from your device to add one.'),
      findsOneWidget,
    );

    final masterSwitch = tester.widget<Switch>(find.byType(Switch));
    expect(masterSwitch.value, isFalse);
    expect(masterSwitch.onChanged, isNull);
  });

  testWidgets('loads a plugin file picked on the device and persists it', (tester) async {
    final store = _MemoryPluginStore();
    const source = '''
      lichess.plugin({ name = 'Cool Plugin', version = '1.2', author = 'Me', description = 'Nice' })
      lichess.hook('app.ready', function() print('cool') end)
    ''';
    Future<PlatformFile?> picker() => Future.value(
      _FakePlatformFile(name: 'cool.lua', fileBytes: Uint8List.fromList(utf8.encode(source))),
    );
    await tester.pumpWidget(await _makeApp(tester, store, picker: picker));
    await tester.pumpAndSettle();

    await tester.tap(find.text('Load plugin from device'));
    await tester.pumpAndSettle();

    expect(find.text('Cool Plugin'), findsOneWidget);
    expect(find.textContaining('v1.2'), findsOneWidget);
    expect(find.textContaining('cool.lua'), findsOneWidget);
    expect(find.text('Plugin "Cool Plugin" loaded'), findsOneWidget);
    expect(store.plugins.map((plugin) => plugin.id), ['cool_plugin']);
    expect(store.plugins.single.enabled, isTrue);

    final container = ProviderScope.containerOf(tester.element(find.byType(PluginsScreen)));
    expect(container.read(pluginsControllerProvider).allEnabled, isTrue);
  });

  testWidgets('rejects an invalid plugin file and shows the reason', (tester) async {
    final store = _MemoryPluginStore();
    Future<PlatformFile?> picker() => Future.value(
      _FakePlatformFile(
        name: 'broken.lua',
        fileBytes: Uint8List.fromList(utf8.encode("error('bad plugin')")),
      ),
    );
    await tester.pumpWidget(await _makeApp(tester, store, picker: picker));
    await tester.pumpAndSettle();

    await tester.tap(find.text('Load plugin from device'));
    await tester.pumpAndSettle();

    expect(find.textContaining('Could not load plugin:'), findsOneWidget);
    expect(find.textContaining('bad plugin'), findsOneWidget);
    expect(store.plugins, isEmpty);
    expect(
      find.text('No plugins installed. Load a .lua file from your device to add one.'),
      findsOneWidget,
    );
  });

  testWidgets('toggles plugins individually and all at once', (tester) async {
    final store = _MemoryPluginStore([_stored('a'), _stored('b')]);
    await tester.pumpWidget(await _makeApp(tester, store));
    await tester.pumpAndSettle();

    final container = ProviderScope.containerOf(tester.element(find.byType(PluginsScreen)));
    expect(container.read(pluginsControllerProvider).allEnabled, isTrue);
    expect(container.read(pluginEngineProvider).pluginIds, ['a', 'b']);

    // Toggle the first plugin off.
    await tester.tap(find.descendant(of: _tile('Plugin a'), matching: find.byType(Switch)));
    await tester.pumpAndSettle();
    expect(store.plugins.map((plugin) => plugin.enabled), [false, true]);
    expect(container.read(pluginsControllerProvider).allEnabled, isFalse);
    expect(container.read(pluginEngineProvider).pluginIds, ['b']);

    // The master switch enables every plugin again.
    await tester.tap(find.byType(Switch).first);
    await tester.pumpAndSettle();
    expect(store.plugins.map((plugin) => plugin.enabled), [true, true]);
    expect(container.read(pluginsControllerProvider).allEnabled, isTrue);
    expect(container.read(pluginEngineProvider).pluginIds, ['a', 'b']);

    // The master switch disables every plugin.
    await tester.tap(find.byType(Switch).first);
    await tester.pumpAndSettle();
    expect(store.plugins.map((plugin) => plugin.enabled), [false, false]);
    expect(container.read(pluginsControllerProvider).allEnabled, isFalse);
    expect(container.read(pluginEngineProvider).isEmpty, isTrue);
  });

  testWidgets('reorders plugins and runs hooks in the chosen order', (tester) async {
    final store = _MemoryPluginStore([_stored('a'), _stored('b')]);
    await tester.pumpWidget(await _makeApp(tester, store));
    await tester.pumpAndSettle();

    final container = ProviderScope.containerOf(tester.element(find.byType(PluginsScreen)));

    await tester.tap(find.descendant(of: _tile('Plugin a'), matching: find.byTooltip('Move down')));
    await tester.pumpAndSettle();

    expect(store.plugins.map((plugin) => plugin.id), ['b', 'a']);
    expect(container.read(pluginsControllerProvider).plugins.map((plugin) => plugin.id), [
      'b',
      'a',
    ]);
    expect(container.read(pluginEngineProvider).pluginIds, ['b', 'a']);

    // First plugin cannot move up, last cannot move down.
    final upButton = tester.widget<IconButton>(
      find.descendant(
        of: _tile('Plugin b'),
        matching: find.widgetWithIcon(IconButton, Icons.arrow_upward),
      ),
    );
    expect(upButton.onPressed, isNull);
    final downButton = tester.widget<IconButton>(
      find.descendant(
        of: _tile('Plugin a'),
        matching: find.widgetWithIcon(IconButton, Icons.arrow_downward),
      ),
    );
    expect(downButton.onPressed, isNull);

    await tester.tap(find.descendant(of: _tile('Plugin a'), matching: find.byTooltip('Move up')));
    await tester.pumpAndSettle();
    expect(store.plugins.map((plugin) => plugin.id), ['a', 'b']);
  });

  testWidgets('deletes a plugin after confirmation', (tester) async {
    final store = _MemoryPluginStore([_stored('a'), _stored('b')]);
    await tester.pumpWidget(await _makeApp(tester, store));
    await tester.pumpAndSettle();

    await tester.tap(find.descendant(of: _tile('Plugin a'), matching: find.byTooltip('Delete')));
    await tester.pumpAndSettle();

    expect(find.text('Delete plugin "Plugin a"?'), findsOneWidget);
    await tester.tap(find.text('Cancel'));
    await tester.pumpAndSettle();
    expect(store.plugins.map((plugin) => plugin.id), ['a', 'b']);

    await tester.tap(find.descendant(of: _tile('Plugin a'), matching: find.byTooltip('Delete')));
    await tester.pumpAndSettle();
    await tester.tap(find.text('OK'));
    await tester.pumpAndSettle();

    expect(find.text('Plugin a'), findsNothing);
    expect(find.text('Plugin b'), findsOneWidget);
    expect(store.plugins.map((plugin) => plugin.id), ['b']);

    final container = ProviderScope.containerOf(tester.element(find.byType(PluginsScreen)));
    expect(container.read(pluginEngineProvider).pluginIds, ['b']);
  });

  testWidgets('shows the load error of a plugin that failed at startup', (tester) async {
    final store = _MemoryPluginStore([
      _stored('broken', source: "error('load failed')"),
      _stored('ok'),
    ]);
    await tester.pumpWidget(await _makeApp(tester, store));
    await tester.pumpAndSettle();

    expect(find.text('Plugin broken'), findsOneWidget);
    expect(find.textContaining('load failed'), findsOneWidget);

    final brokenSwitch = tester.widget<Switch>(
      find.descendant(of: _tile('Plugin broken'), matching: find.byType(Switch)),
    );
    expect(brokenSwitch.value, isFalse);
    expect(store.plugins.first.enabled, isFalse);

    final container = ProviderScope.containerOf(tester.element(find.byType(PluginsScreen)));
    expect(container.read(pluginsControllerProvider).allEnabled, isFalse);
    expect(container.read(pluginEngineProvider).pluginIds, ['ok']);
  });
}
