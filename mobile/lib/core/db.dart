import 'dart:io';

import 'package:drift/drift.dart';
import 'db_file.dart';

part 'db.g.dart';

/// Copies of assets, so they can be read without a connection.
class CachedAssets extends Table {
  TextColumn get id => text()();
  TextColumn get workspaceId => text()();
  TextColumn get name => text()();

  /// The asset as the server describes it.
  TextColumn get data => text()();

  @override
  Set<Column> get primaryKey => {id};
}

/// Changes made on this device that the server has not confirmed yet.
class Outbox extends Table {
  IntColumn get seq => integer().autoIncrement()();

  /// Sent as the Idempotency-Key, so sending again never applies twice.
  TextColumn get operationId => text().unique()();
  TextColumn get deviceId => text()();
  TextColumn get workspaceId => text()();
  TextColumn get assetId => text()();

  /// assetCreate, assetUpdate, maintenance, repair, inspection or upload.
  TextColumn get type => text()();
  TextColumn get method => text()();
  TextColumn get path => text()();
  TextColumn get payload => text().nullable()();

  /// For edits: only the fields the person changed, to put them on a newer version.
  TextColumn get changes => text().nullable()();
  TextColumn get filePath => text().nullable()();
  DateTimeColumn get createdAt => dateTime()();

  /// pending, conflict or failed.
  TextColumn get status => text().withDefault(const Constant('pending'))();
  IntColumn get retryCount => integer().withDefault(const Constant(0))();
  TextColumn get error => text().nullable()();
}

/// Small values the device remembers: its id, sync cursors, the chosen workspace.
@DataClassName('Setting')
class Settings extends Table {
  TextColumn get key => text()();
  TextColumn get value => text()();

  @override
  Set<Column> get primaryKey => {key};
}

@DriftDatabase(tables: [CachedAssets, Outbox, Settings])
class AppDatabase extends _$AppDatabase {
  AppDatabase([QueryExecutor? executor]) : super(executor ?? openOnThisPhone());

  @override
  int get schemaVersion => 1;

  Future<String?> meta(String key) async =>
      (await (select(settings)..where((s) => s.key.equals(key))).getSingleOrNull())?.value;

  Future<void> setMeta(String key, String value) =>
      into(settings).insertOnConflictUpdate(SettingsCompanion.insert(key: key, value: value));

  /// The copy kept of a file waiting to be uploaded is not needed once its entry goes.
  static Future<void> dropCopies(Iterable<OutboxData> gone) async {
    for (final path in gone.map((o) => o.filePath).nonNulls) {
      final file = File(path);
      if (await file.exists()) await file.delete();
    }
  }

  Future<void> wipe() => transaction(() async {
        await dropCopies(await select(outbox).get());
        await delete(cachedAssets).go();
        await delete(outbox).go();
        await delete(settings).go();
      });
}
