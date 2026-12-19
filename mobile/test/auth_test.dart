import 'dart:convert';
import 'dart:typed_data';

import 'package:assetcare/app_state.dart';
import 'package:assetcare/core/api.dart';
import 'package:assetcare/features/auth/register_screen.dart';
import 'package:assetcare/l10n/app_localizations.dart';
import 'package:dio/dio.dart';
import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_secure_storage/flutter_secure_storage.dart';
import 'package:flutter_test/flutter_test.dart';

/// Answers sign-in and registration, and remembers what was sent.
class FakeServer implements HttpClientAdapter {
  final sent = <String, dynamic>{};

  @override
  Future<ResponseBody> fetch(RequestOptions options, Stream<Uint8List>? requestStream, Future<void>? cancelFuture) async {
    sent[options.path] = jsonDecode(options.data as String);
    final reply = options.path == '/auth/register'
        ? {'message': 'Check your email to continue'}
        : {'accessToken': 'a', 'refreshToken': 'r'};
    return ResponseBody.fromString(jsonEncode(reply), 200, headers: {
      'content-type': ['application/json'],
    });
  }

  @override
  void close({bool force = false}) {}
}

void main() {
  late FakeServer server;
  Api api() => Api(dio: Dio()..httpClientAdapter = server)..language = () => 'en';

  setUp(() {
    server = FakeServer();
    FlutterSecureStorage.setMockInitialValues({});
  });

  test('a remembered sign-in is still there when the app opens again', () async {
    await api().signIn('a@example.test', 'password-123');
    expect(await api().hasSession, isTrue);
  });

  test('without remember me the sign-in lasts only while the app runs', () async {
    final running = api();
    await running.signIn('a@example.test', 'password-123');
    await running.signIn('a@example.test', 'password-123', remember: false);

    expect(await running.hasSession, isTrue);
    expect(await api().hasSession, isFalse);
  });

  testWidgets('sign up checks the form, then sends it', (tester) async {
    await tester.pumpWidget(ProviderScope(
        overrides: [apiProvider.overrideWithValue(api())],
        child: const MaterialApp(
            localizationsDelegates: AppLocalizations.localizationsDelegates,
            supportedLocales: AppLocalizations.supportedLocales,
            home: RegisterScreen())));
    final create = find.widgetWithText(FilledButton, 'Create account');
    await tester.ensureVisible(create);
    await tester.tap(create);
    await tester.pump();
    expect(server.sent, isEmpty);

    await tester.enterText(find.widgetWithText(TextFormField, 'Your name'), 'Sam');
    await tester.enterText(find.widgetWithText(TextFormField, 'Email'), 'sam@example.test');
    await tester.enterText(find.widgetWithText(TextFormField, 'Password'), 'password-123');
    await tester.ensureVisible(create);
    await tester.tap(create);
    await tester.pumpAndSettle();

    expect(server.sent['/auth/register'],
        {'displayName': 'Sam', 'email': 'sam@example.test', 'password': 'password-123'});
    expect(find.text('Check your email to continue'), findsOneWidget);
  });
}
