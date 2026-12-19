import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../app_state.dart';
import '../../theme.dart';
import '../common.dart';

class RegisterScreen extends ConsumerStatefulWidget {
  const RegisterScreen({super.key});

  @override
  ConsumerState<RegisterScreen> createState() => _RegisterScreenState();
}

class _RegisterScreenState extends ConsumerState<RegisterScreen> {
  final _form = GlobalKey<FormState>();
  final _name = TextEditingController();
  final _email = TextEditingController();
  final _password = TextEditingController();
  bool _hidden = true;
  bool _busy = false;
  String? _error;

  /// What the server said once it accepted the form.
  String? _done;

  @override
  void dispose() {
    _name.dispose();
    _email.dispose();
    _password.dispose();
    super.dispose();
  }

  Future<void> _create() async {
    if (_busy || !_form.currentState!.validate()) return;
    setState(() {
      _busy = true;
      _error = null;
    });
    try {
      final message =
          await ref.read(apiProvider).register(_name.text.trim(), _email.text.trim(), _password.text);
      if (mounted) setState(() => _done = message);
    } catch (e) {
      if (mounted) setState(() => _error = '$e');
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  String? _required(String? v) => (v ?? '').trim().isEmpty ? context.t.required : null;

  @override
  Widget build(BuildContext context) => Scaffold(
        appBar: AppBar(title: Text(context.t.createAccount)),
        body: SafeArea(
          child: Center(
            child: SingleChildScrollView(
              padding: const EdgeInsets.all(24),
              child: ConstrainedBox(
                constraints: const BoxConstraints(maxWidth: 420),
                child: Form(
                  key: _form,
                  child: Column(
                    crossAxisAlignment: CrossAxisAlignment.stretch,
                    spacing: 12,
                    children: [
                      const BrandMark(),
                      if (_done != null) ...[
                        Semantics(
                            liveRegion: true,
                            child: Text(_done!, style: Theme.of(context).textTheme.titleMedium)),
                        FilledButton(onPressed: () => Navigator.of(context).pop(), child: Text(context.t.signIn)),
                      ] else ...[
                        TextFormField(
                            controller: _name,
                            maxLength: 80,
                            textCapitalization: TextCapitalization.words,
                            autofillHints: const [AutofillHints.name],
                            decoration: InputDecoration(labelText: context.t.yourName, counterText: ''),
                            validator: _required),
                        TextFormField(
                            controller: _email,
                            keyboardType: TextInputType.emailAddress,
                            autofillHints: const [AutofillHints.email],
                            decoration: InputDecoration(labelText: context.t.email),
                            validator: (v) =>
                                _required(v) ??
                                (RegExp(r'^[^@\s]+@[^@\s]+$').hasMatch(v!.trim()) ? null : context.t.invalidEmail)),
                        TextFormField(
                            controller: _password,
                            obscureText: _hidden,
                            maxLength: 128,
                            autofillHints: const [AutofillHints.newPassword],
                            decoration: InputDecoration(
                                labelText: context.t.password,
                                helperText: context.t.passwordRule,
                                counterText: '',
                                suffixIcon: IconButton(
                                    tooltip: _hidden ? context.t.showPassword : context.t.hidePassword,
                                    icon: Icon(_hidden ? Icons.visibility_outlined : Icons.visibility_off_outlined),
                                    onPressed: () => setState(() => _hidden = !_hidden))),
                            validator: (v) => (v ?? '').length < 10 ? context.t.passwordRule : null,
                            onFieldSubmitted: (_) => _create()),
                        if (_error != null)
                          Semantics(
                              liveRegion: true,
                              child: Text(_error!, style: TextStyle(color: Theme.of(context).colorScheme.error))),
                        FilledButton(onPressed: _busy ? null : _create, child: Text(context.t.createAccount)),
                      ],
                    ],
                  ),
                ),
              ),
            ),
          ),
        ),
      );
}
