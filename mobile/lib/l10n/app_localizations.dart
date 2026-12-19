import 'dart:async';

import 'package:flutter/foundation.dart';
import 'package:flutter/widgets.dart';
import 'package:flutter_localizations/flutter_localizations.dart';
import 'package:intl/intl.dart' as intl;

import 'app_localizations_en.dart';
import 'app_localizations_si.dart';
import 'app_localizations_ta.dart';

// ignore_for_file: type=lint

/// Callers can lookup localized strings with an instance of AppLocalizations
/// returned by `AppLocalizations.of(context)`.
///
/// Applications need to include `AppLocalizations.delegate()` in their app's
/// `localizationDelegates` list, and the locales they support in the app's
/// `supportedLocales` list. For example:
///
/// ```dart
/// import 'l10n/app_localizations.dart';
///
/// return MaterialApp(
///   localizationsDelegates: AppLocalizations.localizationsDelegates,
///   supportedLocales: AppLocalizations.supportedLocales,
///   home: MyApplicationHome(),
/// );
/// ```
///
/// ## Update pubspec.yaml
///
/// Please make sure to update your pubspec.yaml to include the following
/// packages:
///
/// ```yaml
/// dependencies:
///   # Internationalization support.
///   flutter_localizations:
///     sdk: flutter
///   intl: any # Use the pinned version from flutter_localizations
///
///   # Rest of dependencies
/// ```
///
/// ## iOS Applications
///
/// iOS applications define key application metadata, including supported
/// locales, in an Info.plist file that is built into the application bundle.
/// To configure the locales supported by your app, you’ll need to edit this
/// file.
///
/// First, open your project’s ios/Runner.xcworkspace Xcode workspace file.
/// Then, in the Project Navigator, open the Info.plist file under the Runner
/// project’s Runner folder.
///
/// Next, select the Information Property List item, select Add Item from the
/// Editor menu, then select Localizations from the pop-up menu.
///
/// Select and expand the newly-created Localizations item then, for each
/// locale your application supports, add a new item and select the locale
/// you wish to add from the pop-up menu in the Value field. This list should
/// be consistent with the languages listed in the AppLocalizations.supportedLocales
/// property.
abstract class AppLocalizations {
  AppLocalizations(String locale)
    : localeName = intl.Intl.canonicalizedLocale(locale.toString());

  final String localeName;

  static AppLocalizations of(BuildContext context) {
    return Localizations.of<AppLocalizations>(context, AppLocalizations)!;
  }

  static const LocalizationsDelegate<AppLocalizations> delegate =
      _AppLocalizationsDelegate();

  /// A list of this localizations delegate along with the default localizations
  /// delegates.
  ///
  /// Returns a list of localizations delegates containing this delegate along with
  /// GlobalMaterialLocalizations.delegate, GlobalCupertinoLocalizations.delegate,
  /// and GlobalWidgetsLocalizations.delegate.
  ///
  /// Additional delegates can be added by appending to this list in
  /// MaterialApp. This list does not have to be used at all if a custom list
  /// of delegates is preferred or required.
  static const List<LocalizationsDelegate<dynamic>> localizationsDelegates =
      <LocalizationsDelegate<dynamic>>[
        delegate,
        GlobalMaterialLocalizations.delegate,
        GlobalCupertinoLocalizations.delegate,
        GlobalWidgetsLocalizations.delegate,
      ];

  /// A list of this localizations delegate's supported locales.
  static const List<Locale> supportedLocales = <Locale>[
    Locale('en'),
    Locale('si'),
    Locale('ta'),
  ];

  /// No description provided for @tagline.
  ///
  /// In en, this message translates to:
  /// **'Your assets. Their complete history.'**
  String get tagline;

  /// No description provided for @email.
  ///
  /// In en, this message translates to:
  /// **'Email'**
  String get email;

  /// No description provided for @password.
  ///
  /// In en, this message translates to:
  /// **'Password'**
  String get password;

  /// No description provided for @signIn.
  ///
  /// In en, this message translates to:
  /// **'Sign in'**
  String get signIn;

