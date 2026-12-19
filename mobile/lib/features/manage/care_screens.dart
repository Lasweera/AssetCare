import 'package:flutter/material.dart';
import 'package:go_router/go_router.dart';

import '../../core/api.dart';
import '../common.dart';
import 'asset_records.dart';
import 'resource_screen.dart';

const _scheduleKinds = ['ONE_TIME', 'DATE_RECURRING', 'USAGE_BASED', 'MANUAL_INSPECTION'];
const _costKinds = ['INSURANCE', 'RENTAL', 'DOWNTIME', 'PARTS', 'OTHER', 'RECOVERY'];
const _shared = ['brand', 'manufacturer', 'model', 'serialNumber', 'repairHistory', 'components'];

/// The same steps the server allows.
const _nextStatus = {
  'REPORTED': ['AWAITING_INSPECTION', 'DIAGNOSED', 'IN_PROGRESS', 'CANCELLED'],
  'AWAITING_INSPECTION': ['DIAGNOSED', 'CANCELLED'],
  'DIAGNOSED': ['AWAITING_APPROVAL', 'IN_PROGRESS', 'CANCELLED'],
  'AWAITING_APPROVAL': ['CANCELLED'],
  'IN_PROGRESS': ['AWAITING_PARTS', 'COMPLETED', 'CANCELLED'],
  'AWAITING_PARTS': ['IN_PROGRESS', 'CANCELLED'],
  'REJECTED': ['DIAGNOSED', 'CANCELLED'],
};

String _day(Object? value) => value == null ? '' : '$value'.substring(0, 10);

String _money(Object? amount, Object? currency) => amount == null ? '' : '$currency $amount';

/// Sends a change with no form to fill in.
Act _post(String label, String Function(Item row) path,
        {Object? Function()? body, bool Function(Item)? when, String? confirm}) =>
    Act(label, (context, api, row) async {
      await api.json('POST', path(row ?? const {}), body?.call());
      return true;
    }, when: when, confirm: confirm);

Widget plansScreen(BuildContext context, String asset) {
  final t = context.t;
  return ResourceScreen(
    title: t.schedules,
    path: '$asset/maintenance-plans',
    heading: (c, r) => r['title'] as String,
    detail: (c, r) => line([c.value(r['kind']), r['nextDueOn'], c.value(r['due'])]),
    actions: [
      formAct(
          t.add,
          (_) => [
                Field('title', t.title, required: true),
                Field('kind', t.type, options: _scheduleKinds, required: true, value: 'DATE_RECURRING'),
                Field('nextDueOn', t.nextDue, date: true),
                Field('intervalDays', t.everyDays, number: true),
                Field('usageUnit', t.usageUnit),
                Field('usageInterval', t.usageEvery, number: true),
              ],
          (api, _, v) => api.json('POST', '$asset/maintenance-plans', v)),
    ],
    rowActions: [
      formAct(
          t.markDone,
          (_) => [
                Field('description', t.workDone, lines: 3),
                Field('providerName', t.provider),
                Field('cost', t.cost, number: true),
                Field('currency', t.currency, value: 'LKR'),
                Field('usageValue', t.usageNow, number: true),
              ], (api, row, v) {
        if (v['cost'] == null) v.remove('currency');
        return api.json('POST', '$asset/maintenance-plans/${row!['id']}/complete',
            {...v, 'completedAt': DateTime.now().toUtc().toIso8601String()});
      }, when: (r) => r['active'] == true),
      _post(t.markMissed, (r) => '$asset/maintenance-plans/${r['id']}/miss',
          when: (r) => r['active'] == true, confirm: '${t.markMissed}?'),
    ],
  );
}

Widget workScreen(BuildContext context, String asset) => ResourceScreen(
      title: context.t.pastWork,
      path: '$asset/maintenance-records',
      heading: (c, r) => r['title'] as String,
      detail: (c, r) => line([
        c.value(r['status']),
        _day(r['completedAt'] ?? r['scheduledOn']),
        r['providerName'],
        _money(r['cost'], r['currency']),
      ]),
    );

