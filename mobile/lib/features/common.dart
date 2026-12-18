import 'package:flutter/material.dart';

import '../l10n/values.g.dart';
import '../l10n/app_localizations.dart';

extension Texts on BuildContext {
  AppLocalizations get t => AppLocalizations.of(this);
  /// A status or other server value, in words.
  String value(Object? code) {
    final english = words(code);
    final at = ['si', 'ta'].indexOf(Localizations.localeOf(this).languageCode);
    return at < 0 ? english : translatedValues[english]?[at] ?? english;
  }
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
  const Field(this.key, this.label,
      {this.required = false,
      this.number = false,
      this.date = false,
      this.secret = false,
      this.multi = false,
      this.lines = 1,
      this.options,
      this.labels,
      this.value});
  final String key;
  final String label;
  final bool required;
  final bool number;
  final bool date;
  final bool secret;

  /// Several of [options]; the value is a list.
  final bool multi;

  /// What to show for each option, when the option itself is an id.
  final Map<String, String>? labels;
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
  late final Map<String, Set<String>> _chosen = {
    for (final f in widget.fields)
      if (f.multi) f.key: {...?f.value?.split(',')},
  };
  late final Map<String, TextEditingController> _dates = {
    for (final f in widget.fields)
      if (f.date) f.key: TextEditingController(text: f.value),
  };

  @override
  void dispose() {
    for (final controller in _dates.values) {
      controller.dispose();
    }
    super.dispose();
  }

  Future<void> _pick(Field field) async {
    final picked = await showDatePicker(
        context: context,
        initialDate: DateTime.tryParse(_values[field.key] ?? '') ?? DateTime.now(),
        firstDate: DateTime(1980),
        lastDate: DateTime(2100));
    if (picked == null) return;
    final text = picked.toIso8601String().substring(0, 10);
    _dates[field.key]!.text = text;
    _values[field.key] = text;
  }

  void _submit() {
    if (!_form.currentState!.validate()) return;
    Navigator.of(context).pop(<String, dynamic>{
      for (final f in widget.fields)
        if (f.multi)
          f.key: _chosen[f.key]!.toList()
        else if ((_values[f.key]?.trim() ?? '').isNotEmpty)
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
                  if (f.multi)
                    Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                      Text(f.label),
                      Wrap(spacing: 8, children: [
                        for (final o in f.options!)
                          FilterChip(
                            label: Text(f.labels?[o] ?? context.value(o)),
                            selected: _chosen[f.key]!.contains(o),
                            onSelected: (on) =>
                                setState(() => on ? _chosen[f.key]!.add(o) : _chosen[f.key]!.remove(o)),
                          ),
                      ]),
                    ])
                  else if (f.date)
                    TextFormField(
                      controller: _dates[f.key],
                      readOnly: true,
                      decoration: InputDecoration(labelText: f.label, suffixIcon: const Icon(Icons.calendar_today)),
                      onTap: () => _pick(f),
                      validator: (v) => _check(f, v),
                    )
                  else if (f.options != null)
                    DropdownButtonFormField<String>(
                      initialValue: f.options!.contains(f.value) ? f.value : null,
                      decoration: InputDecoration(labelText: f.label),
                      isExpanded: true,
                      items: [
                        for (final o in f.options!)
                          DropdownMenuItem(value: o, child: Text(f.labels?[o] ?? context.value(o))),
                      ],
                      onChanged: (v) => _values[f.key] = v,
                      validator: (v) => _check(f, v),
                    )
                  else
                    TextFormField(
                      initialValue: f.value,
                      decoration: InputDecoration(labelText: f.label),
                      obscureText: f.secret,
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