  /// No description provided for @signOut.
  ///
  /// In en, this message translates to:
  /// **'Sign out'**
  String get signOut;

  /// No description provided for @required.
  ///
  /// In en, this message translates to:
  /// **'Required'**
  String get required;

  /// No description provided for @authenticatorCode.
  ///
  /// In en, this message translates to:
  /// **'Authenticator or recovery code'**
  String get authenticatorCode;

  /// No description provided for @assets.
  ///
  /// In en, this message translates to:
  /// **'Assets'**
  String get assets;

  /// No description provided for @scan.
  ///
  /// In en, this message translates to:
  /// **'Scan'**
  String get scan;

  /// No description provided for @alerts.
  ///
  /// In en, this message translates to:
  /// **'Alerts'**
  String get alerts;

  /// No description provided for @sync.
  ///
  /// In en, this message translates to:
  /// **'Sync'**
  String get sync;

  /// No description provided for @search.
  ///
  /// In en, this message translates to:
  /// **'Search name, brand, serial or code'**
  String get search;

  /// No description provided for @noAssets.
  ///
  /// In en, this message translates to:
  /// **'No assets yet. Add the first thing you want to keep a history for.'**
  String get noAssets;

  /// No description provided for @noMatch.
  ///
  /// In en, this message translates to:
  /// **'Nothing matches.'**
  String get noMatch;

  /// No description provided for @addAsset.
  ///
  /// In en, this message translates to:
  /// **'Add asset'**
  String get addAsset;

  /// No description provided for @editAsset.
  ///
  /// In en, this message translates to:
  /// **'Edit asset'**
  String get editAsset;

  /// No description provided for @name.
  ///
  /// In en, this message translates to:
  /// **'Name'**
  String get name;

  /// No description provided for @brand.
  ///
  /// In en, this message translates to:
  /// **'Brand'**
  String get brand;

  /// No description provided for @model.
  ///
  /// In en, this message translates to:
  /// **'Model'**
  String get model;

  /// No description provided for @serialNumber.
  ///
  /// In en, this message translates to:
  /// **'Serial number'**
  String get serialNumber;

  /// No description provided for @barcode.
  ///
  /// In en, this message translates to:
  /// **'Barcode'**
  String get barcode;

  /// No description provided for @condition.
  ///
  /// In en, this message translates to:
  /// **'Condition'**
  String get condition;

  /// No description provided for @status.
  ///
  /// In en, this message translates to:
  /// **'Status'**
  String get status;

  /// No description provided for @description.
  ///
  /// In en, this message translates to:
  /// **'Description'**
  String get description;

  /// No description provided for @save.
  ///
  /// In en, this message translates to:
  /// **'Save'**
  String get save;

  /// No description provided for @cancel.
  ///
  /// In en, this message translates to:
  /// **'Cancel'**
  String get cancel;

  /// No description provided for @savedOffline.
  ///
  /// In en, this message translates to:
  /// **'Saved on this phone. It will be sent when there is a connection.'**
  String get savedOffline;

  /// No description provided for @notSynced.
  ///
  /// In en, this message translates to:
  /// **'Not sent yet'**
  String get notSynced;

  /// No description provided for @recordMaintenance.
  ///
  /// In en, this message translates to:
  /// **'Record maintenance'**
  String get recordMaintenance;

  /// No description provided for @reportDamage.
  ///
  /// In en, this message translates to:
  /// **'Report damage'**
  String get reportDamage;

  /// No description provided for @inspect.
  ///
  /// In en, this message translates to:
  /// **'Inspect'**
  String get inspect;

  /// No description provided for @addPhoto.
  ///
  /// In en, this message translates to:
  /// **'Take photo'**
  String get addPhoto;

  /// No description provided for @addDocument.
  ///
  /// In en, this message translates to:
  /// **'Add document'**
  String get addDocument;

  /// No description provided for @title.
  ///
  /// In en, this message translates to:
  /// **'Title'**
  String get title;

  /// No description provided for @workDone.
  ///
  /// In en, this message translates to:
  /// **'What was done'**
  String get workDone;

  /// No description provided for @cost.
  ///
  /// In en, this message translates to:
  /// **'Cost'**
  String get cost;

