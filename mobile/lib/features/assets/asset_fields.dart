import 'package:flutter/widgets.dart';

import '../common.dart';

List<Field> assetForm(BuildContext context, [Map<String, dynamic> asset = const {}]) {
  final t = context.t;
  String? v(String key) => asset[key] as String?;
  return [
    Field('name', t.name, required: true, value: v('name')),
    Field('brand', t.brand, value: v('brand')),
    Field('model', t.model, value: v('model')),
    Field('serialNumber', t.serialNumber, value: v('serialNumber')),
    Field('barcode', t.barcode, value: v('barcode')),
    Field('condition', t.condition, options: conditions, value: v('condition')),
    Field('status', t.status, options: statuses, value: v('status')),
    Field('description', t.description, lines: 3, value: v('description')),
  ];
}
