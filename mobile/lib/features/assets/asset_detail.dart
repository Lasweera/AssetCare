import 'dart:convert';
import 'dart:io';

import 'package:file_picker/file_picker.dart';
import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:image_picker/image_picker.dart';
import 'package:path_provider/path_provider.dart';
import 'package:qr_flutter/qr_flutter.dart';

import '../../app_state.dart';
import '../../core/api.dart';
import '../../core/cache.dart';
import '../../core/db.dart';
import '../common.dart';
import '../manage/asset_records.dart';
import '../manage/care_screens.dart';
import '../manage/documents_screen.dart';
import '../manage/resource_screen.dart';
import 'asset_fields.dart';

/// Tells the server this asset was opened, once per visit, for the frequently opened list.
final _openedProvider = FutureProvider.autoDispose.family<void, (String, String)>((ref, at) async {
  try {
    await ref.read(remoteProvider).json('POST', '/workspaces/${at.$1}/assets/${at.$2}/opened');
  } on Offline {
    // Not worth queueing.
  } on ApiError {
    // Such as an asset the server does not have yet.
  }
});

class AssetDetail extends ConsumerWidget {
  const AssetDetail(this.id, {super.key});
  final String id;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final matching = (ref.watch(assetsProvider).value ?? const []).where((a) => a.id == id);
    if (matching.isEmpty) return _Gone(id);
    final row = matching.first;
    final asset = jsonDecode(row.data) as Map<String, dynamic>;
    final workspace = row.workspaceId;
    ref.watch(_openedProvider((workspace, id)));
    final queued = [...(ref.watch(queueProvider).value ?? const []).where((op) => op.assetId == id)];
    final pending = queued.isNotEmpty;
    final t = context.t;
    final sync = ref.read(syncProvider);

    Future<void> send() async {
      final problem = await ref.read(sessionProvider.notifier).syncNow();
      if (problem != null && context.mounted) context.say(t.savedOffline);
    }

    Future<void> capture(String type, String title, List<Field> fields,
        Map<String, dynamic> Function(Map<String, dynamic>) body) async {
      final values = await askFields(context, title, fields);
      if (values == null) return;
      await sync.record(workspace, id, type, body(values));
      await send();
    }

    /// The file is copied so it is still there when the connection returns.
    Future<void> attach(String path, String name, String type) async {
      final folder = await getApplicationDocumentsDirectory();
      final copy = await File(path).copy('${folder.path}/${DateTime.now().microsecondsSinceEpoch}-$name');
      await sync.upload(workspace, id, copy.path, type, name);
      await send();
    }

    Future<void> edit() async {
      final kinds = await categories(ref, workspace);
      final own = await ownStatuses(ref, workspace);
      if (!context.mounted) return;
      final filled = await askFields(context, t.editAsset, assetForm(context, asset, kinds, own));
      if (filled == null) return;
      final values = assetValues(filled);
      final changes = <String, dynamic>{
        for (final f in editable)
          if (jsonEncode(values[f]) != jsonEncode(f == 'customFields' ? asset[f] ?? const {} : asset[f])) f: values[f],
      };
      if (changes.isEmpty) return;
      await sync.updateAsset(workspace, id, changes);
      await send();
    }

    Future<void> maintenance() => capture('maintenance', t.recordMaintenance, [
          Field('title', t.title, required: true),
          Field('description', t.workDone, lines: 3),
          Field('providerName', t.provider),
          Field('cost', t.cost, number: true),
          Field('currency', t.currency, value: 'LKR'),
        ], (v) {
          final title = v.remove('title');
          // A currency without a cost is not sent.
          if (v['cost'] == null) v.remove('currency');
          return {
            'title': title,
            'status': 'COMPLETED',
            'work': {...v, 'completedAt': DateTime.now().toUtc().toIso8601String()},
          };
        });

    Future<void> damage() => capture('repair', t.reportDamage,
        [Field('issue', t.issue, required: true), Field('description', t.description, lines: 3)], (v) => v);

