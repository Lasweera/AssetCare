import 'dart:convert';

import 'package:drift/drift.dart';
import 'package:uuid/uuid.dart';

import 'api.dart';
import 'db.dart';

const _uuid = Uuid();

/// The fields an asset is saved with. Sending an edit must include all of them,
/// or the ones left out would be cleared.
const assetFields = [
  'name', 'description', 'categoryId', 'brand', 'manufacturer', 'model', 'serialNumber', 'sku',
  'status', 'condition', 'tags', 'customFields', 'barcode', 'externalProductId', 'conditionLabel',
  'assetType', 'acquisitionMethod', 'ownershipStatus', 'statusLabel',
];

/// Offline-first changes and the two-way sync (queue out, then changes in).
class SyncService {
  SyncService(this.db, this.remote);

  final AppDatabase db;
  final Remote remote;
  Future<void>? _running;

  Future<String> _deviceId() async {
    var id = await db.meta('device');
    if (id == null) await db.setMeta('device', id = _uuid.v4());
    return id;
  }

  Future<Map<String, dynamic>?> asset(String id) async {
    final row = await (db.select(db.cachedAssets)..where((a) => a.id.equals(id))).getSingleOrNull();
    return row == null ? null : jsonDecode(row.data) as Map<String, dynamic>;
  }

  Stream<List<CachedAsset>> watchAssets(String workspaceId) => (db.select(db.cachedAssets)
        ..where((a) => a.workspaceId.equals(workspaceId))
        ..orderBy([(a) => OrderingTerm(expression: a.name.lower())]))
      .watch();

  Stream<List<OutboxData>> watchQueue() =>
      (db.select(db.outbox)..orderBy([(o) => OrderingTerm(expression: o.seq)])).watch();

  Future<void> _cache(String workspaceId, Map<String, dynamic> asset) =>
      db.into(db.cachedAssets).insertOnConflictUpdate(CachedAssetsCompanion.insert(
          id: asset['id'] as String,
          workspaceId: workspaceId,
          name: asset['name'] as String,
          data: jsonEncode(asset)));

  Future<void> _queue(String workspaceId, String assetId, String type, String method, String path,
          {Map<String, dynamic>? body, Map<String, dynamic>? changes, String? filePath}) async =>
      db.into(db.outbox).insert(OutboxCompanion.insert(
          operationId: _uuid.v4(),
          deviceId: await _deviceId(),
          workspaceId: workspaceId,
          assetId: assetId,
          type: type,
          method: method,
          path: path,
          payload: Value(body == null ? null : jsonEncode(body)),
          changes: Value(changes == null ? null : jsonEncode(changes)),
          filePath: Value(filePath),
          createdAt: DateTime.now()));

  /// Returns the temporary id the asset has until the server gives it one.
  Future<String> createAsset(String workspaceId, Map<String, dynamic> fields) async {
    final id = 'local-${_uuid.v4()}';
    await db.transaction(() async {
      await _cache(workspaceId, {...fields, 'id': id, 'publicCode': '', 'status': fields['status'] ?? 'ACTIVE'});
      await _queue(workspaceId, id, 'assetCreate', 'POST', '/workspaces/$workspaceId/assets', body: fields);
    });
    return id;
  }

  /// Only the changed fields are kept, each with what it was. The full request is
  /// built when it is first sent, on top of whatever the server has by then.
  Future<void> updateAsset(String workspaceId, String id, Map<String, dynamic> changes) => db.transaction(() async {
        final current = (await asset(id))!;
        await _cache(workspaceId, {...current, ...changes});
        await _queue(workspaceId, id, 'assetUpdate', 'PUT', '/workspaces/$workspaceId/assets/$id',
            changes: {for (final e in changes.entries) e.key: [current[e.key], e.value]});
      });

  /// Maintenance, repair reports and inspections: new records added to an asset.
  Future<void> record(String workspaceId, String assetId, String type, Map<String, dynamic> body) {
    final segment = switch (type) {
      'maintenance' => 'maintenance-records',
      'repair' => 'repairs',
      'inspection' => 'inspections',
      _ => throw ArgumentError.value(type, 'type'),
    };
    return _queue(workspaceId, assetId, type, 'POST', '/workspaces/$workspaceId/assets/$assetId/$segment', body: body);
  }

