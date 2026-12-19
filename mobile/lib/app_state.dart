import 'dart:ui' show Locale, PlatformDispatcher;
import 'dart:async';
import 'dart:convert';

import 'package:connectivity_plus/connectivity_plus.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import 'core/api.dart';
import 'core/cache.dart';
import 'core/db.dart';
import 'core/push.dart';
import 'core/reminders.dart';
import 'core/sync.dart';

typedef Workspace = ({String id, String name});

class Session {
  const Session(this.workspaces, this.current);
  final List<Workspace> workspaces;
  final Workspace current;
}

final dbProvider = Provider<AppDatabase>((ref) {
  final db = AppDatabase();
  ref.onDispose(db.close);
  return db;
});
final apiProvider = Provider<Api>((ref) => Api()
  ..language = () => ref.read(languageProvider)?.languageCode ?? PlatformDispatcher.instance.locale.languageCode);
/// The network as screens use it, so tests can stand in for it.
final remoteProvider = Provider<Remote>((ref) => ref.watch(apiProvider));
final syncProvider = Provider<SyncService>((ref) => SyncService(ref.watch(dbProvider), ref.watch(apiProvider)));

final sessionProvider = AsyncNotifierProvider<SessionNotifier, Session?>(SessionNotifier.new);

class SessionNotifier extends AsyncNotifier<Session?> {
  AppDatabase get _db => ref.read(dbProvider);
  Api get _api => ref.read(apiProvider);

  @override
  Future<Session?> build() async {
    _api.onSignedOut = () => state = const AsyncData(null);
    // Send what is queued whenever the connection comes back.
    final connection = Connectivity().onConnectivityChanged.listen((results) {
      if (!results.contains(ConnectivityResult.none)) unawaited(syncNow());
    });
    ref.onDispose(connection.cancel);
    if (!await _api.hasSession) return null;
    final session = await _load();
    if (session != null) unawaited(Future.microtask(syncNow));
    if (session != null) unawaited(registerForPush(_api, _db));
    return session;
  }

  /// The workspace list is remembered so the app opens without a connection.
  Future<Session?> _load() async {
    String? list;
    try {
      list = jsonEncode(await _api.json('GET', '/workspaces'));
      await _db.setMeta('workspaces', list);
    } on Offline {
      list = await _db.meta('workspaces');
    } on ApiError {
      list = await _db.meta('workspaces');
    }
    if (list == null) return null;
    final workspaces = [for (final w in jsonDecode(list) as List) (id: w['id'] as String, name: w['name'] as String)];
    if (workspaces.isEmpty) return null;
    final chosen = await _db.meta('current');
    return Session(workspaces, workspaces.firstWhere((w) => w.id == chosen, orElse: () => workspaces.first));
  }

  Future<void> signIn(String email, String password, {String? code, bool remember = true}) async {
    await _api.signIn(email.trim(), password, code: code, remember: remember);
    // Never show one person's copies to another.
    final user = email.trim().toLowerCase();
    if (await _db.meta('user') != user) {
      await _db.wipe();
      await _db.setMeta('user', user);
    }
    state = AsyncData(await _load());
    unawaited(syncNow());
    unawaited(registerForPush(_api, _db));
  }

  Future<void> signOut() async {
    await forgetPush(_api, _db);
    await _api.signOut();
    await _db.wipe();
    state = const AsyncData(null);
  }

  Future<void> choose(Workspace workspace) async {
    await _db.setMeta('current', workspace.id);
    state = AsyncData(Session(state.value!.workspaces, workspace));
    await syncNow();
  }

  /// Returns a message if it could not finish. Queued work stays queued.
  Future<String?> syncNow() async {
    final session = state.value;
    if (session == null) return null;
    try {
      await ref.read(syncProvider).sync(session.current.id);
      // Kept so they can be read without a connection.
      for (final list in const ['warranties', 'maintenance?days=365']) {
        await readThrough(_api, _db, '/workspaces/${session.current.id}/$list');
      }
      await showReminders(_api, _db);
      return null;
    } on Offline catch (e) {
      return '$e';
    } on ApiError catch (e) {
      return e.message;
    }
  }
}

final assetsProvider = StreamProvider.autoDispose<List<CachedAsset>>((ref) {
  final session = ref.watch(sessionProvider).value;
  return session == null ? Stream.value(const []) : ref.watch(syncProvider).watchAssets(session.current.id);
});
final queueProvider = StreamProvider.autoDispose<List<OutboxData>>((ref) => ref.watch(syncProvider).watchQueue());

/// The language chosen in the app; null follows the phone.
final languageProvider = NotifierProvider<LanguageChoice, Locale?>(LanguageChoice.new);

class LanguageChoice extends Notifier<Locale?> {
  @override
  Locale? build() {
    ref.read(dbProvider).meta('language').then((code) {
      if (code != null && code.isNotEmpty) state = Locale(code);
    });
    return null;
  }

  Future<void> choose(String code) async {
    await ref.read(dbProvider).setMeta('language', code);
    state = code.isEmpty ? null : Locale(code);
  }
}

/// Theme, text size and motion, as last chosen for this account on this phone.
final displayProvider = NotifierProvider<DisplayChoice, ({String theme, bool largeText, bool reducedMotion})>(
    DisplayChoice.new);

class DisplayChoice extends Notifier<({String theme, bool largeText, bool reducedMotion})> {
  @override
  ({String theme, bool largeText, bool reducedMotion}) build() {
    ref.read(dbProvider).meta('display').then((saved) {
      final parts = (saved ?? '').split(',');
      if (parts.length == 3) state = (theme: parts[0], largeText: parts[1] == 'true', reducedMotion: parts[2] == 'true');
    });
    return (theme: 'SYSTEM', largeText: false, reducedMotion: false);
  }

  Future<void> choose(String theme, bool largeText, bool reducedMotion) async {
    await ref.read(dbProvider).setMeta('display', '$theme,$largeText,$reducedMotion');
    state = (theme: theme, largeText: largeText, reducedMotion: reducedMotion);
  }
}
