import 'package:flutter/material.dart';

import '../../core/api.dart';
import '../common.dart';
import 'resource_screen.dart';

const _warrantyTypes = ['MANUFACTURER', 'RETAILER', 'EXTENDED', 'SERVICE_CONTRACT', 'PARTS', 'LABOUR'];
const _shareable = ['PURCHASE', 'WARRANTY', 'REPAIR', 'MAINTENANCE', 'INSPECTION', 'COMPONENT', 'PHOTO'];

/// Adds or changes something from a form.
Act formAct(String label, List<Field> Function(Item? row) fields,
        Future<void> Function(Remote api, Item? row, Map<String, dynamic> values) save,
        {bool Function(Item)? when}) =>
    Act(label, (context, api, row) async {
      final values = await askFields(context, label, fields(row));
      if (values == null) return false;
      await save(api, row, values);
      return true;
    }, when: when);

Widget warrantiesScreen(BuildContext context, String asset) {
  final t = context.t;
  return ResourceScreen(
    title: t.warranties,
    path: '$asset/warranties',
    heading: (c, r) => r['name'] as String,
    detail: (c, r) => line([c.value(r['type']), r['provider'], r['endsOn'], c.value(r['state'])]),
    actions: [
      formAct(
          t.add,
          (_) => [
                Field('name', t.name, required: true),
                Field('type', t.type, options: _warrantyTypes, required: true),
                Field('provider', t.provider),
                Field('startsOn', t.starts, date: true),
                Field('endsOn', t.ends, date: true),
                Field('coverage', t.coverage, lines: 3),
              ],
          (api, _, v) => api.json('POST', '$asset/warranties', v)),
    ],
  );
}

Widget allWarrantiesScreen(BuildContext context, String workspace,
        {String? title, bool Function(Map<String, dynamic> warranty)? where}) =>
    ResourceScreen(
      title: title ?? context.t.warranties,
      path: '$workspace/warranties',
      rows: where == null ? null : (data) => (data as List).where((w) => where(w as Map<String, dynamic>)).toList(),
      heading: (c, r) => r['name'] as String,
      detail: (c, r) => line([r['assetName'], c.value(r['type']), r['endsOn'], c.value(r['state'])]),
    );

Widget purchasesScreen(BuildContext context, String asset) {
  final t = context.t;
  return ResourceScreen(
    title: t.purchases,
    path: '$asset/purchases',
    heading: (c, r) => line([r['vendor'], r['purchasedOn']]).isEmpty ? t.purchases : line([r['vendor'], r['purchasedOn']]),
    detail: (c, r) => line([r['price'] == null ? null : '${r['currency']} ${r['price']}', r['invoiceNumber']]),
    actions: [
      formAct(
          t.add,
          (_) => [
                Field('purchasedOn', t.date, date: true),
                Field('price', t.price, number: true),
                Field('currency', t.currency, value: 'LKR'),
                Field('vendor', t.vendor),
                Field('invoiceNumber', t.invoiceNumber),
              ],
          (api, _, v) => api.json('POST', '$asset/purchases', v)),
    ],
  );
}

Widget assignmentsScreen(BuildContext context, String workspace, String asset) {
  final t = context.t;
  return ResourceScreen(
    title: t.assignment,
    path: '$asset/assignments',
    heading: (c, r) => r['assigneeName'] as String? ?? '',
    detail: (c, r) => line([r['assignedAt']?.toString().substring(0, 10), r['dueBackOn'],
        r['returnedAt'] == null ? null : '${t.returned} ${r['returnedAt'].toString().substring(0, 10)}']),
    actions: [
      Act(t.checkOut, (context, api, _) async {
        final people = await api.json('GET', '$workspace/employees') as List;
        final groups = await api.json('GET', '$workspace/departments') as List;
        if (!context.mounted) return false;
        final values = await askFields(context, t.checkOut, [
          Field('memberId', t.person,
              options: [for (final p in people) p['memberId'] as String],
              labels: {for (final p in people) p['memberId'] as String: p['displayName'] as String}),
          Field('departmentId', t.team,
              options: [for (final g in groups) g['id'] as String],
              labels: {for (final g in groups) g['id'] as String: g['name'] as String}),
          Field('dueBackOn', t.dueBack, date: true),
          Field('note', t.note),
        ]);
        if (values == null) return false;
        await api.json('POST', '$asset/assignments', values);
        return true;
      }),
      formAct(
          t.checkIn,
          (_) => [Field('condition', t.condition, options: conditions, required: true), Field('note', t.note)],
          (api, _, v) => api.json('POST', '$asset/assignments/return', v)),
    ],
  );
}

Widget transfersScreen(BuildContext context, String asset) {
  final t = context.t;
  return ResourceScreen(
    title: t.transfer,
    path: '$asset/transfers',
    heading: (c, r) => r['recipientEmail'] as String,
    detail: (c, r) => c.value(r['status']),
    actions: [
      Act(t.startTransfer, (context, api, _) async {
        final documents = (await api.json('GET', '$asset/documents') as List).cast<Map<String, dynamic>>();
        final photos = {
          for (final d in documents)
            if (d['type'] == 'PHOTO') d['id'] as String: d['title'] as String,
        };
        if (!context.mounted) return false;
        final values = await askFields(context, t.startTransfer, [
          Field('recipientEmail', t.recipientEmail, required: true),
          Field('share', t.historyToPass, multi: true, options: _shareable),
          if (photos.isNotEmpty)
            Field('photoIds', t.onlyPhotos, multi: true, options: [...photos.keys], labels: photos),
        ]);
        if (values == null) return false;
        await api.json('POST', '$asset/transfers', values);
        return true;
      }),
    ],
    rowActions: [
      Act(t.cancel, (context, api, row) async {
        await api.json('POST', '$asset/transfers/${row!['id']}/cancel');
        return true;
      }, when: (r) => r['status'] == 'PENDING'),
    ],
  );
}
