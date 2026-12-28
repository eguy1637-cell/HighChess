import 'dart:async';
import 'dart:convert';

import 'package:file_picker/file_picker.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:lichess_mobile/src/model/plugin/plugin_controller.dart';
import 'package:lichess_mobile/src/model/plugin/plugin_state.dart';
import 'package:lichess_mobile/src/styles/styles.dart';
import 'package:lichess_mobile/src/utils/navigation.dart';
import 'package:lichess_mobile/src/widgets/adaptive_action_sheet.dart';
import 'package:lichess_mobile/src/widgets/feedback.dart';
import 'package:lichess_mobile/src/widgets/list.dart';
import 'package:lichess_mobile/src/widgets/platform.dart';
import 'package:material_ui/material_ui.dart';

/// A provider for picking Lua plugin files. Can be overridden in tests.
final pickPluginFileProvider = Provider<Future<PlatformFile?> Function()>((ref) {
  return () => FilePicker.pickFile(type: .custom, allowedExtensions: ['lua']);
}, name: 'PickPluginFileProvider');

class const PluginsScreen({super.key}) extends ConsumerStatefulWidget {
  static Route<dynamic> buildRoute() {
    return buildScreenRoute(screen: const PluginsScreen());
  }

  @override
  ConsumerState<PluginsScreen> createState() => _PluginsScreenState();
}

class _PluginsScreenState() extends ConsumerState<PluginsScreen> {
  @override
  void initState() {
    super.initState();
    unawaited(ref.read(pluginsControllerProvider.notifier).start());
  }

  @override
  Widget build(BuildContext context) {
    final pluginsState = ref.watch(pluginsControllerProvider);
    final plugins = pluginsState.plugins;
    final controller = ref.read(pluginsControllerProvider.notifier);

    return PlatformScaffold(
      appBar: const PlatformAppBar(title: Text('Plugins')),
      body: SafeArea(
        child: ListView(
          children: [
            Padding(
              padding: const EdgeInsets.all(16.0),
              child: Row(
                children: [
                  Expanded(
                    child: FilledButton.icon(
                      onPressed: () => unawaited(_loadPlugin()),
                      icon: const Icon(Icons.upload_file),
                      label: const Text('Load plugin from device'),
                    ),
                  ),
                  const SizedBox(width: 12.0),
                  Tooltip(
                    message: 'Enable all plugins',
                    child: Switch.adaptive(
                      value: pluginsState.allEnabled,
                      onChanged: plugins.isEmpty || pluginsState.isLoading
                          ? null
                          : (enabled) => unawaited(_setAllEnabled(enabled)),
                    ),
                  ),
                ],
              ),
            ),
            if (pluginsState.isLoading)
              ListSection.loading(itemsNumber: 2)
            else if (plugins.isEmpty)
              Padding(
                padding: Styles.bodySectionPadding,
                child: Text(
                  'No plugins installed. Load a .lua file from your device to add one.',
                  textAlign: TextAlign.center,
                  style: TextTheme.of(context).bodyMedium,
                ),
              )
            else
              ListSection(
                hasLeading: true,
                children: [
                  for (var i = 0; i < plugins.length; i++)
                    _PluginTile(
                      entry: plugins[i],
                      isFirst: i == 0,
                      isLast: i == plugins.length - 1,
                      onToggle: (enabled) => unawaited(_setEnabled(plugins[i], enabled)),
                      onMoveUp: () => unawaited(controller.movePlugin(plugins[i].id, -1)),
                      onMoveDown: () => unawaited(controller.movePlugin(plugins[i].id, 1)),
                      onRemove: () => _confirmRemove(plugins[i]),
                    ),
                ],
              ),
          ],
        ),
      ),
    );
  }

  Future<void> _loadPlugin() async {
    final controller = ref.read(pluginsControllerProvider.notifier);
    try {
      final file = await ref.read(pickPluginFileProvider)();
      if (file == null) return;
      final source = await const Utf8Decoder(allowMalformed: true)
          .bind(file.readAsByteStream())
          .join();
      final result = await controller.importPlugin(fileName: file.name, source: source);
      if (!mounted) return;
      final plugin = result.plugin;
      if (result.isSuccess && plugin != null) {
        showSnackBar(context, 'Plugin "${plugin.name}" loaded', type: SnackBarType.success);
      } else {
        showSnackBar(
          context,
          'Could not load plugin: ${result.error ?? 'unknown error'}',
          type: SnackBarType.error,
        );
      }
    } catch (e) {
      if (mounted) {
        showSnackBar(context, 'Error loading file: $e', type: SnackBarType.error);
      }
    }
  }

  Future<void> _setEnabled(PluginEntry entry, bool enabled) async {
    final error = await ref.read(pluginsControllerProvider.notifier).setEnabled(entry.id, enabled);
    if (!mounted || error == null) return;
    showSnackBar(context, 'Could not enable "${entry.name}": $error', type: SnackBarType.error);
  }

  Future<void> _setAllEnabled(bool enabled) async {
    final error = await ref.read(pluginsControllerProvider.notifier).setAllEnabled(enabled);
    if (!mounted || error == null) return;
    showSnackBar(context, error, type: SnackBarType.error);
  }

  Future<void> _confirmRemove(PluginEntry entry) async {
    await showConfirmDialog<void>(
      context,
      title: Text('Delete plugin "${entry.name}"?'),
      isDestructiveAction: true,
      onConfirm: () {
        unawaited(ref.read(pluginsControllerProvider.notifier).removePlugin(entry.id));
      },
    );
  }
}

class const _PluginTile({
  required final PluginEntry entry,
  required final bool isFirst,
  required final bool isLast,
  required final ValueChanged<bool> onToggle,
  required final VoidCallback onMoveUp,
  required final VoidCallback onMoveDown,
  required final VoidCallback onRemove,
}) extends StatelessWidget {
  @override
  Widget build(BuildContext context) {
    final textTheme = TextTheme.of(context);
    final colorScheme = ColorScheme.of(context);
    final meta = [
      if (entry.version.isNotEmpty) 'v${entry.version}',
      if (entry.author.isNotEmpty) entry.author,
      entry.fileName,
    ].join(' · ');

    return ListTile(
      leading: Switch.adaptive(value: entry.enabled, onChanged: onToggle),
      title: Text(entry.name, maxLines: 1, overflow: TextOverflow.ellipsis),
      subtitle: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        mainAxisSize: MainAxisSize.min,
        children: [
          if (entry.description.isNotEmpty) Text(entry.description),
          Text(meta, style: textTheme.bodySmall),
          if (entry.error != null)
            Padding(
              padding: const EdgeInsets.only(top: 2.0),
              child: Text(
                entry.error!,
                style: textTheme.bodySmall?.copyWith(color: colorScheme.error),
              ),
            ),
        ],
      ),
      isThreeLine: true,
      trailing: Row(
        mainAxisSize: MainAxisSize.min,
        children: [
          IconButton(
            tooltip: 'Move up',
            icon: const Icon(Icons.arrow_upward),
            onPressed: isFirst ? null : onMoveUp,
          ),
          IconButton(
            tooltip: 'Move down',
            icon: const Icon(Icons.arrow_downward),
            onPressed: isLast ? null : onMoveDown,
          ),
          IconButton(
            tooltip: 'Delete',
            icon: const Icon(Icons.delete_outline),
            onPressed: onRemove,
          ),
        ],
      ),
    );
  }
}