    Future<void> inspect() => capture('inspection', t.inspect, [
          Field('condition', t.condition, options: conditions, required: true),
          Field('observations', t.observations, lines: 3),
          Field('defects', t.defects, lines: 2),
        ], (v) => {...v, 'inspectedAt': DateTime.now().toUtc().toIso8601String()});

    Future<void> photo() async {
      final shot = await ImagePicker().pickImage(source: ImageSource.camera, maxWidth: 2048, imageQuality: 85);
      if (shot != null) await attach(shot.path, shot.name, 'PHOTO');
    }

    Future<void> document() async {
      final file = await FilePicker.pickFile(
          type: FileType.custom, allowedExtensions: ['pdf', 'png', 'jpg', 'jpeg', 'webp']);
      if (file?.path != null) await attach(file!.path!, file.name, 'OTHER');
    }

    final actions = <(IconData, String, VoidCallback)>[
      (Icons.edit, t.editAsset, edit),
      (Icons.build, t.recordMaintenance, maintenance),
      (Icons.report_problem, t.reportDamage, damage),
      (Icons.fact_check, t.inspect, inspect),
      (Icons.photo_camera, t.addPhoto, photo),
      (Icons.attach_file, t.addDocument, document),
    ];

    return Scaffold(
      appBar: AppBar(title: Text(row.name)),
      body: ListView(padding: const EdgeInsets.all(16), children: [
        Text([asset['brand'], asset['model'], asset['publicCode']].nonNulls.where((s) => s != '').join(' · ')),
        Wrap(spacing: 8, children: [
          Chip(label: Text(context.value(asset['status']))),
          if (asset['condition'] != null) Chip(label: Text(context.value(asset['condition']))),
          if (pending) Chip(avatar: const Icon(Icons.cloud_upload, size: 18), label: Text(t.notSynced)),
        ]),
        if (asset['serialNumber'] != null) Text('${t.serialNumber}: ${asset['serialNumber']}'),
        if (asset['description'] != null) Text(asset['description'] as String),
        // What is still waiting on this phone, so it is not entered twice.
        for (final op in queued)
          ListTile(
            contentPadding: EdgeInsets.zero,
            leading: Icon(op.status == 'pending' ? Icons.cloud_upload : Icons.error_outline),
            title: Text(_summary(context, op)),
            subtitle: Text([
              MaterialLocalizations.of(context).formatMediumDate(op.createdAt),
              if (op.error != null) op.error!,
            ].join(' · ')),
          ),
        const SizedBox(height: 12),
        Wrap(spacing: 8, runSpacing: 8, children: [
          for (final (icon, label, run) in actions)
            OutlinedButton.icon(onPressed: run, icon: Icon(icon), label: Text(label)),
        ]),
        if (!id.startsWith('local-')) ...[
          const Divider(height: 32),
          Wrap(spacing: 8, children: [
            for (final (label, screen) in [
              (t.purchases, () => purchasesScreen(context, '/workspaces/$workspace/assets/$id')),
              (t.warranties, () => warrantiesScreen(context, '/workspaces/$workspace/assets/$id')),
              (t.documents, () => documentsScreen(context, '/workspaces/$workspace', id)),
              (t.schedules, () => plansScreen(context, '/workspaces/$workspace/assets/$id')),
              (t.pastWork, () => workScreen(context, '/workspaces/$workspace/assets/$id')),
              (t.repairs, () => repairsScreen(context, '/workspaces/$workspace/assets/$id')),
              (t.components, () => componentsScreen(context, '/workspaces/$workspace/assets/$id')),
              (t.otherCosts, () => costsScreen(context, '/workspaces/$workspace/assets/$id')),
              (t.movements, () => movementsScreen(context, '/workspaces/$workspace', '/workspaces/$workspace/assets/$id')),
              (t.assignment, () => assignmentsScreen(context, '/workspaces/$workspace', '/workspaces/$workspace/assets/$id')),
              (t.transfer, () => transfersScreen(context, '/workspaces/$workspace/assets/$id')),
            ])
              ActionChip(label: Text(label), onPressed: () => open(context, screen())),
          ]),
          const Divider(height: 32),
          _QrLabel(workspace, id),
          const Divider(height: 32),
          _History(workspace, id),
        ],
      ]),
    );
  }
}