  Future<void> upload(String workspaceId, String assetId, String filePath, String type, String title) => _queue(
      workspaceId, assetId, 'upload', 'POST',
      '/workspaces/$workspaceId/assets/$assetId/documents?${Uri(queryParameters: {'type': type, 'title': title}).query}',
      filePath: filePath);

  /// Sends what is queued, then fetches what changed. Safe to call at any time.
  Future<void> sync(String workspaceId) => _running ??= () async {
        try {
          await push();
          await pull(workspaceId);
        } finally {
          _running = null;
        }
      }();

  /// Sends in the order made. A rejected change blocks only later changes to the same asset.
  Future<void> push() async {
    final blocked = <String>{};
    var after = 0;
    while (true) {
      final op = await (db.select(db.outbox)
            ..where((o) => o.seq.isBiggerThanValue(after))
            ..orderBy([(o) => OrderingTerm(expression: o.seq)])
            ..limit(1))
          .getSingleOrNull();
      if (op == null) return;
      after = op.seq;
      if (op.status != 'pending' || blocked.contains(op.assetId)) {
        blocked.add(op.assetId);
        continue;
      }
      var payload = op.payload;
      if (op.type == 'assetUpdate' && payload == null) {
        final latest = await remote.send('GET', op.path);
        if (latest.status == 401 || latest.status == 429 || latest.status >= 500) return;
        final problem = latest.ok ? _clash(op, latest.data as Map<String, dynamic>) : latest.message;
        if (problem != null) {
          blocked.add(op.assetId);
          await _set(op, OutboxCompanion(status: Value(latest.ok ? 'conflict' : 'failed'), error: Value(problem)));
          continue;
        }
        final merged = _withChanges(latest.data as Map<String, dynamic>, op);
        payload = jsonEncode({for (final f in assetFields) f: merged[f], 'version': latest.data['version']});
      }
      // Saved before sending: once tried, the request must never change again.
      await _set(op, OutboxCompanion(payload: Value(payload), retryCount: Value(op.retryCount + 1)));
      final reply = await remote.send(op.method, op.path, body: payload, key: op.operationId, filePath: op.filePath);
      if (reply.ok) {
        await db.transaction(() => _applied(op, reply.data));
      } else if (reply.status == 401 || reply.status == 429 || reply.status >= 500 ||
          reply.message.contains('still being processed')) {
        return; // Try again later, in the same order.
      } else {
        blocked.add(op.assetId);
        await _set(op, OutboxCompanion(
            status: Value(reply.status == 409 ? 'conflict' : 'failed'), error: Value(reply.message)));
      }
    }
  }

  Map<String, dynamic> _withChanges(Map<String, dynamic> asset, OutboxData op) => {
        ...asset,
        for (final e in (jsonDecode(op.changes!) as Map<String, dynamic>).entries) e.key: (e.value as List)[1],
      };

  /// Someone else changing a field we also changed is for the person to decide.
  String? _clash(OutboxData op, Map<String, dynamic> latest) {
    for (final e in (jsonDecode(op.changes!) as Map<String, dynamic>).entries) {
      final [was, wanted] = e.value as List;
      final now = jsonEncode(latest[e.key]);
      if (now != jsonEncode(was) && now != jsonEncode(wanted)) return 'Someone else changed this too';
    }
    return null;
  }

  Future<void> _set(OutboxData op, OutboxCompanion change) =>
      (db.update(db.outbox)..where((o) => o.seq.equals(op.seq))).write(change);

  Future<void> _applied(OutboxData op, dynamic data) async {
    await (db.delete(db.outbox)..where((o) => o.seq.equals(op.seq))).go();
    await AppDatabase.dropCopies([op]);
    if (op.type != 'assetCreate' && op.type != 'assetUpdate') return;

    // A new asset comes wrapped, with a note about duplicate serial numbers.
    final saved = (op.type == 'assetCreate' ? data['asset'] : data) as Map<String, dynamic>;
    final id = saved['id'] as String;
    final later = await (db.select(db.outbox)..where((o) => o.assetId.equals(op.assetId))).get();
    for (final next in later) {
      await _set(next, OutboxCompanion(assetId: Value(id), path: Value(next.path.replaceFirst(op.assetId, id))));
    }
    if (op.assetId != id) {
      // So a screen still showing the temporary id can follow.
      await db.setMeta('moved:${op.assetId}', id);
      await (db.delete(db.cachedAssets)..where((a) => a.id.equals(op.assetId))).go();
    }
    // Keep showing edits that are still queued.
    var shown = saved;
    for (final next in later.where((o) => o.type == 'assetUpdate')) {
      shown = _withChanges(shown, next);
    }
    await _cache(op.workspaceId, shown);
  }

