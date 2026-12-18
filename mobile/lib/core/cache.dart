import 'dart:convert';

import 'api.dart';
import 'db.dart';

/// Reads from the server and keeps a copy, so it can still be read without a connection.
/// The copies are encrypted with the rest of the database and go when the person signs out.
Future<({dynamic data, bool saved})> readThrough(Remote remote, AppDatabase db, String path) async {
  try {
    final data = await remote.json('GET', path);
    await db.setMeta('cache:$path', jsonEncode(data));
    return (data: data, saved: false);
  } on Offline {
    final kept = await db.meta('cache:$path');
    if (kept == null) rethrow;
    return (data: jsonDecode(kept), saved: true);
  }
}