  /// No description provided for @currency.
  ///
  /// In en, this message translates to:
  /// **'Currency'**
  String get currency;

  /// No description provided for @provider.
  ///
  /// In en, this message translates to:
  /// **'Service provider'**
  String get provider;

  /// No description provided for @issue.
  ///
  /// In en, this message translates to:
  /// **'What is wrong?'**
  String get issue;

  /// No description provided for @observations.
  ///
  /// In en, this message translates to:
  /// **'Observations'**
  String get observations;

  /// No description provided for @defects.
  ///
  /// In en, this message translates to:
  /// **'Defects'**
  String get defects;

  /// No description provided for @history.
  ///
  /// In en, this message translates to:
  /// **'History'**
  String get history;

  /// No description provided for @historyOffline.
  ///
  /// In en, this message translates to:
  /// **'History needs a connection.'**
  String get historyOffline;

  /// No description provided for @qrCode.
  ///
  /// In en, this message translates to:
  /// **'QR label'**
  String get qrCode;

  /// No description provided for @needsConnection.
  ///
  /// In en, this message translates to:
  /// **'This needs a connection.'**
  String get needsConnection;

  /// No description provided for @enterCode.
  ///
  /// In en, this message translates to:
  /// **'Or type an AssetCare code, barcode or serial number'**
  String get enterCode;

  /// No description provided for @notFound.
  ///
  /// In en, this message translates to:
  /// **'No asset matches that here.'**
  String get notFound;

  /// No description provided for @noAlerts.
  ///
  /// In en, this message translates to:
  /// **'No reminders.'**
  String get noAlerts;

  /// No description provided for @queueEmpty.
  ///
  /// In en, this message translates to:
  /// **'Everything has been sent.'**
  String get queueEmpty;

  /// No description provided for @syncNow.
  ///
  /// In en, this message translates to:
  /// **'Sync now'**
  String get syncNow;

  /// No description provided for @retry.
  ///
  /// In en, this message translates to:
  /// **'Send again'**
  String get retry;

  /// No description provided for @discard.
  ///
  /// In en, this message translates to:
  /// **'Discard'**
  String get discard;

  /// No description provided for @conflict.
  ///
  /// In en, this message translates to:
  /// **'Changed elsewhere. Sending again keeps your edits on top of the newer version.'**
  String get conflict;

  /// No description provided for @workspace.
  ///
  /// In en, this message translates to:
  /// **'Workspace'**
  String get workspace;

  /// No description provided for @signOutPending.
  ///
  /// In en, this message translates to:
  /// **'Changes not yet sent will be lost. Sign out anyway?'**
  String get signOutPending;

  /// No description provided for @more.
  ///
  /// In en, this message translates to:
  /// **'More'**
  String get more;

  /// No description provided for @nothingYet.
  ///
  /// In en, this message translates to:
  /// **'Nothing here yet.'**
  String get nothingYet;

  /// No description provided for @add.
  ///
  /// In en, this message translates to:
  /// **'Add'**
  String get add;

  /// No description provided for @type.
  ///
  /// In en, this message translates to:
  /// **'Type'**
  String get type;

  /// No description provided for @warranties.
  ///
  /// In en, this message translates to:
  /// **'Warranties'**
  String get warranties;

  /// No description provided for @purchases.
  ///
  /// In en, this message translates to:
  /// **'Purchases'**
  String get purchases;

  /// No description provided for @assignment.
  ///
  /// In en, this message translates to:
  /// **'Assignment'**
  String get assignment;

  /// No description provided for @transfer.
  ///
  /// In en, this message translates to:
  /// **'Transfer ownership'**
  String get transfer;

  /// No description provided for @starts.
  ///
  /// In en, this message translates to:
  /// **'Starts'**
  String get starts;

  /// No description provided for @ends.
  ///
  /// In en, this message translates to:
  /// **'Ends'**
  String get ends;

  /// No description provided for @coverage.
  ///
  /// In en, this message translates to:
  /// **'What is covered'**
  String get coverage;

