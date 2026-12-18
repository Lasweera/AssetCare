import 'dart:io';

import 'package:assetcare/core/db_file.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:sqlite3/sqlite3.dart';

void main() {
  final key = 'a1' * 32;
  late Directory folder;
  late File plain, sealed;

  setUp(() {
    folder = Directory.systemTemp.createTempSync('assetcare-db');
    plain = File('${folder.path}/assetcare.sqlite');
    sealed = File('${folder.path}/assetcare.db');
  });
  tearDown(() => folder.deleteSync(recursive: true));

  Database open(File file, String key) {
    final db = sqlite3.open(file.path);
    unlock(db, key);
    return db;
  }

  test('encrypts an earlier database and keeps what was in it', () {
    sqlite3.open(plain.path)
      ..execute('CREATE TABLE notes (text TEXT)')
      ..execute("INSERT INTO notes VALUES ('waiting to be sent')")
      ..userVersion = 1
      ..close();

    prepare(sealed, key, unencrypted: plain);

    expect(plain.existsSync(), isFalse);
    expect(String.fromCharCodes(sealed.readAsBytesSync()), isNot(contains('waiting to be sent')));
    final db = open(sealed, key);
    expect(db.select('SELECT text FROM notes').single['text'], 'waiting to be sent');
    expect(db.userVersion, 1);
    db.close();
  });

  test('drops a database whose key is gone', () {
    open(sealed, key)
      ..execute('CREATE TABLE notes (text TEXT)')
      ..close();

    prepare(sealed, key, unencrypted: plain);
    expect(sealed.existsSync(), isTrue);
    prepare(sealed, 'b2' * 32, unencrypted: plain);
    expect(sealed.existsSync(), isFalse);
  });
}
