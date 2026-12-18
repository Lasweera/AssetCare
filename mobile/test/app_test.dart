import 'package:assetcare/features/auth/login_screen.dart';
import 'package:assetcare/features/scan/scan_screen.dart';
import 'package:assetcare/l10n/app_localizations.dart';
import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';

void main() {
  test('only our labels give a token', () {
    expect(labelToken('https://assetcare.example/p/abc123'), 'abc123');
    expect(labelToken('4790000000012'), isNull);
  });

  testWidgets('sign in asks for both fields before doing anything', (tester) async {
    await tester.pumpWidget(const ProviderScope(
        child: MaterialApp(
            localizationsDelegates: AppLocalizations.localizationsDelegates,
            supportedLocales: AppLocalizations.supportedLocales,
            home: LoginScreen())));
    await tester.tap(find.widgetWithText(FilledButton, 'Sign in'));
    await tester.pump();

    expect(find.text('Required'), findsNWidgets(2));
  });
}