/// Overdue and coming maintenance across the workspace; a row opens its asset.
/// Single assets opened to a member who does not see the whole register.
Widget sharedScreen(BuildContext context, String workspace) => ResourceScreen(
      title: context.t.openToYou,
      path: '$workspace/shared-assets',
      heading: (c, r) => r['name'] as String,
      detail: (c, r) => [r['brand'], r['model']].whereType<String>().join(' '),
      onTap: (context, row) => open(context, plansScreen(context, '$workspace/assets/${row['assetId']}')),
    );

Widget dueScreen(BuildContext context, String workspace, {int days = 365}) => ResourceScreen(
      title: context.t.maintenanceDue,
      path: '$workspace/maintenance?days=$days',
      heading: (c, r) => r['title'] as String,
      detail: (c, r) => line([r['nextDueOn'], c.value(r['due'])]),
      onTap: (c, r) => c.push('/assets/${r['assetId']}'),
    );

Widget repairsScreen(BuildContext context, String asset) {
  final t = context.t;
  String one(Item r) => '$asset/repairs/${r['id']}';
  bool waiting(Item r) => r['status'] == 'COMPLETED' && r['verification'] == 'PROVIDER_SUBMITTED';
  return ResourceScreen(
    title: t.repairs,
    path: '$asset/repairs',
    heading: (c, r) => r['issue'] as String,
    detail: (c, r) => line([
      c.value(r['status']),
      _day(r['reportedAt']),
      r['providerName'],
      r['diagnosis'],
      _money(r['totalCost'], r['currency']),
      c.value(r['verification']),
    ]),
    // A repair opens who has been invited to it.
    onTap: (c, r) => open(c, invitationsScreen(c, one(r))),
    actions: [
      formAct(
          t.add,
          (_) => [Field('issue', t.issue, required: true), Field('description', t.description, lines: 3)],
          (api, _, v) => api.json('POST', '$asset/repairs', v)),
    ],
    rowActions: [
      Act(t.changeStatus, (context, api, row) async {
        final values = await askFields(context, t.changeStatus,
            [Field('status', t.status, options: _nextStatus[row!['status']] ?? const [], required: true)]);
        if (values == null) return false;
        await api.json('POST', '${one(row)}/status', values);
        return true;
      }, when: (r) => _nextStatus.containsKey(r['status'])),
      _post(t.approve, (r) => '${one(r)}/approval',
          body: () => {'approved': true}, when: (r) => r['status'] == 'AWAITING_APPROVAL'),
      _post(t.reject, (r) => '${one(r)}/approval',
          body: () => {'approved': false}, when: (r) => r['status'] == 'AWAITING_APPROVAL', confirm: t.rejectConfirm),
      _post(t.accept, (r) => '${one(r)}/review', body: () => {'approved': true}, when: waiting),
      _post(t.sendBack, (r) => '${one(r)}/review',
          body: () => {'approved': false}, when: waiting, confirm: '${t.sendBack}?'),
      formAct(
          t.inviteProvider,
          (_) => [
                Field('providerEmail', t.providerEmail, required: true),
                Field('share', t.historyToPass, multi: true, options: _shared),
              ],
          (api, row, v) => api.json('POST', '${one(row!)}/invitations', v),
          when: (r) => r['status'] != 'COMPLETED' && r['status'] != 'CANCELLED'),
    ],
  );
}

Widget invitationsScreen(BuildContext context, String repair) {
  final t = context.t;
  return ResourceScreen(
    title: t.invitations,
    path: '$repair/invitations',
    heading: (c, r) => r['providerEmail'] as String,
    detail: (c, r) => line([c.value(r['status']), _day(r['expiresAt'])]),
    rowActions: [
      _post(t.revoke, (r) => '$repair/invitations/${r['id']}/revoke',
          when: (r) => r['live'] == true, confirm: '${t.revoke}?'),
    ],
  );
}

