import 'dart:convert';
import 'dart:io';

import 'package:assetcare/core/api.dart';
import 'package:assetcare/core/db.dart';
import 'package:assetcare/core/sync.dart';
import 'package:drift/native.dart';
import 'package:flutter_test/flutter_test.dart';

/// A server that answers from a function and remembers what it was sent.
class FakeRemote implements Remote {
  final sent = <({String method, String path, String? body, String? key})>[];
  late Reply Function(String method, String path, String? body) answer;
  bool offline = false;

  @override
  Future<Reply> send(String method, String path, {String? body, String? key, String? filePath}) async {
    if (offline) throw Offline();
    sent.add((method: method, path: path, body: body, key: key));
    return answer(method, path, body);
  }
}

Map<String, dynamic> saved(String id, int version, [String name = 'Laptop']) =>
    {'id': id, 'name': name, 'version': version, 'status': 'ACTIVE'};

void main() {
  late AppDatabase db;
  late FakeRemote remote;
  late SyncService sync;

  setUp(() {
    db = AppDatabase(NativeDatabase.memory());
    remote = FakeRemote();
    sync = SyncService(db, remote);
  });
  tearDown(() => db.close());

  Future<List<OutboxData>> queue() => db.select(db.outbox).get();

  test('work on an asset made offline follows it to its server id', () async {
    final local = await sync.createAsset('w', {'name': 'Laptop'});
    await sync.record('w', local, 'repair', {'issue': 'Fan'});
    await sync.updateAsset('w', local, {'brand': 'Lenovo'});
    remote.offline = true;
    await expectLater(sync.push(), throwsA(isA<Offline>()));
    expect(await queue(), hasLength(3));

    var version = 0;
    remote
      ..offline = false
      ..answer = (method, path, body) => switch (method) {
            // A new repair moves the asset's version on, as the server does.
            'POST' when path.endsWith('/repairs') => Reply(201, {'version': ++version}),
            'POST' => Reply(201, {'asset': saved('server-1', 0)}),
            'GET' => Reply(200, saved('server-1', version)),
            _ => Reply(200, {...saved('server-1', version + 1), 'brand': 'Lenovo'}),
          };
    await sync.push();

    expect(await queue(), isEmpty);
    expect(remote.sent[1].path, '/workspaces/w/assets/server-1/repairs');
    expect(remote.sent.last.path, '/workspaces/w/assets/server-1');
    expect(jsonDecode(remote.sent.last.body!)['version'], 1);
    expect(await sync.asset(local), isNull);
  });

  test('the copy of an attached file goes once it is uploaded or discarded', () async {
    final folder = Directory.systemTemp.createTempSync('assetcare-upload');
    File copy(String name) => File('${folder.path}/$name')..writeAsStringSync('private');
    final sent = copy('a.pdf'), dropped = copy('b.pdf');

    await sync.upload('w', 'a', sent.path, 'OTHER', 'a.pdf');
    remote.answer = (_, _, _) => const Reply(201, {});
    await sync.push();
    expect(sent.existsSync(), isFalse);

    await sync.upload('w', 'a', dropped.path, 'OTHER', 'b.pdf');
    await sync.discard((await queue()).single);
    expect(dropped.existsSync(), isFalse);
    folder.deleteSync(recursive: true);
  });

  test('a retry after a failure repeats the same key and body', () async {
    await sync.record('w', 'a', 'repair', {'issue': 'Fan'});
    remote.answer = (_, _, _) => const Reply(503, null);
    await sync.push();
    remote.answer = (_, _, _) => const Reply(201, {});
    await sync.push();

    expect(remote.sent[0].key, remote.sent[1].key);
    expect(remote.sent[0].body, remote.sent[1].body);
    expect(await queue(), isEmpty);
  });

  test('a field changed by someone else is a conflict until the person sends again', () async {
    remote.answer = (_, path, _) => path.contains('sync/changes')
        ? const Reply(200, {'cursor': 5, 'assets': [], 'removed': [], 'next': null})
        : Reply(200, {'items': [saved('a', 1)], 'size': 100, 'total': 1});
    await sync.pull('w');
    await sync.updateAsset('w', 'a', {'brand': 'Mine'});

    final theirs = {...saved('a', 2, 'Renamed elsewhere'), 'brand': 'Theirs'};
    remote.answer = (_, _, _) => Reply(200, theirs);
    await sync.push();
    final op = (await queue()).single;
    expect(op.status, 'conflict');
    expect(remote.sent.where((r) => r.method == 'PUT'), isEmpty);

    await sync.retry(op);
    await sync.push();
    final body = jsonDecode(remote.sent.lastWhere((r) => r.method == 'PUT').body!);
    expect(body['name'], 'Renamed elsewhere');
    expect(body['brand'], 'Mine');
    expect(body['version'], 2);
  });

  test('copies are removed when access is lost', () async {
    await sync.createAsset('w', {'name': 'Laptop'});
    remote.answer = (_, _, _) => const Reply(404, null);
    await sync.pull('w');

    expect(await db.select(db.cachedAssets).get(), isEmpty);
    expect((await queue()).single.status, 'failed');
  });
}
