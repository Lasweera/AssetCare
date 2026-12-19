import 'dart:convert';

import 'package:assetcare/app_state.dart';
import 'package:assetcare/core/api.dart';
import 'package:assetcare/core/db.dart';
import 'package:assetcare/features/manage/help_screen.dart';
import 'package:assetcare/l10n/app_localizations.dart';
import 'package:drift/native.dart';
import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';

/// Holds support requests in memory, as the server would.
class FakeRemote implements Remote {
  final requests = <Map<String, dynamic>>[];
  bool offline = false;

  @override
  Future<Reply> send(String method, String path, {String? body, String? key, String? filePath}) async {
    if (offline) throw Offline();
    if (method == 'POST') {
      requests.add({...jsonDecode(body!) as Map<String, dynamic>, 'status': 'OPEN', 'reply': null});
      return const Reply(201, null);
    }
    return Reply(200, [...requests]);
  }
}

void main() {
  late AppDatabase db;
  late FakeRemote remote;

  setUp(() {
    db = AppDatabase(NativeDatabase.memory());
    remote = FakeRemote();
  });
  tearDown(() => db.close());

  Widget app() => ProviderScope(
        overrides: [dbProvider.overrideWithValue(db), remoteProvider.overrideWithValue(remote)],
        child: MaterialApp(
            localizationsDelegates: AppLocalizations.localizationsDelegates,
            supportedLocales: AppLocalizations.supportedLocales,
            home: Builder(builder: helpScreen)),
      );

  testWidgets('a request is not sent until it says something, then it is listed', (tester) async {
    await tester.pumpWidget(app());
    await tester.pumpAndSettle();
    expect(find.text('Nothing here yet.'), findsOneWidget);

    await tester.tap(find.text('Ask or report'));
    await tester.pumpAndSettle();
    await tester.tap(find.widgetWithText(FilledButton, 'Save'));
    await tester.pump();
    expect(find.text('Required'), findsNWidgets(2));
    expect(remote.requests, isEmpty);

    await tester.enterText(find.widgetWithText(TextFormField, 'Subject'), 'Cannot print');
    await tester.enterText(find.widgetWithText(TextFormField, 'Message'), 'The label is cut off');
    await tester.tap(find.widgetWithText(FilledButton, 'Save'));
    await tester.pumpAndSettle();

    expect(remote.requests.single['kind'], 'SUPPORT');
    expect(find.text('Cannot print'), findsOneWidget);
  });

  testWidgets('without a connection the saved copy is shown and says so', (tester) async {
    remote.requests.add({'subject': 'Earlier', 'message': 'x', 'status': 'RESOLVED', 'reply': 'Done'});
    await tester.pumpWidget(app());
    await tester.pumpAndSettle();

    remote.offline = true;
    await tester.pumpWidget(const SizedBox());
    await tester.pumpWidget(app());
    await tester.pumpAndSettle();

    expect(find.text('Earlier'), findsOneWidget);
    expect(find.byIcon(Icons.cloud_off), findsOneWidget);
  });
}
