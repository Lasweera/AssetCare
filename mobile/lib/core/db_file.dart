import 'dart:io';
import 'dart:math';

import 'package:drift/drift.dart';
import 'package:drift/native.dart';
import 'package:flutter_secure_storage/flutter_secure_storage.dart';
import 'package:path_provider/path_provider.dart';
import 'package:sqlite3/sqlite3.dart';

/// The local database, encrypted with a key that stays in the phone's secure storage.
QueryExecutor openOnThisPhone() => LazyDatabase(() async {
      final folder = await getApplicationDocumentsDirectory();
      const storage = FlutterSecureStorage();
      var key = await storage.read(key: 'db_key');
      if (key == null) {
        final random = Random.secure();
        key = [for (var i = 0; i < 32; i++) random.nextInt(256).toRadixString(16).padLeft(2, '0')].join();
        await storage.write(key: 'db_key', value: key);
      }
      final file = File('${folder.path}/assetcare.db');
      prepare(file, key, unencrypted: File('${folder.path}/assetcare.sqlite'));
      return NativeDatabase.createInBackground(file, setup: (db) => unlock(db, key!));
    });

/// [key] is 64 hex characters, used as the raw key.
void unlock(Database db, String key) {
  // Without SQLCipher the pragma below does nothing and the file would be written in the clear.
  if (db.select('PRAGMA cipher_version').isEmpty) throw StateError('Database encryption is not available');
  db.execute('''PRAGMA key = "x'$key'"''');
}

/// Gets [file] ready to open: encrypts what an earlier version left in the clear, so nothing
/// waiting to be sent is lost, and drops a file whose key is gone (a restored backup).
void prepare(File file, String key, {required File unencrypted}) {
  if (unencrypted.existsSync()) {
    // A half-written copy from an interrupted attempt is started again.
    if (file.existsSync()) file.deleteSync();
    final old = sqlite3.open(unencrypted.path);
    try {
      final version = old.userVersion;
      old.execute('''ATTACH DATABASE '${file.path.replaceAll("'", "''")}' AS encrypted KEY "x'$key'"''');
      old.execute("SELECT sqlcipher_export('encrypted')");
      old.execute('PRAGMA encrypted.user_version = $version');
      old.execute('DETACH DATABASE encrypted');
    } finally {
      old.close();
    }
    for (final suffix in ['', '-wal', '-shm', '-journal']) {
      final left = File('${unencrypted.path}$suffix');
      if (left.existsSync()) left.deleteSync();
    }
    return;
  }
  if (!file.existsSync()) return;
  final db = sqlite3.open(file.path);
  var readable = true;
  try {
    unlock(db, key);
    db.select('SELECT count(*) FROM sqlite_master');
  } on SqliteException {
    readable = false;
  } finally {
    db.close();
  }
  if (!readable) file.deleteSync();
}
