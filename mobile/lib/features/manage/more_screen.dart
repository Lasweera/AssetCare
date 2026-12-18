import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../app_state.dart';
import '../../core/api.dart';
import '../common.dart';
import '../more/sync_screen.dart';
import 'resource_screen.dart';
import 'workspace_screens.dart';

/// Everything that is not day-to-day field work.
class MoreScreen extends ConsumerWidget {
  const MoreScreen({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final workspace = ref.watch(sessionProvider).value!.current;
    final base = '/workspaces/${workspace.id}';
    final api = ref.read(remoteProvider);
    final t = context.t;

    Future<void> profile() => attempt(context, () async {
          final me = await api.json('GET', '/users/me');
          if (!context.mounted) return;
          final values = await askFields(context, t.profile, [
            Field('displayName', t.name, value: me['displayName'] as String?, required: true),
            Field('currency', t.currency, value: me['currency'] as String?),
            Field('timeZone', t.timeZone, value: me['timeZone'] as String?),
          ]);
          if (values == null) return;
          await api.json('PATCH', '/users/me', values);
          if (context.mounted) context.say(t.saved);
        });

    Future<void> password() => attempt(context, () async {
          final values = await askFields(context, t.changePassword, [
            Field('currentPassword', t.currentPassword, secret: true, required: true),
            Field('newPassword', t.newPassword, secret: true, required: true),
          ]);
          if (values == null) return;
          await api.json('POST', '/auth/change-password', values);
          if (context.mounted) context.say(t.saved);
        });

    Future<void> reminders() => attempt(context, () async {
          final s = await api.json('GET', '/notification-settings');
          final categories = (s['categories'] as List).cast<Map<String, dynamic>>();
          final names = [for (final c in categories) c['category'] as String];
          String on(String key) => [for (final c in categories) if (c[key] == true) c['category']].join(',');
          if (!context.mounted) return;
          final values = await askFields(context, t.reminderSettings, [
            Field('remindDaysBefore', t.daysAhead, number: true, required: true, value: '${s['remindDaysBefore']}'),
            Field('inApp', t.showInApp, multi: true, options: names, value: on('inApp')),
            Field('email', t.sendByEmail, multi: true, options: names, value: on('email')),
          ]);
          if (values == null) return;
          await api.json('PUT', '/notification-settings', {
            'remindDaysBefore': (values['remindDaysBefore'] as num).toInt(),
            'quietFrom': s['quietFrom'],
            'quietTo': s['quietTo'],
            'mutedWorkspaces': s['mutedWorkspaces'],
            'categories': [
              for (final name in names)
                {
                  'category': name,
                  'inApp': (values['inApp'] as List).contains(name),
                  'email': (values['email'] as List).contains(name),
                },
            ],
          });
          if (context.mounted) context.say(t.saved);
        });

    Future<void> language() async {
      final chosen = await showDialog<String>(
          context: context,
          builder: (dialog) => SimpleDialog(title: Text(t.language), children: [
                for (final (code, name) in const [('', 'System'), ('en', 'English'), ('si', 'සිංහල'), ('ta', 'தமிழ்')])
                  SimpleDialogOption(onPressed: () => Navigator.pop(dialog, code), child: Text(name)),
              ]));
      if (chosen != null) await ref.read(languageProvider.notifier).choose(chosen);
    }

    final entries = <(IconData, String, VoidCallback)>[
      (Icons.sync, t.sync, () => open(context, const SyncScreen())),
      (Icons.move_to_inbox, t.incomingTransfers,
          () => open(context, incomingScreen(context, '/transfers', t.incomingTransfers, workspace.id))),
      (Icons.receipt_long, t.purchasesToRegister,
          () => open(context, incomingScreen(context, '/handovers', t.purchasesToRegister, workspace.id))),
      (Icons.fact_check, t.audits, () => open(context, auditsScreen(context, base))),
      (Icons.bar_chart, t.reports, () => open(context, reportsScreen(context, base))),
      (Icons.group, t.members, () => open(context, membersScreen(context, workspace.id))),
      (Icons.person, t.profile, profile),
      (Icons.password, t.changePassword, password),
      (Icons.security, t.twoStep, () => attempt(context, () => setUpTwoStep(context, api))),
      (Icons.notifications_active, t.reminderSettings, reminders),
      (Icons.translate, t.language, language),
      (Icons.devices, t.signedInDevices, () => open(context, devicesScreen(context))),
    ];

    return Scaffold(
      appBar: AppBar(title: Text(t.more), bottom: PreferredSize(preferredSize: const Size.fromHeight(20), child: Text(workspace.name))),
      body: ListView(children: [
        for (final (icon, label, run) in entries)
          ListTile(leading: Icon(icon), title: Text(label), trailing: const Icon(Icons.chevron_right), onTap: run),
      ]),
    );
  }
}
