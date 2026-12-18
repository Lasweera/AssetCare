import 'dart:convert';

import 'package:firebase_core/firebase_core.dart';
import 'package:firebase_messaging/firebase_messaging.dart';
import 'package:flutter/foundation.dart';

import 'api.dart';
import 'db.dart';

/// The Firebase project, given at build time:
/// --dart-define=FCM_PROJECT_ID=... FCM_APP_ID=... FCM_API_KEY=... FCM_SENDER_ID=...
/// Without them the app has no push messages and still shows reminders when it syncs.
const _project = String.fromEnvironment('FCM_PROJECT_ID');
const _appId = String.fromEnvironment('FCM_APP_ID');
const _apiKey = String.fromEnvironment('FCM_API_KEY');
const _sender = String.fromEnvironment('FCM_SENDER_ID');

const pushConfigured = _project != '' && _appId != '' && _apiKey != '' && _sender != '';

/// Tells the server where to reach this phone. A failure here never gets in the user's way.
Future<void> registerForPush(Remote api, AppDatabase db) async {
  if (!pushConfigured || kIsWeb) return;
  try {
    if (Firebase.apps.isEmpty) {
      await Firebase.initializeApp(
          options: const FirebaseOptions(projectId: _project, appId: _appId, apiKey: _apiKey, messagingSenderId: _sender));
    }
    await FirebaseMessaging.instance.requestPermission();
    // The token API: the server addresses messages by token. The newer id-based one needs both changed.
    // ignore: deprecated_member_use
    final token = await FirebaseMessaging.instance.getToken();
    if (token == null) return;
    await api.send('PUT', '/devices', body: jsonEncode({'token': token}));
    await db.setMeta('pushToken', token);
  } catch (e) {
    debugPrint('Push is unavailable: $e');
  }
}

/// Before signing out, so the next person on this phone gets nothing of ours.
Future<void> forgetPush(Remote api, AppDatabase db) async {
  final token = await db.meta('pushToken');
  if (token == null) return;
  try {
    await api.send('POST', '/devices/remove', body: jsonEncode({'token': token}));
  } on Offline {
    // Ending the session stops the messages too.
  }
}
