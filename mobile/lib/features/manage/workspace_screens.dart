import 'package:flutter/material.dart';

import '../../core/api.dart';
import '../common.dart';
import 'asset_records.dart';
import 'resource_screen.dart';

/// Transfers or handovers waiting for this person; accepted ones join [workspaceId].
Widget incomingScreen(BuildContext context, String path, String title, String workspaceId) {
  final t = context.t;
  return ResourceScreen(
    title: title,
    path: path,
    heading: (c, r) => (r['assetName'] ?? r['name']) as String,
    detail: (c, r) => line([r['brand'], r['model'], r['senderName'], r['senderEmail']]),
    rowActions: [
      Act(t.accept, (context, api, row) async {
        await api.json('POST', '$path/${row!['id']}/accept', {'workspaceId': workspaceId});
        return true;
      }),
      Act(t.reject, (context, api, row) async {
        await api.json('POST', '$path/${row!['id']}/reject');
        return true;
      }, confirm: t.rejectConfirm),
    ],
  );
}

Widget auditsScreen(BuildContext context, String workspace) {
  final t = context.t;
  return ResourceScreen(
    title: t.audits,
    path: '$workspace/audits',
    heading: (c, r) => r['name'] as String,
    detail: (c, r) => line([c.value(r['status']), '${t.pending}: ${r['pending']}/${r['total']}', '${t.discrepancies}: ${r['discrepancies']}']),
    onTap: (c, r) => open(c, auditScreen(c, '$workspace/audits/${r['id']}', r['name'] as String)),
    actions: [
      formAct(t.startAudit, (_) => [Field('name', t.name, required: true), Field('scheduledOn', t.date, date: true)],
          (api, _, v) => api.json('POST', '$workspace/audits', v)),
    ],
  );
}

Widget auditScreen(BuildContext context, String audit, String name) {
  final t = context.t;
  return ResourceScreen(
    title: name,
    path: audit,
    rows: (data) => data['items'] as List,
    heading: (c, r) => r['assetName'] as String,
    detail: (c, r) => line([r['publicCode'], c.value(r['result']), c.value(r['discrepancy']), r['resolution']]),
    actions: [
      formAct(
          t.verifyItem,
          (_) => [
                Field('publicCode', t.assetCode, required: true),
                Field('condition', t.condition, options: conditions),
                Field('note', t.note),
              ],
          (api, _, v) => api.json('POST', '$audit/verify', v)),
      Act(t.completeAudit, (context, api, _) async {
        await api.json('POST', '$audit/complete');
        return true;
      }, confirm: t.completeAuditConfirm),
    ],
    rowActions: [
      formAct(
          t.resolve,
          (_) => [
                Field('action', t.type, options: const ['NOTE', 'MOVE_TO_FOUND', 'MARK_LOST'], required: true),
                Field('resolution', t.note, required: true),
              ],
          (api, row, v) => api.json('POST', '$audit/items/${row!['id']}/resolve', v),
          when: (r) => r['discrepancy'] != null && r['resolution'] == null),
    ],
  );
}

Widget reportsScreen(BuildContext context, String workspace) {
  final t = context.t;
  return ResourceScreen(
    title: t.reports,
    path: '$workspace/reports',
    rows: (data) => [for (final key in data is Map ? data.keys : data as List) <String, dynamic>{'key': '$key'}],
    heading: (c, r) => _reportName(c, r['key'] as String),
    onTap: (c, r) => open(c, _reportScreen('$workspace/reports/${r['key']}', _reportName(c, r['key'] as String))),
  );
}

Widget _reportScreen(String path, String title) => ResourceScreen(
      title: title,
      path: path,
      rows: (data) => [
        for (final row in data['rows'] as List)
          <String, dynamic>{
            'first': '${(row as List).first}',
            'rest': [for (var i = 1; i < row.length; i++) '${data['columns'][i]}: ${row[i]}'].join('\n'),
          },
      ],
      heading: (c, r) => r['first'] as String,
      detail: (c, r) => r['rest'] as String,
    );

Widget membersScreen(BuildContext context, String workspaceId) {
  final t = context.t;
  return ResourceScreen(
    title: t.members,
    path: '/workspaces/$workspaceId/members',
    heading: (c, r) => r['displayName'] as String,
    detail: (c, r) => line([r['email'], c.value(r['role'])]),
    actions: [
      formAct(
          t.invite,
          (_) => [
                Field('email', t.email, required: true),
                Field('role', t.role, options: const ['OWNER', 'ADMIN', 'MANAGER', 'STAFF', 'MEMBER'], required: true),
              ],
          (api, _, v) => api.json('POST', '/workspaces/$workspaceId/invitations', v)),
    ],
  );
}

Widget devicesScreen(BuildContext context) {
  final t = context.t;
  return ResourceScreen(
    title: t.signedInDevices,
    path: '/auth/sessions',
    heading: (c, r) => r['userAgent'] as String? ?? '—',
    detail: (c, r) => line([r['ipAddress'], r['current'] == true ? t.thisDevice : null]),
    rowActions: [
      Act(t.signOut, (context, api, row) async {
        await api.json('DELETE', '/auth/sessions/${row!['id']}');
        return true;
      }, when: (r) => r['current'] != true),
    ],
  );
}

/// Recovery codes are shown once, so they stay on screen until closed.
Future<void> _showCodes(BuildContext context, List<dynamic> codes) => showDialog<void>(
    context: context,
    barrierDismissible: false,
    builder: (dialog) => AlertDialog(
        title: Text(context.t.recoveryCodes),
        content: SelectableText(codes.join('\n')),
        actions: [TextButton(onPressed: () => Navigator.pop(dialog), child: Text(context.t.done))]));

Future<void> setUpTwoStep(BuildContext context, Remote api) async {
  final t = context.t;
  final status = await api.json('GET', '/auth/mfa');
  if (!context.mounted) return;
  if (status['enabled'] == true) {
    final values = await askFields(context, t.turnOffTwoStep,
        [Field('password', t.password, secret: true, required: true), Field('code', t.authenticatorCode, required: true)]);
    if (values == null) return;
    await api.json('POST', '/auth/mfa/disable', values);
    if (context.mounted) context.say(t.saved);
    return;
  }
  final password = await askFields(context, t.twoStep, [Field('password', t.password, secret: true, required: true)]);
  if (password == null) return;
  final setup = await api.json('POST', '/auth/mfa/setup', password);
  if (!context.mounted) return;
  await showDialog<void>(
      context: context,
      builder: (dialog) => AlertDialog(
          title: Text(t.addToAuthenticator),
          content: SelectableText(setup['secret'] as String),
          actions: [TextButton(onPressed: () => Navigator.pop(dialog), child: Text(t.done))]));
  if (!context.mounted) return;
  final code = await askFields(context, t.twoStep, [Field('code', t.authenticatorCode, required: true)]);
  if (code == null) return;
  final made = await api.json('POST', '/auth/mfa/enable', code);
  if (context.mounted) await _showCodes(context, made['recoveryCodes'] as List);
}

String _reportName(BuildContext context, String key) => context.value(key.toUpperCase().replaceAll('-', '_'));