Widget openRepairsScreen(BuildContext context, String workspace) => ResourceScreen(
      title: context.t.repairs,
      path: '$workspace/repairs',
      heading: (c, r) => r['issue'] as String,
      detail: (c, r) => line([c.value(r['status']), _day(r['reportedAt']), r['providerName']]),
      onTap: (c, r) => c.push('/assets/${r['assetId']}'),
    );

Widget componentsScreen(BuildContext context, String asset) {
  final t = context.t;
  return ResourceScreen(
    title: t.components,
    path: '$asset/components',
    heading: (c, r) => r['name'] as String,
    detail: (c, r) => line([
      r['manufacturer'],
      r['model'],
      r['serialNumber'],
      c.value(r['condition']),
      r['installedOn'],
      if (r['removedOn'] != null) '${t.removed} ${r['removedOn']}',
    ]),
    actions: [
      formAct(
          t.add,
          (_) => [
                Field('name', t.name, required: true),
                Field('manufacturer', t.manufacturer),
                Field('model', t.model),
                Field('serialNumber', t.serialNumber),
                Field('condition', t.condition, options: conditions),
                Field('installedOn', t.date, date: true),
              ],
          (api, _, v) => api.json('POST', '$asset/components', {'component': v})),
    ],
    rowActions: [
      _post(t.remove, (r) => '$asset/components/${r['id']}/remove',
          body: () => <String, dynamic>{},
          when: (r) => r['current'] == true && r['fromPreviousOwner'] != true,
          confirm: '${t.remove}?'),
    ],
  );
}

Widget costsScreen(BuildContext context, String asset) {
  final t = context.t;
  return ResourceScreen(
    title: t.otherCosts,
    path: '$asset/costs',
    heading: (c, r) => _money(r['amount'], r['currency']),
    detail: (c, r) => line([c.value(r['kind']), r['incurredOn'], r['note']]),
    actions: [
      formAct(
          t.add,
          (_) => [
                Field('kind', t.type, options: _costKinds, required: true),
                Field('amount', t.cost, number: true, required: true),
                Field('currency', t.currency, value: 'LKR', required: true),
                Field('incurredOn', t.date, date: true, required: true),
                Field('note', t.note),
              ],
          (api, _, v) => api.json('POST', '$asset/costs', v)),
    ],
  );
}

Widget recallsScreen(BuildContext context, String workspace) {
  final t = context.t;
  return ResourceScreen(
    title: t.recalls,
    path: '$workspace/recalls/matches',
    heading: (c, r) => line([r['assetName'], r['title']]),
    detail: (c, r) => line([
      r['authority'],
      r['risk'],
      r['recommendedAction'],
      r['reason'],
      c.value(r['reviewStatus']),
      r['reviewNote'],
    ]),
    onTap: (c, r) => c.push('/assets/${r['assetId']}'),
    rowActions: [
      formAct(
          t.recordFinding,
          (_) => [
                Field('status', t.status, options: const ['REVIEWED', 'RESOLVED', 'NOT_AFFECTED'], required: true),
                Field('note', t.note, lines: 2),
              ],
          (api, row, v) => api.json('PUT', '$workspace/recalls/${row!['recallId']}/assets/${row['assetId']}', v)),
    ],
  );
}

/// Every suggestion says which rule produced it.
Widget insightsScreen(BuildContext context, String workspace) => ResourceScreen(
      title: context.t.insights,
      path: '$workspace/insights',
      heading: (c, r) => r['title'] as String,
      detail: (c, r) => [
        r['rule'],
        for (final a in r['assets'] as List) '• ${line([a['assetName'], a['detail']])}',
      ].join('\n'),
    );

Widget locationsScreen(BuildContext context, String workspace) {
  final t = context.t;
  return ResourceScreen(
    title: t.locations,
    path: '$workspace/locations',
    heading: (c, r) => r['name'] as String,
    detail: (c, r) => r['address'] as String? ?? '',
    actions: [
      formAct(t.add, (_) => [Field('name', t.name, required: true), Field('address', t.address)],
          (api, _, v) => api.json('POST', '$workspace/locations', v)),
    ],
  );
}