  /// No description provided for @date.
  ///
  /// In en, this message translates to:
  /// **'Date'**
  String get date;

  /// No description provided for @price.
  ///
  /// In en, this message translates to:
  /// **'Price'**
  String get price;

  /// No description provided for @vendor.
  ///
  /// In en, this message translates to:
  /// **'Vendor'**
  String get vendor;

  /// No description provided for @invoiceNumber.
  ///
  /// In en, this message translates to:
  /// **'Invoice number'**
  String get invoiceNumber;

  /// No description provided for @person.
  ///
  /// In en, this message translates to:
  /// **'Person'**
  String get person;

  /// No description provided for @team.
  ///
  /// In en, this message translates to:
  /// **'Or department, team or project'**
  String get team;

  /// No description provided for @dueBack.
  ///
  /// In en, this message translates to:
  /// **'Due back'**
  String get dueBack;

  /// No description provided for @note.
  ///
  /// In en, this message translates to:
  /// **'Note'**
  String get note;

  /// No description provided for @checkOut.
  ///
  /// In en, this message translates to:
  /// **'Check out'**
  String get checkOut;

  /// No description provided for @checkIn.
  ///
  /// In en, this message translates to:
  /// **'Check in'**
  String get checkIn;

  /// No description provided for @returned.
  ///
  /// In en, this message translates to:
  /// **'Returned'**
  String get returned;

  /// No description provided for @startTransfer.
  ///
  /// In en, this message translates to:
  /// **'Start transfer'**
  String get startTransfer;

  /// No description provided for @recipientEmail.
  ///
  /// In en, this message translates to:
  /// **'New owner\'s email'**
  String get recipientEmail;

  /// No description provided for @historyToPass.
  ///
  /// In en, this message translates to:
  /// **'History to pass on (private documents never go)'**
  String get historyToPass;

  /// No description provided for @accept.
  ///
  /// In en, this message translates to:
  /// **'Accept'**
  String get accept;

  /// No description provided for @reject.
  ///
  /// In en, this message translates to:
  /// **'Reject'**
  String get reject;

  /// No description provided for @rejectConfirm.
  ///
  /// In en, this message translates to:
  /// **'Reject this?'**
  String get rejectConfirm;

  /// No description provided for @audits.
  ///
  /// In en, this message translates to:
  /// **'Inventory audits'**
  String get audits;

  /// No description provided for @startAudit.
  ///
  /// In en, this message translates to:
  /// **'Start audit'**
  String get startAudit;

  /// No description provided for @pending.
  ///
  /// In en, this message translates to:
  /// **'Pending'**
  String get pending;

  /// No description provided for @discrepancies.
  ///
  /// In en, this message translates to:
  /// **'Discrepancies'**
  String get discrepancies;

  /// No description provided for @verifyItem.
  ///
  /// In en, this message translates to:
  /// **'Verify an item'**
  String get verifyItem;

  /// No description provided for @assetCode.
  ///
  /// In en, this message translates to:
  /// **'AssetCare code on the label'**
  String get assetCode;

  /// No description provided for @completeAudit.
  ///
  /// In en, this message translates to:
  /// **'Complete audit'**
  String get completeAudit;

  /// No description provided for @completeAuditConfirm.
  ///
  /// In en, this message translates to:
  /// **'Complete the audit? Unverified items are reported missing.'**
  String get completeAuditConfirm;

  /// No description provided for @resolve.
  ///
  /// In en, this message translates to:
  /// **'Resolve'**
  String get resolve;

  /// No description provided for @reports.
  ///
  /// In en, this message translates to:
  /// **'Reports'**
  String get reports;

  /// No description provided for @costs.
  ///
  /// In en, this message translates to:
  /// **'Cost of ownership'**
  String get costs;

  /// No description provided for @members.
  ///
  /// In en, this message translates to:
  /// **'Members'**
  String get members;

  /// No description provided for @invite.
  ///
  /// In en, this message translates to:
  /// **'Invite'**
  String get invite;

  /// No description provided for @role.
  ///
  /// In en, this message translates to:
  /// **'Role'**
  String get role;

