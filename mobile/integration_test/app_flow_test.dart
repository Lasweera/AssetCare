import 'dart:convert';
import 'dart:typed_data';

import 'package:assetcare/app_state.dart';
import 'package:assetcare/core/api.dart';
import 'package:assetcare/core/db.dart';
import 'package:assetcare/main.dart';
import 'package:dio/dio.dart';
import 'package:drift/native.dart';
import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_secure_storage/flutter_secure_storage.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:integration_test/integration_test.dart';

/// The whole app on a device, against a server that lives in this file.
class FakeServer implements HttpClientAdapter {
  final requests = <Map<String, dynamic>>[];

  @override
  Future<ResponseBody> fetch(RequestOptions options, Stream<Uint8List>? requestStream, Future<void>? cancelFuture) async {
    final path = options.uri.path.replaceFirst('/api/v1', '');
    Object? data = const [];
    var status = 200;
    if (path == '/auth/login') {
      data = {'accessToken': 'a', 'refreshToken': 'r'};
    } else if (path == '/workspaces') {
      data = [{'id': 'w', 'name': 'Personal', 'type': 'PERSONAL', 'role': 'OWNER'}];
    } else if (path == '/support') {
      if (options.method == 'POST') {
        requests.add({...jsonDecode(options.data as String) as Map<String, dynamic>, 'status': 'OPEN'});
        status = 201;
      }
      data = requests;
    } else if (path.endsWith('/assets')) {
      data = {'items': const [], 'total': 0};
    } else if (!path.endsWith('/warranties') && !path.endsWith('/maintenance')) {
      status = 404;
      data = {'detail': 'Not found'};
    }
    return ResponseBody.fromString(jsonEncode(data), status, headers: {
      Headers.contentTypeHeader: [Headers.jsonContentType],
    });
  }

  @override
  void close({bool force = false}) {}
}

void main() {
  IntegrationTestWidgetsFlutterBinding.ensureInitialized();

  testWidgets('sign in, open help and send a request', (tester) async {
    // Nothing on the device is read or changed.
    FlutterSecureStorage.setMockInitialValues({});
    final server = FakeServer();
    final db = AppDatabase(NativeDatabase.memory());
    addTearDown(db.close);
    await tester.pumpWidget(ProviderScope(overrides: [
      dbProvider.overrideWithValue(db),
      apiProvider.overrideWith((ref) => Api(dio: Dio()..httpClientAdapter = server)),
    ], child: const AssetCareApp()));

    Future<void> settle() => tester.pumpAndSettle(const Duration(milliseconds: 200));
    await settle();
    await tester.enterText(find.widgetWithText(TextFormField, 'Email'), 'someone@example.test');
    await tester.enterText(find.widgetWithText(TextFormField, 'Password'), 'a-test-password');
    await tester.tap(find.widgetWithText(FilledButton, 'Sign in'));
    await settle();

    await tester.tap(find.text('Profile'));
    await settle();
    await tester.scrollUntilVisible(find.text('Help and reports'), 200);
    await tester.tap(find.text('Help and reports'));
    await settle();
    await tester.tap(find.text('Ask or report'));
    await settle();
    await tester.enterText(find.widgetWithText(TextFormField, 'Subject'), 'Cannot print');
    await tester.enterText(find.widgetWithText(TextFormField, 'Message'), 'The label is cut off');
    FocusManager.instance.primaryFocus?.unfocus();
    await settle();
    await tester.tap(find.widgetWithText(FilledButton, 'Save'));
    await settle();

    expect(server.requests.single['subject'], 'Cannot print');
    expect(find.text('Cannot print'), findsOneWidget);
  });
}
