import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../app_state.dart';
import '../../core/api.dart';
import '../../core/cache.dart';
import '../common.dart';

typedef Item = Map<String, dynamic>;

/// Runs something that talks to the server, saying why if it could not.
Future<bool> attempt(BuildContext context, Future<void> Function() action) async {
  try {
    await action();
    return true;
  } on Offline {
    if (context.mounted) context.say(context.t.needsConnection);
  } on ApiError catch (e) {
    if (context.mounted) context.say(e.message);
  }
  return false;
}

/// A button on the screen or on one row. [run] returns false if nothing changed.
class Act {
  const Act(this.label, this.run, {this.when, this.confirm});
  final String label;
  final Future<bool> Function(BuildContext context, Remote api, Item? row) run;
  final bool Function(Item row)? when;
  final String? confirm;
}

/// Lists what a path returns, with actions. These screens need a connection.
class ResourceScreen extends ConsumerStatefulWidget {
  const ResourceScreen({
    super.key,
    required this.title,
    required this.path,
    required this.heading,
    this.detail,
    this.rows,
    this.actions = const [],
    this.rowActions = const [],
    this.onTap,
  });

  final String title;
  final String path;
  final String Function(BuildContext, Item) heading;
  final String Function(BuildContext, Item)? detail;

  /// How to get the list out of the answer, if it is not the answer itself.
  final List<dynamic> Function(dynamic)? rows;
  final List<Act> actions;
  final List<Act> rowActions;
  final void Function(BuildContext, Item)? onTap;

  @override
  ConsumerState<ResourceScreen> createState() => _ResourceScreenState();
}

class _ResourceScreenState extends ConsumerState<ResourceScreen> {
  late Future<dynamic> _data = _load();
  bool _saved = false;

  Future<dynamic> _load() async {
    final read = await readThrough(ref.read(remoteProvider), ref.read(dbProvider), widget.path);
    _saved = read.saved;
    return read.data;
  }

  void _reload() {
    if (!mounted) return;
    setState(() {
      _data = _load();
    });
  }

  Future<void> _run(Act act, Item? row) async {
    if (act.confirm != null) {
      final sure = await showDialog<bool>(
          context: context,
          builder: (dialog) => AlertDialog(content: Text(act.confirm!), actions: [
                TextButton(onPressed: () => Navigator.pop(dialog, false), child: Text(context.t.cancel)),
                TextButton(onPressed: () => Navigator.pop(dialog, true), child: Text(act.label)),
              ]));
      if (sure != true) return;
    }
    if (!mounted) return;
    var changed = false;
    await attempt(context, () async => changed = await act.run(context, ref.read(remoteProvider), row));
    if (changed) _reload();
  }

  @override
  Widget build(BuildContext context) => Scaffold(
        appBar: AppBar(title: Text(widget.title)),
        body: RefreshIndicator(
          onRefresh: () async => _reload(),
          child: FutureBuilder(
            future: _data,
            builder: (context, snapshot) {
              if (snapshot.connectionState != ConnectionState.done) return const Center(child: CircularProgressIndicator());
              final error = snapshot.error;
              final rows = snapshot.hasData
                  ? (widget.rows?.call(snapshot.data) ?? snapshot.data as List).cast<Item>()
                  : const <Item>[];
              return ListView(padding: const EdgeInsets.all(12), children: [
                if (widget.actions.isNotEmpty)
                  Wrap(spacing: 8, runSpacing: 8, children: [
                    for (final act in widget.actions)
                      FilledButton.tonal(onPressed: () => _run(act, null), child: Text(act.label)),
                  ]),
                if (_saved && snapshot.hasData)
                  ListTile(leading: const Icon(Icons.cloud_off), title: Text(context.t.savedCopy)),
                if (error != null)
                  ListTile(title: Text(error is Offline ? context.t.needsConnection : '$error')),
                if (snapshot.hasData && rows.isEmpty) ListTile(title: Text(context.t.nothingYet)),
                for (final row in rows)
                  Card(
                    child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                      ListTile(
                        title: Text(widget.heading(context, row)),
                        subtitle: widget.detail == null ? null : Text(widget.detail!(context, row)),
                        onTap: widget.onTap == null ? null : () => widget.onTap!(context, row),
                      ),
                      Wrap(spacing: 8, children: [
                        for (final act in widget.rowActions)
                          if (act.when?.call(row) ?? true)
                            TextButton(onPressed: () => _run(act, row), child: Text(act.label)),
                      ]),
                    ]),
                  ),
              ]);
            },
          ),
        ),
      );
}

/// Values that are present, joined for a second line.
String line(Iterable<Object?> values) => values.where((v) => v != null && '$v'.isNotEmpty).join(' · ');

void open(BuildContext context, Widget screen) =>
    Navigator.of(context).push(MaterialPageRoute<void>(builder: (_) => screen));