  /// Drops a change the person no longer wants and takes the server's copy again.
  Future<void> discard(OutboxData op) async {
    await db.transaction(() async {
      // Everything queued for an asset that was never created goes with it.
      final gone = db.delete(db.outbox)
        ..where((o) => op.type == 'assetCreate' ? o.assetId.equals(op.assetId) : o.seq.equals(op.seq));
      await AppDatabase.dropCopies(await gone.goAndReturn());
      if (op.type == 'assetCreate') {
        await (db.delete(db.cachedAssets)..where((a) => a.id.equals(op.assetId))).go();
      }
    });
    if (op.type == 'assetUpdate') await _refetch(op.workspaceId, op.assetId);
  }

  /// Sends again. For an edit that conflicted, the person has chosen their values,
  /// so they are put on the newest version.
  Future<void> retry(OutboxData op) async {
    var changes = op.changes;
    if (op.type == 'assetUpdate') {
      final latest = await remote.json('GET', op.path) as Map<String, dynamic>;
      changes = jsonEncode({
        for (final e in (jsonDecode(op.changes!) as Map<String, dynamic>).entries)
          e.key: [latest[e.key], (e.value as List)[1]],
      });
      await _cache(op.workspaceId, _withChanges(latest, op));
    }
    await _set(op, OutboxCompanion(
        operationId: Value(_uuid.v4()), changes: Value(changes),
        payload: Value(op.type == 'assetUpdate' ? null : op.payload),
        status: const Value('pending'), retryCount: const Value(0), error: const Value(null)));
  }

  Future<void> _refetch(String workspaceId, String id) async {
    final reply = await remote.send('GET', '/workspaces/$workspaceId/assets/$id');
    if (reply.ok) {
      await _cache(workspaceId, reply.data as Map<String, dynamic>);
    } else if (reply.status == 404) {
      await (db.delete(db.cachedAssets)..where((a) => a.id.equals(id))).go();
    }
  }

  Future<void> pull(String workspaceId) async {
    final since = await db.meta('cursor:$workspaceId');
    int? cursor;
    String? after;
    final root = '/workspaces/$workspaceId';
    do {
      final reply = await remote.send(
          'GET', '$root/sync/changes?since=${since ?? 0}${after == null ? '' : '&after=$after'}');
      if (reply.status == 404 || reply.status == 403) return forget(workspaceId);
      if (!reply.ok) throw ApiError(reply.status, reply.message);
      cursor ??= reply.data['cursor'] as int;
      if (since == null) break;
      for (final id in (reply.data['removed'] as List).cast<String>()) {
        await (db.delete(db.cachedAssets)..where((a) => a.id.equals(id))).go();
      }
      for (final change in reply.data['assets'] as List) {
        final id = change['assetId'] as String;
        final queued = await (db.select(db.outbox)
              ..where((o) => o.assetId.equals(id) & o.type.equals('assetUpdate')))
            .get();
        if (queued.isEmpty) await _refetch(workspaceId, id);
      }
      after = reply.data['next'] as String?;
    } while (after != null);

    if (since == null) {
      // First time: take the whole register.
      var page = 0;
      while (true) {
        final data = await remote.json('GET', '$root/assets?size=100&page=$page');
        for (final a in data['items'] as List) {
          await _cache(workspaceId, a as Map<String, dynamic>);
        }
        page++;
        if (page * (data['size'] as int) >= (data['total'] as int)) break;
      }
    }
    await db.setMeta('cursor:$workspaceId', '$cursor');
  }

  /// Access was lost: remove the copies. Unsent changes stay visible as failed.
  Future<void> forget(String workspaceId) async {
    await (db.delete(db.cachedAssets)..where((a) => a.workspaceId.equals(workspaceId))).go();
    await (db.delete(db.settings)..where((s) => s.key.equals('cursor:$workspaceId'))).go();
    await (db.update(db.outbox)..where((o) => o.workspaceId.equals(workspaceId))).write(const OutboxCompanion(
        status: Value('failed'), error: Value('You no longer have access to this workspace')));
  }
}