String _summary(BuildContext context, OutboxData op) {
  final t = context.t;
  final body = op.payload == null ? const {} : jsonDecode(op.payload!) as Map<String, dynamic>;
  return switch (op.type) {
    'maintenance' => '${t.recordMaintenance}: ${body['title'] ?? ''}',
    'repair' => '${t.reportDamage}: ${body['issue'] ?? ''}',
    'inspection' => '${t.inspect}: ${context.value(body['condition'])}',
    'upload' => '${t.addDocument}: ${Uri.parse(op.path).queryParameters['title'] ?? ''}',
    'assetCreate' => '${body['name'] ?? ''}',
    _ => t.editAsset,
  };
}

/// The asset is no longer under this id: it was just sent and got its real one.
class _Gone extends ConsumerStatefulWidget {
  const _Gone(this.id);
  final String id;

  @override
  ConsumerState<_Gone> createState() => _GoneState();
}

class _GoneState extends ConsumerState<_Gone> {
  @override
  void initState() {
    super.initState();
    _follow();
  }

  Future<void> _follow() async {
    final moved = await ref.read(dbProvider).meta('moved:${widget.id}');
    if (moved != null && mounted) context.pushReplacement('/assets/$moved');
  }

  @override
  Widget build(BuildContext context) => Scaffold(appBar: AppBar());
}

class _QrLabel extends ConsumerStatefulWidget {
  const _QrLabel(this.workspace, this.id);
  final String workspace;
  final String id;

  @override
  ConsumerState<_QrLabel> createState() => _QrLabelState();
}

class _QrLabelState extends ConsumerState<_QrLabel> {
  String? _url;

  Future<void> _show() async {
    final api = ref.read(apiProvider);
    final path = '/workspaces/${widget.workspace}/assets/${widget.id}/qr-codes';
    try {
      final codes = await api.json('GET', path) as List;
      final live = codes.where((c) => c['revokedAt'] == null);
      final code = live.isNotEmpty
          ? live.first
          : await api.json('POST', path, {'publicView': false, 'publicFields': <String>[]});
      if (mounted) setState(() => _url = code['url'] as String);
    } on Offline {
      if (mounted) context.say(context.t.needsConnection);
    } on ApiError catch (e) {
      if (mounted) context.say(e.message);
    }
  }

  @override
  Widget build(BuildContext context) => _url == null
      ? TextButton.icon(onPressed: _show, icon: const Icon(Icons.qr_code), label: Text(context.t.qrCode))
      : Center(
          child: QrImageView(data: _url!, size: 200, backgroundColor: Colors.white, semanticsLabel: context.t.qrCode));
}

class _History extends ConsumerStatefulWidget {
  const _History(this.workspace, this.id);
  final String workspace;
  final String id;

  @override
  ConsumerState<_History> createState() => _HistoryState();
}

class _HistoryState extends ConsumerState<_History> {
  late final Future<dynamic> _timeline = readThrough(ref.read(apiProvider), ref.read(dbProvider),
          '/workspaces/${widget.workspace}/assets/${widget.id}/timeline?page=0')
      .then((read) => read.data);

  @override
  Widget build(BuildContext context) => FutureBuilder(
        future: _timeline,
        builder: (context, snapshot) => Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
          Text(context.t.history, style: Theme.of(context).textTheme.titleMedium),
          if (snapshot.hasError) Text(context.t.historyOffline),
          for (final event in (snapshot.data?['items'] as List?) ?? const [])
            ListTile(
              contentPadding: EdgeInsets.zero,
              title: Text(event['summary'] as String),
              subtitle: Text(MaterialLocalizations.of(context)
                  .formatMediumDate(DateTime.parse(event['occurredAt'] as String).toLocal())),
            ),
        ]),
      );
}
