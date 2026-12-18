import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../app_state.dart';
import '../../core/api.dart';
import '../common.dart';

/// What is waiting to be sent, what the server refused, and account actions.
class SyncScreen extends ConsumerWidget {
  const SyncScreen({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final queue = ref.watch(queueProvider).value ?? const [];
    final session = ref.watch(sessionProvider).value;
    final notifier = ref.read(sessionProvider.notifier);
    final sync = ref.read(syncProvider);
    final t = context.t;

    Future<void> run(Future<void> Function() action) async {
      try {
        await action();
        final problem = await notifier.syncNow();
        if (problem != null && context.mounted) context.say(problem);
      } on Offline {
        if (context.mounted) context.say(t.needsConnection);
      } on ApiError catch (e) {
        if (context.mounted) context.say(e.message);
      }
    }

    Future<void> signOut() async {
      if (queue.isNotEmpty) {
        final sure = await showDialog<bool>(
            context: context,
            builder: (dialog) => AlertDialog(content: Text(t.signOutPending), actions: [
                  TextButton(onPressed: () => Navigator.pop(dialog, false), child: Text(t.cancel)),
                  TextButton(onPressed: () => Navigator.pop(dialog, true), child: Text(t.signOut)),
                ]));
        if (sure != true) return;
      }
      await notifier.signOut();
    }

    return Scaffold(
      appBar: AppBar(title: Text(t.sync), actions: [
        IconButton(tooltip: t.syncNow, onPressed: () => run(() async {}), icon: const Icon(Icons.sync)),
      ]),
      body: ListView(padding: const EdgeInsets.all(16), children: [
        if (session != null)
          DropdownButtonFormField<String>(
            key: ValueKey(session.current.id),
            initialValue: session.current.id,
            decoration: InputDecoration(labelText: t.workspace),
            items: [for (final w in session.workspaces) DropdownMenuItem(value: w.id, child: Text(w.name))],
            onChanged: (id) => notifier.choose(session.workspaces.firstWhere((w) => w.id == id)),
          ),
        if (queue.isEmpty) ListTile(leading: const Icon(Icons.cloud_done), title: Text(t.queueEmpty)),
        for (final op in queue)
          Card(
            child: ListTile(
              leading: Icon(op.status == 'pending' ? Icons.cloud_upload : Icons.error_outline),
              title: Text('${words(op.type.replaceAllMapped(RegExp('[A-Z]'), (m) => ' ${m[0]}'))} · ${words(op.status)}'),
              subtitle: op.status == 'conflict' ? Text(t.conflict) : (op.error == null ? null : Text(op.error!)),
              trailing: op.status == 'pending'
                  ? null
                  : Wrap(children: [
                      IconButton(tooltip: t.retry, onPressed: () => run(() => sync.retry(op)), icon: const Icon(Icons.refresh)),
                      IconButton(
                          tooltip: t.discard,
                          onPressed: () => run(() => sync.discard(op)),
                          icon: const Icon(Icons.delete_outline)),
                    ]),
            ),
          ),
        const Divider(height: 32),
        TextButton.icon(onPressed: signOut, icon: const Icon(Icons.logout), label: Text(t.signOut)),
      ]),
    );
  }
}
