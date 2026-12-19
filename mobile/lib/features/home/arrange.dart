import 'package:flutter/material.dart';

import '../common.dart';

typedef HomeEntry = ({String key, bool shown});

/// The saved order, with anything added since at the end.
List<HomeEntry> readLayout(String? saved, Iterable<String> keys) {
  final kept = [
    for (final k in (saved ?? '').split(',').where((k) => k.isNotEmpty))
      (key: k.replaceFirst('-', ''), shown: !k.startsWith('-')),
  ];
  return [...kept, for (final k in keys) if (!kept.any((e) => e.key == k)) (key: k, shown: true)];
}

String writeLayout(List<HomeEntry> entries) => entries.map((e) => '${e.shown ? '' : '-'}${e.key}').join(',');

/// Drag to reorder, switch to hide. Returns the new layout, or null if left without saving.
class ArrangeHome extends StatefulWidget {
  const ArrangeHome({super.key, required this.saved, required this.names});
  final String? saved;

  /// The sections this screen has, by key.
  final Map<String, String> names;

  @override
  State<ArrangeHome> createState() => _ArrangeHomeState();
}

class _ArrangeHomeState extends State<ArrangeHome> {
  late final List<HomeEntry> _all = readLayout(widget.saved, widget.names.keys);
  // Sections only the web has keep their place.
  late final List<HomeEntry> _here = [for (final e in _all) if (widget.names.containsKey(e.key)) e];

  String _result() {
    var next = 0;
    return writeLayout([for (final e in _all) widget.names.containsKey(e.key) ? _here[next++] : e]);
  }

  @override
  Widget build(BuildContext context) => Scaffold(
        appBar: AppBar(title: Text(context.t.arrangeHome), actions: [
          TextButton(onPressed: () => Navigator.pop(context, _result()), child: Text(context.t.save)),
        ]),
        body: ReorderableListView(
          onReorderItem: (from, to) => setState(() => _here.insert(to, _here.removeAt(from))),
          children: [
            for (final (i, e) in _here.indexed)
              SwitchListTile(
                key: ValueKey(e.key),
                // Long press to drag.
                secondary: const Icon(Icons.drag_handle),
                title: Text(widget.names[e.key]!),
                value: e.shown,
                onChanged: (on) => setState(() => _here[i] = (key: e.key, shown: on)),
              ),
          ],
        ),
      );
}
