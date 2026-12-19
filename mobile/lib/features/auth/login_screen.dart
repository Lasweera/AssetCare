import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../app_state.dart';
import '../../theme.dart';
import '../common.dart';
import 'register_screen.dart';

class LoginScreen extends ConsumerStatefulWidget {
  const LoginScreen({super.key});

  @override
  ConsumerState<LoginScreen> createState() => _LoginScreenState();
}

class _LoginScreenState extends ConsumerState<LoginScreen> {
  final _form = GlobalKey<FormState>();
  final _email = TextEditingController();
  final _password = TextEditingController();
  final _code = TextEditingController();
  bool _needsCode = false;
  bool _remember = true;
  String? _error;
  bool _busy = false;

  @override
  void dispose() {
    _email.dispose();
    _password.dispose();
    _code.dispose();
    super.dispose();
  }

  Future<void> _signIn() async {
    if (!_form.currentState!.validate()) return;
    setState(() {
      _busy = true;
      _error = null;
    });
    try {
      final code = _code.text.trim();
      await ref
          .read(sessionProvider.notifier)
          .signIn(_email.text, _password.text, code: code.isEmpty ? null : code, remember: _remember);
    } catch (e) {
      if (mounted) {
        setState(() {
          _error = '$e';
          _needsCode = _needsCode || '$e'.contains('authenticator code');
        });
      }
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  String? _required(String? v) => (v ?? '').isEmpty ? context.t.required : null;

  @override
  Widget build(BuildContext context) => Scaffold(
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
                      Text('AssetCare', style: Theme.of(context).textTheme.headlineMedium),
                      Text(context.t.tagline),
                      TextFormField(
                          controller: _email,
                          keyboardType: TextInputType.emailAddress,
                          autofillHints: const [AutofillHints.email],
                          decoration: InputDecoration(labelText: context.t.email),
                          validator: _required),
                      TextFormField(
                          controller: _password,
                          obscureText: true,
                          autofillHints: const [AutofillHints.password],
                          decoration: InputDecoration(labelText: context.t.password),
                          validator: _required,
                          onFieldSubmitted: (_) => _signIn()),
                      if (_needsCode)
                        TextFormField(
                            controller: _code,
                            autofillHints: const [AutofillHints.oneTimeCode],
                            decoration: InputDecoration(labelText: context.t.authenticatorCode),
                            validator: _required),
                      CheckboxListTile(
                          value: _remember,
                          onChanged: (v) => setState(() => _remember = v!),
                          title: Text(context.t.rememberMe),
                          controlAffinity: ListTileControlAffinity.leading,
                          contentPadding: EdgeInsets.zero),
                      if (_error != null)
                        Semantics(
                            liveRegion: true,
                            child: Text(_error!, style: TextStyle(color: Theme.of(context).colorScheme.error))),
                      FilledButton(onPressed: _busy ? null : _signIn, child: Text(context.t.signIn)),
                      TextButton(
                          onPressed: () => Navigator.of(context)
                              .push(MaterialPageRoute<void>(builder: (_) => const RegisterScreen())),
                          child: Text(context.t.createAccount)),
                    ],
                  ),
                ),
              ),
            ),
          ),
        ),
      );
}