  /// No description provided for @signedInDevices.
  ///
  /// In en, this message translates to:
  /// **'Signed-in devices'**
  String get signedInDevices;

  /// No description provided for @thisDevice.
  ///
  /// In en, this message translates to:
  /// **'This device'**
  String get thisDevice;

  /// No description provided for @profile.
  ///
  /// In en, this message translates to:
  /// **'Profile'**
  String get profile;

  /// No description provided for @changePassword.
  ///
  /// In en, this message translates to:
  /// **'Change password'**
  String get changePassword;

  /// No description provided for @currentPassword.
  ///
  /// In en, this message translates to:
  /// **'Current password'**
  String get currentPassword;

  /// No description provided for @newPassword.
  ///
  /// In en, this message translates to:
  /// **'New password (10 characters or more)'**
  String get newPassword;

  /// No description provided for @twoStep.
  ///
  /// In en, this message translates to:
  /// **'Two-step sign-in'**
  String get twoStep;

  /// No description provided for @turnOffTwoStep.
  ///
  /// In en, this message translates to:
  /// **'Turn off two-step sign-in'**
  String get turnOffTwoStep;

  /// No description provided for @addToAuthenticator.
  ///
  /// In en, this message translates to:
  /// **'Type this key into your authenticator app'**
  String get addToAuthenticator;

  /// No description provided for @recoveryCodes.
  ///
  /// In en, this message translates to:
  /// **'Recovery codes. Save them now.'**
  String get recoveryCodes;

  /// No description provided for @done.
  ///
  /// In en, this message translates to:
  /// **'Done'**
  String get done;

  /// No description provided for @saved.
  ///
  /// In en, this message translates to:
  /// **'Saved.'**
  String get saved;

  /// No description provided for @timeZone.
  ///
  /// In en, this message translates to:
  /// **'Time zone'**
  String get timeZone;

  /// No description provided for @incomingTransfers.
  ///
  /// In en, this message translates to:
  /// **'Incoming transfers'**
  String get incomingTransfers;

  /// No description provided for @purchasesToRegister.
  ///
  /// In en, this message translates to:
  /// **'Purchases to register'**
  String get purchasesToRegister;

  /// No description provided for @reminderSettings.
  ///
  /// In en, this message translates to:
  /// **'Reminder settings'**
  String get reminderSettings;

  /// No description provided for @daysAhead.
  ///
  /// In en, this message translates to:
  /// **'Remind me this many days ahead'**
  String get daysAhead;

  /// No description provided for @showInApp.
  ///
  /// In en, this message translates to:
  /// **'Show in the app'**
  String get showInApp;

  /// No description provided for @sendByEmail.
  ///
  /// In en, this message translates to:
  /// **'Send by email'**
  String get sendByEmail;

  /// No description provided for @language.
  ///
  /// In en, this message translates to:
  /// **'Language'**
  String get language;

  /// No description provided for @display.
  ///
  /// In en, this message translates to:
  /// **'Display'**
  String get display;

  /// No description provided for @theme.
  ///
  /// In en, this message translates to:
  /// **'Theme'**
  String get theme;

  /// No description provided for @accessibility.
  ///
  /// In en, this message translates to:
  /// **'Accessibility'**
  String get accessibility;

  /// No description provided for @privacy.
  ///
  /// In en, this message translates to:
  /// **'Privacy'**
  String get privacy;

  /// No description provided for @pushConsent.
  ///
  /// In en, this message translates to:
  /// **'Send notifications through Google'**
  String get pushConsent;

  /// No description provided for @home.
  ///
  /// In en, this message translates to:
  /// **'Home'**
  String get home;

  /// No description provided for @activity.
  ///
  /// In en, this message translates to:
  /// **'Activity'**
  String get activity;

  /// No description provided for @accountDetails.
  ///
  /// In en, this message translates to:
  /// **'Account details'**
  String get accountDetails;

  /// No description provided for @totalAssets.
  ///
  /// In en, this message translates to:
  /// **'Total assets'**
  String get totalAssets;

  /// No description provided for @maintenanceDue.
  ///
  /// In en, this message translates to:
  /// **'Maintenance due'**
  String get maintenanceDue;

