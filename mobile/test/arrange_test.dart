import 'package:assetcare/features/home/arrange.dart';
import 'package:assetcare/l10n/app_localizations.dart';
import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';

void main() {
  test('new sections are added after the saved ones', () {
    expect(writeLayout(readLayout('added,-activity', ['activity', 'added', 'frequent'])), 'added,-activity,frequent');
  });

  testWidgets('hiding a section keeps the ones only the web has where they were', (tester) async {
    String? saved;
    await tester.pumpWidget(MaterialApp(
        localizationsDelegates: AppLocalizations.localizationsDelegates,
        supportedLocales: AppLocalizations.supportedLocales,
        home: Builder(
            builder: (context) => TextButton(
                onPressed: () async => saved = await Navigator.of(context).push<String>(MaterialPageRoute(
                    builder: (_) => const ArrangeHome(
                        saved: 'added,money,activity', names: {'activity': 'Activity', 'added': 'Added'}))),
                child: const Text('open')))));
    await tester.tap(find.text('open'));
    await tester.pumpAndSettle();

    await tester.tap(find.widgetWithText(SwitchListTile, 'Activity'));
    await tester.tap(find.text('Save'));
    await tester.pumpAndSettle();

    expect(saved, 'added,money,-activity');
  });
}
