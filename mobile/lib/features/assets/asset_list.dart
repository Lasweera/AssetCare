import 'dart:convert';

import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';

import '../../app_state.dart';
import '../../theme.dart';
import '../common.dart';
import 'asset_fields.dart';

Future<void> addAsset(BuildContext context, WidgetRef ref) async {
  final workspace = ref.read(sessionProvider).value!.current.id;
  final kinds = await categories(ref, workspace);
  final own = await ownStatuses(ref, workspace);
  if (!context.mounted) return;
  final values = await askFields(context, context.t.addAsset, assetForm(context, const {}, kinds, own));
  if (values == null) return;
  final id = await ref.read(syncProvider).createAsset(workspace, assetValues(values));
  // Sent at once when online, which replaces the temporary id.
  final problem = await ref.read(sessionProvider.notifier).syncNow();
  if (!context.mounted) return;
  if (problem != null) {
    context.say(context.t.savedOffline);
    context.push('/assets/$id');
  }
}

class AssetList extends ConsumerStatefulWidget {
  const AssetList({super.key});

  @override
  ConsumerState<AssetList> createState() => _AssetListState();
}

class _AssetListState extends ConsumerState<AssetList> {
  String _query = '';
  String? _status;
  String? _condition;

  @override
  Widget build(BuildContext context) {
    final assets = ref.watch(assetsProvider).value ?? const [];
    final waiting = {for (final op in ref.watch(queueProvider).value ?? const []) op.assetId};
    final needle = _query.toLowerCase();
    final shown = [
      for (final row in assets)
        if ((needle.isEmpty || row.data.toLowerCase().contains(needle)) &&
            (_status == null || jsonDecode(row.data)['status'] == _status) &&
            (_condition == null || jsonDecode(row.data)['condition'] == _condition))
          row,
    ];
    Widget filter(String label, List<String> options, String? chosen, void Function(String?) choose) => Expanded(
      child: DropdownButtonFormField<String?>(
        initialValue: chosen,
        isExpanded: true,
        decoration: InputDecoration(labelText: label),
        items: [
          DropdownMenuItem(value: null, child: Text(context.t.all)),
          for (final o in options) DropdownMenuItem(value: o, child: Text(context.value(o))),
        ],
        onChanged: (v) => setState(() => choose(v)),
      ),
    );
    return Scaffold(
      appBar: AppBar(title: Text(context.t.assets)),
      floatingActionButton: FloatingActionButton.extended(
        onPressed: () => addAsset(context, ref),
        icon: const Icon(Icons.add),
        label: Text(context.t.addAsset),
      ),
      body: Column(
        children: [
          Padding(
            padding: const EdgeInsets.all(12),
            child: TextField(
              decoration: InputDecoration(prefixIcon: const Icon(Icons.search), labelText: context.t.search),
              onChanged: (v) => setState(() => _query = v),
            ),
          ),
          Padding(
            padding: const EdgeInsets.symmetric(horizontal: 12),
            child: Row(
              spacing: 8,
              children: [
                filter(context.t.status, statuses, _status, (v) => _status = v),
                filter(context.t.condition, conditions, _condition, (v) => _condition = v),
              ],
            ),
          ),
          Expanded(
            child: RefreshIndicator(
              onRefresh: () async {
                final problem = await ref.read(sessionProvider.notifier).syncNow();
                if (problem != null && context.mounted) context.say(problem);
              },
              child: shown.isEmpty
                  ? ListView(
                      children: [
                        Padding(
                          padding: const EdgeInsets.all(32),
                          child: Text(
                            assets.isEmpty ? context.t.noAssets : context.t.noMatch,
                            textAlign: TextAlign.center,
                          ),
                        ),
                      ],
                    )
                  : ListView.builder(
                      padding: const EdgeInsets.only(top: 8, bottom: 96),
                      itemCount: shown.length,
                      itemBuilder: (context, i) {
                        final asset = jsonDecode(shown[i].data) as Map<String, dynamic>;
                        return Card(
                          margin: const EdgeInsets.symmetric(horizontal: 12, vertical: 4),
                          child: ListTile(
                            leading: const IconBadge(Icons.inventory_2_outlined),
                            title: Text(shown[i].name),
                            subtitle: Text(
                              [
                                [asset['brand'], asset['model']].nonNulls.join(' '),
                                context.value(asset['status']),
                                if (waiting.contains(shown[i].id)) context.t.notSynced,
                              ].where((s) => s.isNotEmpty).join(' · '),
                            ),
                            trailing: const Icon(Icons.chevron_right),
                            onTap: () => context.push('/assets/${shown[i].id}'),
                          ),
                        );
                      },
                    ),
            ),
          ),
        ],
      ),
    );
  }
}