  /// No description provided for @activeWarranties.
  ///
  /// In en, this message translates to:
  /// **'Active warranties'**
  String get activeWarranties;

  /// No description provided for @warrantiesEnding.
  ///
  /// In en, this message translates to:
  /// **'Warranties ending'**
  String get warrantiesEnding;

  /// No description provided for @attention.
  ///
  /// In en, this message translates to:
  /// **'Attention required'**
  String get attention;

  /// No description provided for @nothingAttention.
  ///
  /// In en, this message translates to:
  /// **'Nothing needs your attention.'**
  String get nothingAttention;

  /// No description provided for @recentActivity.
  ///
  /// In en, this message translates to:
  /// **'Recent activity'**
  String get recentActivity;

  /// No description provided for @recentlyAdded.
  ///
  /// In en, this message translates to:
  /// **'Recently added'**
  String get recentlyAdded;

  /// No description provided for @overdueMaintenance.
  ///
  /// In en, this message translates to:
  /// **'Overdue maintenance'**
  String get overdueMaintenance;

  /// No description provided for @repairApproval.
  ///
  /// In en, this message translates to:
  /// **'Repair waiting for approval'**
  String get repairApproval;

  /// No description provided for @transferWaiting.
  ///
  /// In en, this message translates to:
  /// **'Transfer waiting'**
  String get transferWaiting;

  /// No description provided for @schedules.
  ///
  /// In en, this message translates to:
  /// **'Schedules'**
  String get schedules;

  /// No description provided for @pastWork.
  ///
  /// In en, this message translates to:
  /// **'Work done'**
  String get pastWork;

  /// No description provided for @repairs.
  ///
  /// In en, this message translates to:
  /// **'Repairs'**
  String get repairs;

  /// No description provided for @components.
  ///
  /// In en, this message translates to:
  /// **'Components'**
  String get components;

  /// No description provided for @documents.
  ///
  /// In en, this message translates to:
  /// **'Documents'**
  String get documents;

  /// No description provided for @otherCosts.
  ///
  /// In en, this message translates to:
  /// **'Costs'**
  String get otherCosts;

  /// No description provided for @movements.
  ///
  /// In en, this message translates to:
  /// **'Movements'**
  String get movements;

  /// No description provided for @recalls.
  ///
  /// In en, this message translates to:
  /// **'Recalls'**
  String get recalls;

  /// No description provided for @insights.
  ///
  /// In en, this message translates to:
  /// **'Insights'**
  String get insights;

  /// No description provided for @locations.
  ///
  /// In en, this message translates to:
  /// **'Locations'**
  String get locations;

  /// No description provided for @serviceJobs.
  ///
  /// In en, this message translates to:
  /// **'Service jobs'**
  String get serviceJobs;

  /// No description provided for @nextDue.
  ///
  /// In en, this message translates to:
  /// **'Next due'**
  String get nextDue;

  /// No description provided for @everyDays.
  ///
  /// In en, this message translates to:
  /// **'Repeat every (days)'**
  String get everyDays;

  /// No description provided for @usageUnit.
  ///
  /// In en, this message translates to:
  /// **'Usage unit, such as km'**
  String get usageUnit;

  /// No description provided for @usageEvery.
  ///
  /// In en, this message translates to:
  /// **'Repeat every (usage)'**
  String get usageEvery;

  /// No description provided for @usageNow.
  ///
  /// In en, this message translates to:
  /// **'Usage reading now'**
  String get usageNow;

  /// No description provided for @markDone.
  ///
  /// In en, this message translates to:
  /// **'Mark done'**
  String get markDone;

  /// No description provided for @markMissed.
  ///
  /// In en, this message translates to:
  /// **'Mark missed'**
  String get markMissed;

  /// No description provided for @changeStatus.
  ///
  /// In en, this message translates to:
  /// **'Change status'**
  String get changeStatus;

  /// No description provided for @approve.
  ///
  /// In en, this message translates to:
  /// **'Approve'**
  String get approve;

  /// No description provided for @sendBack.
  ///
  /// In en, this message translates to:
  /// **'Send back'**
  String get sendBack;

