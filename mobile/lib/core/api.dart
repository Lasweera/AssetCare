import 'dart:ui' show PlatformDispatcher;
import 'dart:convert';
import 'dart:typed_data';

import 'package:dio/dio.dart';
import 'package:flutter_secure_storage/flutter_secure_storage.dart';

/// The server address. Override with --dart-define=API_URL=https://example.com
/// (10.0.2.2 is the development machine as seen from the Android emulator.)
const apiUrl = String.fromEnvironment('API_URL', defaultValue: 'http://10.0.2.2:3000');

class Reply {
  const Reply(this.status, this.data);
  final int status;
  final dynamic data;
  bool get ok => status >= 200 && status < 300;
  String get message => data is Map ? '${data['detail'] ?? data['title'] ?? 'Request failed'}' : 'Request failed ($status)';
}

/// Thrown when the server cannot be reached at all.
class Offline implements Exception {
  @override
  String toString() => 'No connection';
}

class ApiError implements Exception {
  ApiError(this.status, this.message);
  final int status;
  final String message;
  @override
  String toString() => message;
}

/// What the sync queue needs from the network, so it can be tested without one.
abstract class Remote {
  /// [body] is sent exactly as given: an idempotent retry must be byte for byte the same.
  Future<Reply> send(String method, String path, {String? body, String? key, String? filePath});
}

extension RemoteJson on Remote {
  Future<dynamic> json(String method, String path, [Object? body]) async {
    final reply = await send(method, path, body: body == null ? null : jsonEncode(body));
    if (!reply.ok) throw ApiError(reply.status, reply.message);
    return reply.data;
  }
}

class Api implements Remote {
  Api({Dio? dio, FlutterSecureStorage? storage, this.onSignedOut})
      : _dio = dio ?? Dio(),
        _storage = storage ?? const FlutterSecureStorage() {
    _dio.options
      ..baseUrl = '$apiUrl/api/v1'
      ..connectTimeout = const Duration(seconds: 10)
      ..receiveTimeout = const Duration(seconds: 30)
      ..validateStatus = (_) => true;
    _dio.interceptors.add(InterceptorsWrapper(onRequest: (options, handler) {
      options.headers['Accept-Language'] = language();
      handler.next(options);
    }));
  }

  /// The language the screens are shown in, so server messages match.
  String Function() language = () => PlatformDispatcher.instance.locale.languageCode;

  final Dio _dio;
  final FlutterSecureStorage _storage;
  void Function()? onSignedOut;
  String? _access;
  Future<bool>? _refreshing;

  /// The token of someone who did not ask to be remembered: kept only while the app runs.
  String? _unsaved;
  bool _remember = true;

  Future<String?> _token() async => _unsaved ?? await _storage.read(key: 'refresh');

  Future<void> _forget() async {
    _access = null;
    _unsaved = null;
    await _storage.delete(key: 'refresh');
  }

  Future<bool> get hasSession async => await _token() != null;

  Future<void> signIn(String email, String password, {String? code, bool remember = true}) async {
    final reply =
        await _raw('POST', '/auth/login', jsonEncode({'email': email, 'password': password, 'code': ?code}));
    if (!reply.ok) throw ApiError(reply.status, reply.message);
    // Drop an earlier person's token before deciding where this one goes.
    await _forget();
    _remember = remember;
    await _keep(reply.data);
  }

  /// Returns what to tell the person next. The account works once its email is confirmed.
  Future<String> register(String name, String email, String password) async {
    final reply = await _raw(
        'POST', '/auth/register', jsonEncode({'displayName': name, 'email': email, 'password': password}));
    if (!reply.ok) throw ApiError(reply.status, reply.message);
    return '${reply.data['message']}';
  }

  Future<void> signOut() async {
    final token = await _token();
    try {
      await send('POST', '/auth/logout', body: jsonEncode({'refreshToken': token}));
    } on Offline {
      // The device forgets the session either way.
    }
    await _forget();
  }

  Future<void> _keep(dynamic data) async {
    _access = data['accessToken'] as String;
    final token = data['refreshToken'] as String;
    if (_remember) {
      await _storage.write(key: 'refresh', value: token);
    } else {
      _unsaved = token;
    }
  }

  /// One refresh at a time: the server rotates the token on every use.
  Future<bool> _refresh() => _refreshing ??= () async {
        try {
          final token = await _token();
          if (token == null) return false;
          final reply = await _raw('POST', '/auth/refresh', jsonEncode({'refreshToken': token}));
          if (reply.ok) {
            await _keep(reply.data);
            return true;
          }
          if (reply.status == 401) {
            await _forget();
            onSignedOut?.call();
          }
          return false;
        } finally {
          _refreshing = null;
        }
      }();

  @override
  Future<Reply> send(String method, String path, {String? body, String? key, String? filePath}) async {
    var reply = await _raw(method, path, body, key: key, filePath: filePath);
    if (reply.status == 401 && !path.startsWith('/auth/login') && await _refresh()) {
      reply = await _raw(method, path, body, key: key, filePath: filePath);
    }
    return reply;
  }

  /// A file, such as a document to show.
  Future<Uint8List> bytes(String path) async {
    Future<Response<List<int>>> get() => _dio.get<List<int>>(path,
        options: Options(
            responseType: ResponseType.bytes,
            headers: {if (_access != null) 'Authorization': 'Bearer $_access'}));
    try {
      var response = await get();
      if (response.statusCode == 401 && await _refresh()) response = await get();
      if (response.statusCode != 200) throw ApiError(response.statusCode ?? 0, 'Request failed');
      return Uint8List.fromList(response.data!);
    } on DioException {
      throw Offline();
    }
  }

  Future<Reply> _raw(String method, String path, String? body, {String? key, String? filePath}) async {
    try {
      final response = await _dio.request<dynamic>(
        path,
        data: filePath != null ? FormData.fromMap({'file': await MultipartFile.fromFile(filePath)}) : body,
        options: Options(method: method, headers: {
          if (_access != null) 'Authorization': 'Bearer $_access',
          'Idempotency-Key': ?key,
          if (body != null && filePath == null) 'Content-Type': 'application/json',
        }),
      );
      return Reply(response.statusCode ?? 0, response.data);
    } on DioException {
      throw Offline();
    }
  }
}
