import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../app_state.dart';
import '../common.dart';
import 'resource_screen.dart';

const _pdf = MethodChannel('assetcare/pdf');

/// The documents of one asset, or of the whole workspace; a row shows the newest version.
Widget documentsScreen(BuildContext context, String workspace, [String? assetId]) {
  final t = context.t;
  return ResourceScreen(
    title: t.documents,
    path: assetId == null ? '$workspace/documents' : '$workspace/assets/$assetId/documents',
    heading: (c, r) => r['title'] as String,
    detail: (c, r) => line(
        [c.value(r['type']), r['assetName'], r['expiresOn'], (r['createdAt'] as String?)?.substring(0, 10)]),
    onTap: (c, r) => open(
        c,
        _Preview(r['title'] as String,
            '$workspace/assets/${r['assetId'] ?? assetId}/documents/${r['id']}/download')),
  );
}

class _Preview extends ConsumerStatefulWidget {
  const _Preview(this.title, this.path);
  final String title;
  final String path;

  @override
  ConsumerState<_Preview> createState() => _PreviewState();
}

class _PreviewState extends ConsumerState<_Preview> {
  late final Future<List<Uint8List>> _pages = _load();

  Future<List<Uint8List>> _load() async {
    final bytes = await ref.read(apiProvider).bytes(widget.path);
    final isPdf = bytes.length > 4 && String.fromCharCodes(bytes.sublist(0, 4)) == '%PDF';
    if (!isPdf) return [bytes];
    // Android draws the pages itself, so no other reader sees the file.
    return await _pdf.invokeListMethod<Uint8List>('render', bytes) ?? const [];
  }

  @override
  Widget build(BuildContext context) => Scaffold(
        appBar: AppBar(title: Text(widget.title)),
        body: FutureBuilder(
          future: _pages,
          builder: (context, snapshot) {
            if (snapshot.hasError) return Center(child: Text(context.t.openFailed));
            if (!snapshot.hasData) return const Center(child: CircularProgressIndicator());
            return InteractiveViewer(
              maxScale: 5,
              child: ListView(children: [
                for (final page in snapshot.data!)
                  Padding(
                    padding: const EdgeInsets.all(4),
                    child: Image.memory(page,
                        semanticLabel: widget.title,
                        errorBuilder: (context, _, _) => Text(context.t.openFailed)),
                  ),
              ]),
            );
          },
        ),
      );
}
