import 'dart:convert';

import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:mobile_scanner/mobile_scanner.dart';

import '../../app_state.dart';
import '../../core/api.dart';
import '../common.dart';

/// The token in a label's address, or null if it is not one of ours.
String? labelToken(String value) => RegExp(r'/p/([^/?#]+)').firstMatch(value)?.group(1);

class ScanScreen extends ConsumerStatefulWidget {
  const ScanScreen({super.key});

  @override
  ConsumerState<ScanScreen> createState() => _ScanScreenState();
}

class _ScanScreenState extends ConsumerState<ScanScreen> {
  bool _handling = false;

  Future<void> _found(String value) async {
    if (_handling) return;
    _handling = true;
    try {
      final token = labelToken(value);
      if (token != null) {
        final found = await ref.read(apiProvider).json('GET', '/qr/$token');
        final session = ref.read(sessionProvider).value!;
        final workspace = session.workspaces.where((w) => w.id == found['workspaceId']).firstOrNull;
        if (workspace != null && workspace.id != session.current.id) {
          await ref.read(sessionProvider.notifier).choose(workspace);
        }
        if (mounted) await context.push('/assets/${found['assetId']}');
      } else {
        await _search(value);
      }
    } on Offline {
      if (mounted) context.say(context.t.needsConnection);
    } on ApiError {
      if (mounted) context.say(context.t.notFound);
    } finally {
      _handling = false;
    }
  }

  /// Works without a connection: looks through the copies on this phone.
  Future<void> _search(String value) async {
    final wanted = value.trim().toLowerCase();
    final match = (ref.read(assetsProvider).value ?? const []).where((row) {
      final asset = jsonDecode(row.data) as Map<String, dynamic>;
      return ['publicCode', 'barcode', 'serialNumber'].any((k) => '${asset[k] ?? ''}'.toLowerCase() == wanted);
    }).firstOrNull;
    if (match == null) return context.say(context.t.notFound);
    await context.push('/assets/${match.id}');
  }

  @override
  Widget build(BuildContext context) {
    ref.watch(assetsProvider);
    return Scaffold(
      appBar: AppBar(title: Text(context.t.scan)),
      body: Column(children: [
        Expanded(
          child: MobileScanner(onDetect: (capture) {
            final value = capture.barcodes.firstOrNull?.rawValue;
            if (value != null) _found(value);
          }),
        ),
        Padding(
          padding: const EdgeInsets.all(16),
          child: TextField(
              decoration: InputDecoration(labelText: context.t.enterCode),
              textInputAction: TextInputAction.search,
              onSubmitted: _found),
        ),
      ]),
    );
  }
}
