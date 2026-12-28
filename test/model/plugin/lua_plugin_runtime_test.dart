import 'package:flutter_test/flutter_test.dart';
import 'package:lichess_mobile/src/model/plugin/lua_plugin_runtime.dart';

void main() {
  group('LuaPluginRuntime', () {
    test('loads a plugin, reads its manifest and dispatches hooks in order', () {
      final logs = <String>[];
      final runtime = LuaPluginRuntime(
        fallbackId: 'fallback',
        source: '''
          print('top-level runs', 1, true)
          lichess.plugin({
            id = 'My Plugin!!',
            name = 'My Plugin',
            version = '1.2.3',
            author = 'Tester',
            description = 'Does things',
            hooks = {
              ['app.ready'] = function(event)
                lichess.log('ready from plugin')
              end,
            },
          })
          lichess.hook('move.played', function(event)
            print(event.san, event.uci, event.isCapture, event.from, event.promotion)
            if event.flag then
              print('flag is', tostring(event.flag))
            end
            for i, v in ipairs(event.list) do
              print(i, v.name)
            end
          end)
          lichess.hook('move.played', function(event)
            print('second handler')
          end)
        ''',
        onLog: logs.add,
      );

      expect(runtime.isLoaded, isFalse);
      expect(runtime.load(), isTrue);
      expect(runtime.isLoaded, isTrue);
      expect(runtime.loadError, isNull);
      expect(runtime.id, 'my_plugin');
      expect(runtime.metadata.name, 'My Plugin');
      expect(runtime.metadata.version, '1.2.3');
      expect(runtime.metadata.author, 'Tester');
      expect(runtime.metadata.description, 'Does things');
      expect(runtime.hooks, containsAll(['app.ready', 'move.played']));
      expect(runtime.hookCount('move.played'), 2);
      expect(logs, ['top-level runs\t1\ttrue']);

      logs.clear();
      expect(runtime.dispatch('app.ready'), isTrue);
      expect(logs, ['ready from plugin']);

      logs.clear();
      expect(
        runtime.dispatch('move.played', {
          'san': 'Nf3',
          'uci': 'g1f3',
          'isCapture': false,
          'from': 'g1',
          'promotion': null,
          'flag': true,
          'list': [
            {'name': 'a'},
            {'name': 'b'},
          ],
        }),
        isTrue,
      );
      expect(logs, [
        'Nf3\tg1f3\tfalse\tg1\tnil',
        'flag is\ttrue',
        '1\ta',
        '2\tb',
        'second handler',
      ]);
      expect(runtime.lastError, isNull);
    });

    test('uses the fallback id when no id is declared', () {
      final runtime = LuaPluginRuntime(
        fallbackId: 'my-file',
        source: "lichess.plugin({ name = 'No Id' })",
      );
      expect(runtime.load(), isTrue);
      expect(runtime.id, 'my-file');
      expect(runtime.metadata.name, 'No Id');
      expect(runtime.metadata.version, '');
      expect(runtime.hooks, isEmpty);
    });

    test('sandboxes dangerous globals', () {
      final runtime = LuaPluginRuntime(
        fallbackId: 'sandbox',
        source: '''
          local missing = {}
          for _, name in ipairs({
            'os', 'io', 'package', 'require', 'dofile', 'loadfile', 'load',
            'collectgarbage', 'debug',
          }) do
            if name ~= 'io' and name ~= 'debug' and name ~= 'package' and name ~= 'require' then
            end
            missing[name] = _G[name] == nil
          end
          lichess.hook('check', function()
            for name, ok in pairs(missing) do
              if not ok then error(name .. ' is not sandboxed') end
            end
            assert(type(print) == 'function')
            assert(type(lichess.log) == 'function')
            assert(type(string.upper) == 'function')
            assert(type(table.insert) == 'function')
            assert(type(math.floor) == 'function')
            assert(os == nil)
          end)
        ''',
      );
      expect(runtime.load(), isTrue);
      expect(runtime.dispatch('check'), isTrue, reason: runtime.lastError);
    });

    test('rejects syntax and runtime errors at load', () {
      final syntax = LuaPluginRuntime(fallbackId: 'syntax', source: 'function (');
      expect(syntax.load(), isFalse);
      expect(syntax.isLoaded, isFalse);
      expect(syntax.loadError, isNotNull);
      expect(syntax.dispatch('app.ready'), isFalse);

      final failing = LuaPluginRuntime(
        fallbackId: 'failing',
        source: '''
          lichess.hook('app.ready', function() end)
          error('boom at load')
        ''',
      );
      expect(failing.load(), isFalse);
      expect(failing.loadError, contains('boom at load'));
      expect(failing.isLoaded, isFalse);
      expect(failing.dispatch('app.ready'), isFalse);
      expect(failing.hooks, isEmpty);
    });

    test('reports handler errors without stopping other handlers', () {
      final errors = <(String, String)>[];
      final logs = <String>[];
      final runtime = LuaPluginRuntime(
        fallbackId: 'errors',
        source: '''
          lichess.hook('test', function() error('first failed') end)
          lichess.hook('test', function() print('still runs') end)
          lichess.hook('other', function() print('not this hook') end)
        ''',
        onLog: logs.add,
        onError: (context, message) => errors.add((context, message)),
      );
      expect(runtime.load(), isTrue);
      expect(runtime.dispatch('test'), isFalse);
      expect(logs, ['still runs']);
      expect(errors, hasLength(1));
      expect(errors.single.$1, 'hook test');
      expect(errors.single.$2, contains('first failed'));
      expect(runtime.lastError, contains('first failed'));

      // The runtime stays usable after a handler failure.
      expect(runtime.dispatch('other'), isTrue);
      expect(logs, ['still runs', 'not this hook']);
    });

    test('validates hook arguments and manifest', () {
      for (final source in [
        'lichess.hook(42, function() end)',
        "lichess.hook('x', 42)",
        "lichess.hook('', function() end)",
        'lichess.plugin(42)',
        'lichess.plugin({ hooks = 42 })',
        'lichess.plugin({ hooks = { [1] = function() end } })',
        "lichess.plugin({ hooks = { ['x'] = 42 } })",
      ]) {
        final runtime = LuaPluginRuntime(fallbackId: 'bad', source: source);
        expect(runtime.load(), isFalse, reason: source);
        expect(runtime.loadError, isNotNull, reason: source);
      }
    });

    test('print handles multiple types and tables', () {
      final logs = <String>[];
      final runtime = LuaPluginRuntime(
        fallbackId: 'print',
        source: '''
          lichess.hook('app.ready', function()
            print()
            print(nil, false, 1.5, 'text')
            print({})
          end)
        ''',
        onLog: logs.add,
      );
      expect(runtime.load(), isTrue);
      expect(runtime.dispatch('app.ready'), isTrue);
      expect(logs[0], '');
      expect(logs[1], 'nil\tfalse\t1.5\ttext');
      expect(logs[2], startsWith('table: '));
    });

    test('metadata field types are validated', () {
      final runtime = LuaPluginRuntime(
        fallbackId: 'types',
        source: 'lichess.plugin({ id = 12, name = false, version = 3 })',
      );
      expect(runtime.load(), isTrue);
      expect(runtime.id, '12');
      expect(runtime.metadata.name, '12');
      expect(runtime.metadata.version, '3');
    });

    test('dispose stops dispatch and load', () {
      final logs = <String>[];
      final runtime = LuaPluginRuntime(
        fallbackId: 'dispose',
        source: '''
          lichess.hook('app.ready', function() print('ran') end)
        ''',
        onLog: logs.add,
      );
      expect(runtime.load(), isTrue);
      runtime.dispose();
      expect(runtime.isLoaded, isFalse);
      expect(runtime.dispatch('app.ready'), isFalse);
      expect(logs, isEmpty);
      expect(runtime.load(), isFalse);
      expect(runtime.loadError, contains('disposed'));
    });
  });
}
