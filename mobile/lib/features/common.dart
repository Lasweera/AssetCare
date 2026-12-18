import 'package:flutter/material.dart';

import '../l10n/app_localizations.dart';

extension Texts on BuildContext {
  AppLocalizations get t => AppLocalizations.of(this);
  void say(String message) => ScaffoldMessenger.of(this).showSnackBar(SnackBar(content: Text(message)));
}

/// UNDER_REPAIR -> Under repair
String words(Object? value) {
  final text = '${value ?? ''}'.replaceAll('_', ' ').toLowerCase();
  return text.isEmpty ? '' : text[0].toUpperCase() + text.substring(1);
}

const conditions = ['NEW', 'EXCELLENT', 'GOOD', 'FAIR', 'POOR', 'DAMAGED', 'NON_FUNCTIONAL'];
const statuses = ['ACTIVE', 'IN_USE', 'AVAILABLE', 'UNDER_MAINTENANCE', 'UNDER_REPAIR', 'DAMAGED', 'LOST', 'STOLEN', 'SOLD', 'DISPOSED'];

class Field {
  const Field(this.key, this.label, {this.required = false, this.number = false, this.lines = 1, this.options, this.value});
  final String key;
  final String label;
  final bool required;
  final bool number;
  final int lines;
  final List<String>? options;
  final String? value;
}

/// One form for every capture screen. Returns the filled-in values, or null if closed.
Future<Map<String, dynamic>?> askFields(BuildContext context, String title, List<Field> fields) =>
    Navigator.of(context).push<Map<String, dynamic>>(
        MaterialPageRoute(fullscreenDialog: true, builder: (_) => _FormScreen(title, fields)));

class _FormScreen extends StatefulWidget {
  const _FormScreen(this.title, this.fields);
  final String title;
  final List<Field> fields;

  @override
  State<_FormScreen> createState() => _FormScreenState();
}

class _FormScreenState extends State<_FormScreen> {
  final _form = GlobalKey<FormState>();
  late final Map<String, String?> _values = {for (final f in widget.fields) f.key: f.value};

  void _submit() {
    if (!_form.currentState!.validate()) return;
    Navigator.of(context).pop(<String, dynamic>{
      for (final f in widget.fields)
        if ((_values[f.key]?.trim() ?? '').isNotEmpty)
          f.key: f.number ? num.tryParse(_values[f.key]!.trim()) : _values[f.key]!.trim(),
    });
  }

  String? _check(Field field, String? value) {
    final text = value?.trim() ?? '';
    if (field.required && text.isEmpty) return context.t.required;
    if (field.number && text.isNotEmpty && num.tryParse(text) == null) return '123';
    return null;
  }

  @override
  Widget build(BuildContext context) => Scaffold(
        appBar: AppBar(title: Text(widget.title)),
        body: Form(
          key: _form,
          child: SingleChildScrollView(
            padding: const EdgeInsets.all(16),
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.stretch,
              spacing: 12,
              children: [
                for (final f in widget.fields)
                  if (f.options != null)
                    DropdownButtonFormField<String>(
                      initialValue: f.options!.contains(f.value) ? f.value : null,
                      decoration: InputDecoration(labelText: f.label),
                      items: [for (final o in f.options!) DropdownMenuItem(value: o, child: Text(words(o)))],
                      onChanged: (v) => _values[f.key] = v,
                      validator: (v) => _check(f, v),
                    )
                  else
                    TextFormField(
                      initialValue: f.value,
                      decoration: InputDecoration(labelText: f.label),
                      minLines: f.lines,
                      maxLines: f.lines,
                      keyboardType: f.number ? const TextInputType.numberWithOptions(decimal: true) : null,
                      onChanged: (v) => _values[f.key] = v,
                      validator: (v) => _check(f, v),
                    ),
                FilledButton(onPressed: _submit, child: Text(context.t.save)),
              ],
            ),
          ),
        ),
      );
}
