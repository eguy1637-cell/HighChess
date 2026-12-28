import 'package:flutter_test/flutter_test.dart';
import 'package:lichess_mobile/src/model/plugin/lua_plugin_runtime.dart';
import 'package:lichess_mobile/src/model/plugin/plugin_engine.dart';

LuaPluginRuntime _plugin(String id, List<String> logs) {
  final runtime = LuaPluginRuntime(
    fallbackId: id,
    source:
        '''
      lichess.hook('app.ready', function() print('$id') end)
    ''',
    onLog: logs.add,
  );
  expect(runtime.load(), isTrue);
  return runtime;
}

void main() {
  group('PluginEngine', () {
    test('dispatches hooks in insertion order', () {
      final logs = <String>[];
      final engine = PluginEngine();
      engine.put(_plugin('first', logs));
      engine.put(_plugin('second', logs));
      engine.put(_plugin('third', logs));
      expect(engine.pluginIds, ['first', 'second', 'third']);

      engine.dispatch('app.ready');
      expect(logs, ['first', 'second', 'third']);
    });

    test('put replaces a runtime in place', () {
      final logs = <String>[];
      final engine = PluginEngine();
      engine.put(_plugin('a', logs));
      engine.put(_plugin('b', logs));
      final old = _plugin('a', logs);
      old.dispose();
      final replaced = engine.put(old);
      expect(replaced, isNot(same(old)));
      expect(engine.pluginIds, ['a', 'b']);
      engine.dispatch('app.ready');
      expect(logs, ['b']);
    });

    test('remove and clear', () {
      final logs = <String>[];
      final engine = PluginEngine();
      engine.put(_plugin('a', logs));
      final removed = engine.remove('a');
      expect(removed, isNotNull);
      expect(engine.isEmpty, isTrue);
      expect(engine.remove('missing'), isNull);
      engine.dispatch('app.ready');
      expect(logs, isEmpty);
    });

    test('setOrder reorders active runtimes and ignores unknown ids', () {
      final logs = <String>[];
      final engine = PluginEngine();
      engine.put(_plugin('a', logs));
      engine.put(_plugin('b', logs));
      engine.put(_plugin('c', logs));

      engine.setOrder(['c', 'missing', 'a']);
      expect(engine.pluginIds, ['c', 'a', 'b']);
      engine.dispatch('app.ready');
      expect(logs, ['c', 'a', 'b']);
    });

    test('a failing plugin does not prevent the next one from running', () {
      final logs = <String>[];
      final engine = PluginEngine();
      engine.put(
        LuaPluginRuntime(
          fallbackId: 'failing',
          source: "lichess.hook('app.ready', function() error('oops') end)",
        )..load(),
      );
      engine.put(_plugin('ok', logs));
      engine.dispatch('app.ready');
      expect(logs, ['ok']);
    });
  });
}
