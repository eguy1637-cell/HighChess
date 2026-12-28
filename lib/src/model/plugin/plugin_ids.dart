/// Helpers to derive safe plugin identifiers from file names and manifests.
///
/// Plugin ids are used as file names inside the plugin cache directory, so they only contain
/// lowercase ASCII letters, digits, `_` and `-`.
library;

final RegExp _invalidIdChars = RegExp('[^a-z0-9_-]+');
final RegExp _edgeSeparators = RegExp('^[_-]+|[_-]+\$');

const int _maxPluginIdLength = 64;

/// Normalizes [raw] into a plugin id: lowercase, only `[a-z0-9_-]`, at most 64 characters.
///
/// Returns an empty string when nothing usable remains.
String sanitizePluginId(String raw) {
  final normalized = raw.trim().toLowerCase().replaceAll(_invalidIdChars, '_');
  final trimmed = normalized.replaceAll(_edgeSeparators, '');
  if (trimmed.isEmpty) return '';
  return trimmed.length > _maxPluginIdLength ? trimmed.substring(0, _maxPluginIdLength) : trimmed;
}

/// Returns the id to use for a plugin loaded from a file named [fileName].
///
/// The `.lua` extension and any directory part are stripped. Falls back to `plugin` when the name
/// has no usable characters.
String pluginIdFromFileName(String fileName) {
  var base = fileName;
  final slash = base.lastIndexOf('/');
  final backslash = base.lastIndexOf(r'\');
  final separator = slash > backslash ? slash : backslash;
  if (separator >= 0) {
    base = base.substring(separator + 1);
  }
  if (base.toLowerCase().endsWith('.lua')) {
    base = base.substring(0, base.length - 4);
  }
  final id = sanitizePluginId(base);
  return id.isEmpty ? 'plugin' : id;
}