  /// No description provided for @inviteProvider.
  ///
  /// In en, this message translates to:
  /// **'Invite a service provider'**
  String get inviteProvider;

  /// No description provided for @providerEmail.
  ///
  /// In en, this message translates to:
  /// **'Provider\'s email'**
  String get providerEmail;

  /// No description provided for @invitations.
  ///
  /// In en, this message translates to:
  /// **'Invitations'**
  String get invitations;

  /// No description provided for @revoke.
  ///
  /// In en, this message translates to:
  /// **'Revoke'**
  String get revoke;

  /// No description provided for @removed.
  ///
  /// In en, this message translates to:
  /// **'Removed'**
  String get removed;

  /// No description provided for @remove.
  ///
  /// In en, this message translates to:
  /// **'Remove'**
  String get remove;

  /// No description provided for @manufacturer.
  ///
  /// In en, this message translates to:
  /// **'Manufacturer'**
  String get manufacturer;

  /// No description provided for @category.
  ///
  /// In en, this message translates to:
  /// **'Category'**
  String get category;

  /// No description provided for @conditionWords.
  ///
  /// In en, this message translates to:
  /// **'Condition in your words'**
  String get conditionWords;

  /// No description provided for @sku.
  ///
  /// In en, this message translates to:
  /// **'SKU'**
  String get sku;

  /// No description provided for @recordFinding.
  ///
  /// In en, this message translates to:
  /// **'Record what you found'**
  String get recordFinding;

  /// No description provided for @address.
  ///
  /// In en, this message translates to:
  /// **'Address'**
  String get address;

  /// No description provided for @moveAsset.
  ///
  /// In en, this message translates to:
  /// **'Move'**
  String get moveAsset;

  /// No description provided for @moveTo.
  ///
  /// In en, this message translates to:
  /// **'Move to'**
  String get moveTo;

  /// No description provided for @reason.
  ///
  /// In en, this message translates to:
  /// **'Reason'**
  String get reason;

  /// No description provided for @labourCost.
  ///
  /// In en, this message translates to:
  /// **'Labour cost'**
  String get labourCost;

  /// No description provided for @partsCost.
  ///
  /// In en, this message translates to:
  /// **'Parts cost'**
  String get partsCost;

  /// No description provided for @sendDiagnosis.
  ///
  /// In en, this message translates to:
  /// **'Send diagnosis'**
  String get sendDiagnosis;

  /// No description provided for @diagnosis.
  ///
  /// In en, this message translates to:
  /// **'Diagnosis'**
  String get diagnosis;

  /// No description provided for @technician.
  ///
  /// In en, this message translates to:
  /// **'Technician'**
  String get technician;

  /// No description provided for @completeJob.
  ///
  /// In en, this message translates to:
  /// **'Complete the job'**
  String get completeJob;

  /// No description provided for @openFailed.
  ///
  /// In en, this message translates to:
  /// **'This file cannot be shown.'**
  String get openFailed;

  /// No description provided for @savedCopy.
  ///
  /// In en, this message translates to:
  /// **'No connection. Showing the copy saved on this phone.'**
  String get savedCopy;

  /// No description provided for @all.
  ///
  /// In en, this message translates to:
  /// **'All'**
  String get all;

  /// No description provided for @assetType.
  ///
  /// In en, this message translates to:
  /// **'Asset type'**
  String get assetType;

  /// No description provided for @ownStatus.
  ///
  /// In en, this message translates to:
  /// **'Your own status'**
  String get ownStatus;

  /// No description provided for @acquired.
  ///
  /// In en, this message translates to:
  /// **'How it was acquired'**
  String get acquired;

  /// No description provided for @ownership.
  ///
  /// In en, this message translates to:
  /// **'Ownership'**
  String get ownership;

  /// No description provided for @ownFields.
  ///
  /// In en, this message translates to:
  /// **'Your own fields'**
  String get ownFields;

  /// No description provided for @sendToPhone.
  ///
  /// In en, this message translates to:
  /// **'Send to my phone'**
  String get sendToPhone;

