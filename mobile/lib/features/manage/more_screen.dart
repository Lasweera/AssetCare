import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../app_state.dart';
import '../../core/api.dart';
import '../../theme.dart';
import '../common.dart';
import '../more/sync_screen.dart';
import 'asset_records.dart';
import 'care_screens.dart';
import 'documents_screen.dart';
import 'help_screen.dart';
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
          final values = await askFields(context, t.accountDetails, [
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
            Field('push', t.sendToPhone, multi: true, options: names, value: on('push')),
            Field('quietFrom', t.quietFrom, number: true, value: s['quietFrom']?.toString()),
            Field('quietTo', t.quietTo, number: true, value: s['quietTo']?.toString()),
          ]);
          if (values == null) return;
          await api.json('PUT', '/notification-settings', {
            'remindDaysBefore': (values['remindDaysBefore'] as num).toInt(),
            'quietFrom': (values['quietFrom'] as num?)?.toInt(),
            'quietTo': (values['quietTo'] as num?)?.toInt(),
            'mutedWorkspaces': s['mutedWorkspaces'],
            'categories': [
              for (final name in names)
                {
                  'category': name,
                  'inApp': (values['inApp'] as List).contains(name),
                  'email': (values['email'] as List).contains(name),
                  'push': (values['push'] as List).contains(name),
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

    Future<void> appearance() => attempt(context, () async {
          final shown = ref.read(displayProvider);
          final values = await askFields(context, t.display, [
            Field('theme', t.theme, options: const ['SYSTEM', 'LIGHT', 'DARK'], value: shown.theme, required: true),
            Field('accessibility', t.accessibility, multi: true, options: const ['LARGE_TEXT', 'REDUCED_MOTION'],
                value: [if (shown.largeText) 'LARGE_TEXT', if (shown.reducedMotion) 'REDUCED_MOTION'].join(',')),
          ]);
          if (values == null) return;
          final chosen = values['accessibility'] as List;
          final large = chosen.contains('LARGE_TEXT'), still = chosen.contains('REDUCED_MOTION');
          await ref.read(displayProvider.notifier).choose(values['theme'] as String, large, still);
          // Kept on the account too, so the web follows.
          await api.json('PATCH', '/users/me', {'theme': values['theme'], 'largeText': large, 'reducedMotion': still});
        });

    Future<void> privacy() => attempt(context, () async {
          final consents = (await api.json('GET', '/users/me/consents') as List).cast<Map<String, dynamic>>();
          final allowed = consents.any((c) => c['purpose'] == 'PUSH_NOTIFICATIONS' && c['granted'] == true);
          final reading = consents.any((c) => c['purpose'] == 'AUTOMATIC_READING' && c['granted'] == true);
          if (!context.mounted) return;
          final values = await askFields(context, t.privacy, [
            Field('allow', t.pushConsent, multi: true, options: const ['PUSH_NOTIFICATIONS'],
                value: allowed ? 'PUSH_NOTIFICATIONS' : ''),
            Field('reading', t.automaticReading, multi: true, options: const ['AUTOMATIC_READING'],
                value: reading ? 'AUTOMATIC_READING' : ''),
          ]);
          if (values == null) return;
          await api.json('PUT', '/users/me/consents/PUSH_NOTIFICATIONS',
              {'granted': (values['allow'] as List).isNotEmpty});
          await api.json('PUT', '/users/me/consents/AUTOMATIC_READING',
              {'granted': (values['reading'] as List).isNotEmpty});
          if (context.mounted) context.say(t.saved);
        });

    final entries = <(IconData, String, VoidCallback)>[
      (Icons.sync, t.sync, () => open(context, const SyncScreen())),
      (Icons.folder_shared, t.openToYou, () => open(context, sharedScreen(context, base))),
      (Icons.shield, t.warranties, () => open(context, allWarrantiesScreen(context, base))),
      (Icons.event, t.maintenanceDue, () => open(context, dueScreen(context, base))),
      (Icons.handyman, t.repairs, () => open(context, openRepairsScreen(context, base))),
      (Icons.description, t.documents, () => open(context, documentsScreen(context, base))),
      (Icons.engineering, t.serviceJobs, () => open(context, serviceJobsScreen(context))),
      (Icons.campaign, t.recalls, () => open(context, recallsScreen(context, base))),
      (Icons.lightbulb, t.insights, () => open(context, insightsScreen(context, base))),
      (Icons.place, t.locations, () => open(context, locationsScreen(context, base))),
      (Icons.move_to_inbox, t.incomingTransfers,
          () => open(context, incomingScreen(context, '/transfers', t.incomingTransfers, workspace.id))),
      (Icons.receipt_long, t.purchasesToRegister,
          () => open(context, incomingScreen(context, '/handovers', t.purchasesToRegister, workspace.id))),
      (Icons.fact_check, t.audits, () => open(context, auditsScreen(context, base))),
      (Icons.bar_chart, t.reports, () => open(context, reportsScreen(context, base))),
      (Icons.group, t.members, () => open(context, membersScreen(context, workspace.id))),
      (Icons.person, t.accountDetails, profile),
      (Icons.password, t.changePassword, password),
      (Icons.security, t.twoStep, () => attempt(context, () => setUpTwoStep(context, api))),
      (Icons.notifications_active, t.reminderSettings, reminders),
      (Icons.translate, t.language, language),
      (Icons.contrast, t.display, appearance),
      (Icons.privacy_tip, t.privacy, privacy),
      (Icons.devices, t.signedInDevices, () => open(context, devicesScreen(context))),
      (Icons.help_outline, t.helpReports, () => open(context, helpScreen(context))),
    ];

    return Scaffold(
      appBar: AppBar(title: Text(t.profile), bottom: PreferredSize(preferredSize: const Size.fromHeight(20), child: Text(workspace.name))),
      body: ListView(padding: const EdgeInsets.all(12), children: [
        // The workspace's records, then the person's own settings.
        for (final group in [
          entries.takeWhile((e) => e.$1 != Icons.person),
          entries.skipWhile((e) => e.$1 != Icons.person),
        ])
          Card(
            margin: const EdgeInsets.only(bottom: 12),
            child: Column(children: [
              for (final (icon, label, run) in group)
                ListTile(leading: IconBadge(icon), title: Text(label), trailing: const Icon(Icons.chevron_right), onTap: run),
            ]),
          ),
      ]),
    );
  }
}
