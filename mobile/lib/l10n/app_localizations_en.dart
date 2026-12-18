// ignore: unused_import
import 'package:intl/intl.dart' as intl;
import 'app_localizations.dart';

// ignore_for_file: type=lint

/// The translations for English (`en`).
class AppLocalizationsEn extends AppLocalizations {
  AppLocalizationsEn([String locale = 'en']) : super(locale);

  @override
  String get tagline => 'Your assets. Their complete history.';

  @override
  String get email => 'Email';

  @override
  String get password => 'Password';

  @override
  String get signIn => 'Sign in';

  @override
  String get signOut => 'Sign out';

  @override
  String get registerHint =>
      'Create your account on the AssetCare website, then sign in here.';

  @override
  String get required => 'Required';

  @override
  String get assets => 'Assets';

  @override
  String get scan => 'Scan';

  @override
  String get alerts => 'Alerts';

  @override
  String get sync => 'Sync';

  @override
  String get search => 'Search name, brand, serial or code';

  @override
  String get noAssets =>
      'No assets yet. Add the first thing you want to keep a history for.';

  @override
  String get noMatch => 'Nothing matches.';

  @override
  String get addAsset => 'Add asset';

  @override
  String get editAsset => 'Edit asset';

  @override
  String get name => 'Name';

  @override
  String get brand => 'Brand';

  @override
  String get model => 'Model';

  @override
  String get serialNumber => 'Serial number';

  @override
  String get barcode => 'Barcode';

  @override
  String get condition => 'Condition';

  @override
  String get status => 'Status';

  @override
  String get description => 'Description';

  @override
  String get save => 'Save';

  @override
  String get cancel => 'Cancel';

  @override
  String get savedOffline =>
      'Saved on this phone. It will be sent when there is a connection.';

  @override
  String get notSynced => 'Not sent yet';

  @override
  String get recordMaintenance => 'Record maintenance';

  @override
  String get reportDamage => 'Report damage';

  @override
  String get inspect => 'Inspect';

  @override
  String get addPhoto => 'Take photo';

  @override
  String get addDocument => 'Add document';

  @override
  String get title => 'Title';

  @override
  String get workDone => 'What was done';

  @override
  String get cost => 'Cost';

  @override
  String get currency => 'Currency';

  @override
  String get provider => 'Service provider';

  @override
  String get issue => 'What is wrong?';

  @override
  String get observations => 'Observations';

  @override
  String get defects => 'Defects';

  @override
  String get history => 'History';

  @override
  String get historyOffline => 'History needs a connection.';

  @override
  String get qrCode => 'QR label';

  @override
  String get needsConnection => 'This needs a connection.';

  @override
  String get enterCode => 'Or type an AssetCare code, barcode or serial number';

  @override
  String get notFound => 'No asset matches that here.';

  @override
  String get noAlerts => 'No reminders.';

  @override
  String get queueEmpty => 'Everything has been sent.';

  @override
  String get syncNow => 'Sync now';

  @override
  String get retry => 'Send again';

  @override
  String get discard => 'Discard';

  @override
  String get conflict =>
      'Changed elsewhere. Sending again keeps your edits on top of the newer version.';

  @override
  String get workspace => 'Workspace';

  @override
  String get signOutPending =>
      'Changes not yet sent will be lost. Sign out anyway?';
}
