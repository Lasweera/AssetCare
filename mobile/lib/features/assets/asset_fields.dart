import 'package:flutter/widgets.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../app_state.dart';
import '../../core/api.dart';
import '../../core/cache.dart';
import '../common.dart';

/// The fields an edit on the phone may change.
const editable = [
  'name', 'categoryId', 'brand', 'manufacturer', 'model', 'serialNumber', 'barcode', 'sku', 'condition',
  'conditionLabel', 'status', 'description',
];

/// The category names, from the copy on this phone when there is no connection.
Future<Map<String, String>> categories(WidgetRef ref, String workspace) async {
  try {
    final read =
        await readThrough(ref.read(remoteProvider), ref.read(dbProvider), '/workspaces/$workspace/categories');
    return {for (final c in read.data as List) c['id'] as String: c['name'] as String};
  } on Offline {
    return const {};
  } on ApiError {
    return const {};
  }
}

List<Field> assetForm(BuildContext context,
    [Map<String, dynamic> asset = const {}, Map<String, String> kinds = const {}]) {
  final t = context.t;
  String? v(String key) => asset[key] as String?;
  return [
    Field('name', t.name, required: true, value: v('name')),
    if (kinds.isNotEmpty)
      Field('categoryId', t.category, options: [...kinds.keys], labels: kinds, value: v('categoryId')),
    Field('brand', t.brand, value: v('brand')),
    Field('manufacturer', t.manufacturer, value: v('manufacturer')),
    Field('model', t.model, value: v('model')),
    Field('serialNumber', t.serialNumber, value: v('serialNumber')),
    Field('barcode', t.barcode, value: v('barcode')),
    Field('sku', t.sku, value: v('sku')),
    Field('condition', t.condition, options: conditions, value: v('condition')),
    Field('conditionLabel', t.conditionWords, value: v('conditionLabel')),
    Field('status', t.status, options: statuses, value: v('status')),
    Field('description', t.description, lines: 3, value: v('description')),
  ];
}
