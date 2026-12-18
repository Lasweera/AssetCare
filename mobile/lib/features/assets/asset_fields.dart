import 'package:flutter/widgets.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../app_state.dart';
import '../../core/api.dart';
import '../../core/cache.dart';
import '../common.dart';

/// The fields an edit on the phone may change.
const editable = [
  'name', 'categoryId', 'brand', 'manufacturer', 'model', 'serialNumber', 'barcode', 'sku', 'condition',
  'conditionLabel', 'status', 'description', 'assetType', 'acquisitionMethod', 'ownershipStatus', 'statusLabel',
  'customFields',
];

const _acquired = ['PURCHASED', 'GIFT', 'INHERITED', 'BUILT', 'LEASED', 'RENTED', 'OTHER'];
const _owned = ['OWNED', 'FINANCED', 'LEASED', 'RENTED', 'BORROWED'];

/// The category names, from the copy on this phone when there is no connection.
Future<Map<String, String>> categories(WidgetRef ref, String workspace) async {
  try {
    final read =
        await readThrough(ref.read(remoteProvider), ref.read(dbProvider), '/workspaces/$workspace/categories');
    final all = (read.data as List).cast<Map<String, dynamic>>();
    final names = {for (final c in all) c['id'] as String: c['name'] as String};
    return {
      for (final c in all)
        c['id'] as String:
            names[c['parentId']] == null ? c['name'] as String : '${names[c['parentId']]} › ${c['name']}',
    };
  } on Offline {
    return const {};
  } on ApiError {
    return const {};
  }
}

/// The workspace's own status names, from the copy on this phone when there is no connection.
Future<List<String>> ownStatuses(WidgetRef ref, String workspace) async {
  try {
    final read = await readThrough(ref.read(remoteProvider), ref.read(dbProvider), '/workspaces/$workspace/statuses');
    return [for (final s in read.data as List) s['name'] as String];
  } on Offline {
    return const [];
  } on ApiError {
    return const [];
  }
}

/// Own fields are typed one to a line, as "Name: value".
Map<String, dynamic> assetValues(Map<String, dynamic> values) {
  final fields = <String, dynamic>{};
  for (final line in '${values['customFields'] ?? ''}'.split('\n')) {
    final at = line.indexOf(':');
    final name = at < 1 ? '' : line.substring(0, at).trim();
    if (name.isNotEmpty) fields[name] = line.substring(at + 1).trim();
  }
  return {...values, 'customFields': fields};
}

List<Field> assetForm(BuildContext context,
    [Map<String, dynamic> asset = const {}, Map<String, String> kinds = const {}, List<String> own = const []]) {
  final t = context.t;
  String? v(String key) => asset[key] as String?;
  return [
    Field('name', t.name, required: true, value: v('name')),
    if (kinds.isNotEmpty)
      Field('categoryId', t.category, options: [...kinds.keys], labels: kinds, value: v('categoryId')),
    Field('assetType', t.assetType, value: v('assetType')),
    Field('brand', t.brand, value: v('brand')),
    Field('manufacturer', t.manufacturer, value: v('manufacturer')),
    Field('model', t.model, value: v('model')),
    Field('serialNumber', t.serialNumber, value: v('serialNumber')),
    Field('barcode', t.barcode, value: v('barcode')),
    Field('sku', t.sku, value: v('sku')),
    Field('condition', t.condition, options: conditions, value: v('condition')),
    Field('conditionLabel', t.conditionWords, value: v('conditionLabel')),
    Field('status', t.status, options: statuses, value: v('status')),
    if (own.isNotEmpty)
      Field('statusLabel', t.ownStatus, options: own, labels: {for (final s in own) s: s}, value: v('statusLabel')),
    Field('acquisitionMethod', t.acquired, options: _acquired, value: v('acquisitionMethod')),
    Field('ownershipStatus', t.ownership, options: _owned, value: v('ownershipStatus')),
    Field('customFields', t.ownFields,
        lines: 3,
        value: ((asset['customFields'] as Map?) ?? const {}).entries.map((e) => '${e.key}: ${e.value}').join('\n')),
    Field('description', t.description, lines: 3, value: v('description')),
  ];
}