  /// No description provided for @quietFrom.
  ///
  /// In en, this message translates to:
  /// **'Quiet from hour'**
  String get quietFrom;

  /// No description provided for @quietTo.
  ///
  /// In en, this message translates to:
  /// **'Until hour'**
  String get quietTo;

  /// No description provided for @automaticReading.
  ///
  /// In en, this message translates to:
  /// **'Automatic reading'**
  String get automaticReading;

  /// No description provided for @openToYou.
  ///
  /// In en, this message translates to:
  /// **'Open to you'**
  String get openToYou;

  /// No description provided for @onlyPhotos.
  ///
  /// In en, this message translates to:
  /// **'Or only these photographs'**
  String get onlyPhotos;

  /// No description provided for @helpReports.
  ///
  /// In en, this message translates to:
  /// **'Help and reports'**
  String get helpReports;

  /// No description provided for @askOrReport.
  ///
  /// In en, this message translates to:
  /// **'Ask or report'**
  String get askOrReport;

  /// No description provided for @needHelp.
  ///
  /// In en, this message translates to:
  /// **'I need help'**
  String get needHelp;

  /// No description provided for @notHere.
  ///
  /// In en, this message translates to:
  /// **'Something should not be here'**
  String get notHere;

  /// No description provided for @aboutWhat.
  ///
  /// In en, this message translates to:
  /// **'About'**
  String get aboutWhat;

  /// No description provided for @subject.
  ///
  /// In en, this message translates to:
  /// **'Subject'**
  String get subject;

  /// No description provided for @message.
  ///
  /// In en, this message translates to:
  /// **'Message'**
  String get message;

  /// No description provided for @arrangeHome.
  ///
  /// In en, this message translates to:
  /// **'Arrange home'**
  String get arrangeHome;

  /// No description provided for @frequentlyOpened.
  ///
  /// In en, this message translates to:
  /// **'Frequently opened'**
  String get frequentlyOpened;

  /// No description provided for @nothingOpened.
  ///
  /// In en, this message translates to:
  /// **'Nothing opened yet.'**
  String get nothingOpened;

  /// No description provided for @createAccount.
  ///
  /// In en, this message translates to:
  /// **'Create account'**
  String get createAccount;

  /// No description provided for @yourName.
  ///
  /// In en, this message translates to:
  /// **'Your name'**
  String get yourName;

  /// No description provided for @passwordRule.
  ///
  /// In en, this message translates to:
  /// **'At least 10 characters'**
  String get passwordRule;

  /// No description provided for @rememberMe.
  ///
  /// In en, this message translates to:
  /// **'Remember me'**
  String get rememberMe;

  /// No description provided for @invalidEmail.
  ///
  /// In en, this message translates to:
  /// **'Enter a valid email address'**
  String get invalidEmail;

  /// No description provided for @showPassword.
  ///
  /// In en, this message translates to:
  /// **'Show password'**
  String get showPassword;

  /// No description provided for @hidePassword.
  ///
  /// In en, this message translates to:
  /// **'Hide password'**
  String get hidePassword;
}

class _AppLocalizationsDelegate
    extends LocalizationsDelegate<AppLocalizations> {
  const _AppLocalizationsDelegate();

  @override
  Future<AppLocalizations> load(Locale locale) {
    return SynchronousFuture<AppLocalizations>(lookupAppLocalizations(locale));
  }

  @override
  bool isSupported(Locale locale) =>
      <String>['en', 'si', 'ta'].contains(locale.languageCode);

  @override
  bool shouldReload(_AppLocalizationsDelegate old) => false;
}

AppLocalizations lookupAppLocalizations(Locale locale) {
  // Lookup logic when only language code is specified.
  switch (locale.languageCode) {
    case 'en':
      return AppLocalizationsEn();
    case 'si':
      return AppLocalizationsSi();
    case 'ta':
      return AppLocalizationsTa();
  }

  throw FlutterError(
    'AppLocalizations.delegate failed to load unsupported locale "$locale". This is likely '
    'an issue with the localizations generation tool. Please file an issue '
    'on GitHub with a reproducible sample app and the gen-l10n configuration '
    'that was used.',
  );
}