Widget movementsScreen(BuildContext context, String workspace, String asset) {
  final t = context.t;
  return ResourceScreen(
    title: t.movements,
    path: '$asset/movements',
    heading: (c, r) => [r['fromLocation'], r['toLocation']].nonNulls.join(' → '),
    detail: (c, r) => line([c.value(r['status']), _day(r['movedAt']), r['reason'], r['custodianName']]),
    actions: [
      Act(t.moveAsset, (context, api, _) async {
        final places = await api.json('GET', '$workspace/locations') as List;
        if (!context.mounted) return false;
        final values = await askFields(context, t.moveAsset, [
          Field('toLocationId', t.moveTo,
              required: true,
              options: [for (final p in places) p['id'] as String],
              labels: {for (final p in places) p['id'] as String: p['name'] as String}),
          Field('reason', t.reason),
        ]);
        if (values == null) return false;
        await api.json('POST', '$asset/movements', values);
        return true;
      }),
    ],
    rowActions: [
      _post(t.approve, (r) => '$workspace/movements/${r['id']}/decision',
          body: () => {'approved': true}, when: (r) => r['status'] == 'PENDING'),
      _post(t.reject, (r) => '$workspace/movements/${r['id']}/decision',
          body: () => {'approved': false}, when: (r) => r['status'] == 'PENDING', confirm: t.rejectConfirm),
    ],
  );
}

/// The service provider's side: repairs this person has been invited to.
Widget serviceJobsScreen(BuildContext context) {
  final t = context.t;
  return ResourceScreen(
    title: t.serviceJobs,
    path: '/service-jobs',
    heading: (c, r) => line([r['assetName'], r['issue']]),
    detail: (c, r) => line([r['ownerName'], c.value(r['status']), _day(r['expiresAt'])]),
    onTap: (c, r) {
      if (r['status'] == 'ACCEPTED') open(c, _jobScreen(c, r['invitationId'] as String));
    },
    rowActions: [
      _post(t.accept, (r) => '/service-jobs/${r['invitationId']}/accept', when: (r) => r['status'] == 'PENDING'),
      _post(t.reject, (r) => '/service-jobs/${r['invitationId']}/reject',
          when: (r) => r['status'] == 'PENDING', confirm: t.rejectConfirm),
    ],
  );
}

Widget _jobScreen(BuildContext context, String id) {
  final t = context.t;
  List<Field> money() => [
        Field('labourCost', t.labourCost, number: true),
        Field('partsCost', t.partsCost, number: true),
        Field('currency', t.currency, value: 'LKR'),
      ];
  Map<String, dynamic> amounts(Map<String, dynamic> v) =>
      {'labourCost': v.remove('labourCost'), 'partsCost': v.remove('partsCost'), 'currency': v.remove('currency')};
  return ResourceScreen(
    title: t.serviceJobs,
    path: '/service-jobs/$id',
    // One job, shown as a single card.
    rows: (data) => [data],
    heading: (c, r) => r['issue'] as String,
    detail: (c, r) {
      final asset = r['asset'] as Map<String, dynamic>;
      return [
        line([asset['name'], asset['brand'], asset['model'], asset['serialNumber']]),
        r['description'],
        c.value(r['status']),
        r['diagnosis'],
        for (final p in r['repairHistory'] as List) '• ${line([p['issue'], p['actions'], p['completedOn']])}',
        for (final p in r['components'] as List) '• ${line([p['name'], p['model']])}',
      ].where((s) => s != null && '$s'.isNotEmpty).join('\n');
    },
    actions: [
      formAct(
          t.sendDiagnosis,
          (_) => [
                Field('diagnosis', t.diagnosis, required: true, lines: 3),
                Field('providerName', t.provider, required: true),
                Field('technician', t.technician),
                ...money(),
              ],
          (api, _, v) => api.json('POST', '/service-jobs/$id/diagnosis', {'estimate': amounts(v), ...v})),
      formAct(t.completeJob, (_) => [Field('actions', t.workDone, required: true, lines: 3), ...money()],
          (api, _, v) => api.json('POST', '/service-jobs/$id/complete', {'cost': amounts(v), ...v})),
    ],
  );
}
