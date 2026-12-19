import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';

import '../../app_state.dart';
import '../../core/api.dart';
import '../assets/asset_list.dart';
import '../../theme.dart';
import '../common.dart';
import '../manage/asset_records.dart';
import '../manage/care_screens.dart';
import '../manage/resource_screen.dart';
import 'arrange.dart';

/// What the server knows about the current workspace; null when it cannot be reached.
final homeProvider = FutureProvider.autoDispose<(Map<String, dynamic>, Map<String, dynamic>, String?)?>((ref) async {
  final workspace = ref.watch(sessionProvider).value?.current.id;
  if (workspace == null) return null;
  final api = ref.watch(remoteProvider);
  try {
    return (
      await api.json('GET', '/workspaces/$workspace/home') as Map<String, dynamic>,
      await api.json('GET', '/workspaces/$workspace/dashboard') as Map<String, dynamic>,
      (await api.json('GET', '/users/me') as Map<String, dynamic>)['homeLayout'] as String?,
    );
  } on Offline {
    return null;
  } on ApiError {
    // Staff see only what is assigned to them, not the workspace figures.
    return null;
  }
});

/// The workspace's name, and the others to switch to.
class WorkspaceMenu extends ConsumerWidget {
  const WorkspaceMenu({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final session = ref.watch(sessionProvider).value!;
    return PopupMenuButton<Workspace>(
      tooltip: context.t.workspace,
      onSelected: ref.read(sessionProvider.notifier).choose,
      itemBuilder: (_) => [
        for (final w in session.workspaces)
          CheckedPopupMenuItem(value: w, checked: w.id == session.current.id, child: Text(w.name)),
      ],
      child: Row(mainAxisSize: MainAxisSize.min, children: [
        Flexible(child: Text(session.current.name, overflow: TextOverflow.ellipsis)),
        const Icon(Icons.arrow_drop_down),
      ]),
    );
  }
}

class HomeScreen extends ConsumerWidget {
  const HomeScreen({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final t = context.t;
    final loaded = ref.watch(homeProvider);
    final home = loaded.value?.$1, dashboard = loaded.value?.$2;
    final layout = loaded.value?.$3;
    final onPhone = ref.watch(assetsProvider).value?.length ?? 0;

    // Each figure opens the list it counts.
    final base = '/workspaces/${ref.watch(sessionProvider).value?.current.id}';
    String day(int ahead) => DateTime.now().toUtc().add(Duration(days: ahead)).toIso8601String().substring(0, 10);
    bool ending(Map<String, dynamic> w) {
      final ends = w['endsOn'] as String?;
      return ends != null && ends.compareTo(day(0)) >= 0 && ends.compareTo(day(30)) <= 0;
    }

    final stats = <(IconData, String, Object?, VoidCallback)>[
      (Icons.inventory_2_outlined, t.totalAssets, dashboard?['totalAssets'] ?? onPhone, () => context.go('/assets')),
      (Icons.build_outlined, t.maintenanceDue, dashboard?['upcomingMaintenance'], () => open(context, dueScreen(context, base, days: 30))),
      (Icons.verified_user_outlined, t.activeWarranties, home?['activeWarranties'],
          () => open(context,
              allWarrantiesScreen(context, base, title: t.activeWarranties, where: (w) => w['state'] == 'ACTIVE'))),
      (Icons.warning_amber, t.warrantiesEnding, dashboard?['expiringWarranties'],
          () => open(context, allWarrantiesScreen(context, base, title: t.warrantiesEnding, where: ending))),
    ];

    Widget heading(String text) => Padding(
        padding: const EdgeInsets.fromLTRB(16, 20, 16, 4),
        child: Text(text, style: Theme.of(context).textTheme.titleMedium));
    Widget asset(dynamic item, String subtitle, [IconData? icon]) => ListTile(
          leading: icon == null ? null : Icon(icon),
          title: Text(item['assetName'] as String),
          subtitle: subtitle.isEmpty ? null : Text(subtitle),
          onTap: () => context.push('/assets/${item['assetId']}'),
        );

    final attention = <Widget>[
      if ((dashboard?['expiringWarranties'] ?? 0) > 0)
        ListTile(leading: const Icon(Icons.shield_outlined), title: Text('${t.warrantiesEnding}: ${dashboard!['expiringWarranties']}')),
      if ((home?['overdueMaintenance'] ?? 0) > 0)
        ListTile(leading: const Icon(Icons.warning_amber), title: Text('${t.overdueMaintenance}: ${home!['overdueMaintenance']}')),
      for (final item in (home?['approvals'] as List?) ?? const [])
        asset(item, '${t.repairApproval}: ${item['detail']}', Icons.approval),
      for (final item in (home?['transfers'] as List?) ?? const [])
        asset(item, '${t.transferWaiting}: ${item['detail']}', Icons.swap_horiz),
    ];

    final sections = <String, (String, List<Widget>)>{
      if (home != null) ...{
        'attention': (t.attention, [
          heading(t.attention),
          if (attention.isEmpty) ListTile(title: Text(t.nothingAttention)) else ...attention,
        ]),
        'frequent': (t.frequentlyOpened, [
          heading(t.frequentlyOpened),
          if ((home['frequent'] as List).isEmpty) ListTile(title: Text(t.nothingOpened)),
          for (final item in home['frequent'] as List) asset(item, '${item['detail'] ?? ''}'),
        ]),
        'activity': (t.recentActivity, [
          heading(t.recentActivity),
          for (final item in home['activity'] as List) asset(item, item['summary'] as String),
        ]),
        'added': (t.recentlyAdded, [
          heading(t.recentlyAdded),
          for (final item in home['added'] as List) asset(item, '${item['detail'] ?? ''}'),
        ]),
      },
    };

    Future<void> arrange(Map<String, String> names) async {
      final next = await Navigator.of(context).push<String>(
          MaterialPageRoute(builder: (_) => ArrangeHome(saved: layout, names: names)));
      if (next == null || !context.mounted) return;
      await attempt(context, () async => ref.read(remoteProvider).json('PATCH', '/users/me', {'homeLayout': next}));
      ref.invalidate(homeProvider);
    }

    return Scaffold(
      appBar: AppBar(title: Text(t.home), actions: const [
        Padding(padding: EdgeInsets.only(right: 8), child: SizedBox(width: 180, child: WorkspaceMenu())),
      ]),
      body: RefreshIndicator(
        onRefresh: () async {
          await ref.read(sessionProvider.notifier).syncNow();
          ref.invalidate(homeProvider);
        },
        child: ListView(padding: const EdgeInsets.only(bottom: 24), children: [
          Padding(
            padding: const EdgeInsets.all(12),
            // Two across, however wide the phone and however large the text.
            child: LayoutBuilder(
              builder: (context, box) => Wrap(spacing: 8, children: [
                for (final (icon, label, count, tap) in stats)
                  SizedBox(
                    width: (box.maxWidth - 8) / 2,
                    child: Card(
                      child: InkWell(
                        onTap: tap,
                        child: Padding(
                          padding: const EdgeInsets.all(14),
                          child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                            IconBadge(icon),
                            const SizedBox(height: 8),
                            Text('${count ?? '–'}', style: Theme.of(context).textTheme.headlineSmall),
                            Text(label, maxLines: 2, overflow: TextOverflow.ellipsis),
                          ]),
                        ),
                      ),
                    ),
                  ),
              ]),
            ),
          ),
          Padding(
            padding: const EdgeInsets.symmetric(horizontal: 16),
            child: Wrap(spacing: 8, runSpacing: 8, children: [
              FilledButton.icon(onPressed: () => addAsset(context, ref), icon: const Icon(Icons.add), label: Text(t.addAsset)),
              OutlinedButton.icon(
                  onPressed: () => context.go('/scan'), icon: const Icon(Icons.qr_code_scanner), label: Text(t.scan)),
            ]),
          ),
          if (loaded.hasValue && home == null) ListTile(title: Text(t.needsConnection)),
          if (home != null) ...[
            for (final entry in readLayout(layout, sections.keys))
              // A section is its heading, then its rows together on a card.
              if (entry.shown)
                if (sections[entry.key]?.$2 case [final title, ...final rows]) ...[
                  title,
                  Card(
                    margin: const EdgeInsets.symmetric(horizontal: 12, vertical: 4),
                    child: Column(children: ListTile.divideTiles(context: context, tiles: rows).toList()),
                  ),
                ],
            Padding(
              padding: const EdgeInsets.all(16),
              child: OutlinedButton.icon(
                  onPressed: () => arrange({for (final e in sections.entries) e.key: e.value.$1}),
                  icon: const Icon(Icons.swap_vert),
                  label: Text(t.arrangeHome)),
            ),
          ],
        ]),
      ),
    );
  }
}
