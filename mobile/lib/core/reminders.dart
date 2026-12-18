import 'dart:convert';

import 'package:flutter/foundation.dart';
import 'package:flutter_local_notifications/flutter_local_notifications.dart';

import 'api.dart';
import 'db.dart';

final _plugin = FlutterLocalNotificationsPlugin();
bool _ready = false;

/// Shows unread server reminders on the phone, each one once. These appear when the
/// app syncs; delivering them while the app is closed needs a push service.
Future<void> showReminders(Remote api, AppDatabase db) async {
  if (kIsWeb) return;
  final inbox = await api.json('GET', '/notifications') as Map<String, dynamic>;
  final shown = (jsonDecode(await db.meta('shown') ?? '[]') as List).cast<String>().toSet();
  final fresh = [
    for (final n in inbox['items'] as List)
      if (n['readAt'] == null && !shown.contains(n['id'])) n,
  ];
  if (fresh.isEmpty) return;
  if (!_ready) {
    await _plugin.initialize(
        settings: const InitializationSettings(
            android: AndroidInitializationSettings('@mipmap/ic_launcher'), iOS: DarwinInitializationSettings()));
    await _plugin
        .resolvePlatformSpecificImplementation<AndroidFlutterLocalNotificationsPlugin>()
        ?.requestNotificationsPermission();
    _ready = true;
  }
  for (final n in fresh.take(5)) {
    await _plugin.show(
        id: (n['id'] as String).hashCode & 0x7fffffff,
        title: n['title'] as String,
        body: n['body'] as String?,
        notificationDetails: const NotificationDetails(
            android: AndroidNotificationDetails('reminders', 'Reminders'), iOS: DarwinNotificationDetails()));
  }
  await db.setMeta('shown', jsonEncode([...shown, for (final n in fresh) n['id']]));
}
