import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../app_state.dart';
import '../../core/api.dart';
import '../common.dart';

class AlertsScreen extends ConsumerStatefulWidget {
  const AlertsScreen({super.key});

  @override
  ConsumerState<AlertsScreen> createState() => _AlertsScreenState();
}

class _AlertsScreenState extends ConsumerState<AlertsScreen> {
  late Future<dynamic> _inbox = _load();

  Future<dynamic> _load() => ref.read(apiProvider).json('GET', '/notifications');

  Future<void> _read(String id) async {
    try {
      await ref.read(apiProvider).json('POST', '/notifications/$id/read');
    } on Offline {
      if (mounted) context.say(context.t.needsConnection);
    }
    _reload();
  }

  void _reload() {
    if (!mounted) return;
    setState(() {
      _inbox = _load();
    });
  }

  @override
  Widget build(BuildContext context) => Scaffold(
        appBar: AppBar(title: Text(context.t.activity)),
        body: RefreshIndicator(
          onRefresh: () async => _reload(),
          child: FutureBuilder(
            future: _inbox,
            builder: (context, snapshot) {
              final items = (snapshot.data?['items'] as List?) ?? const [];
              return ListView(children: [
                if (snapshot.hasError) ListTile(title: Text(context.t.needsConnection)),
                if (snapshot.hasData && items.isEmpty) ListTile(title: Text(context.t.noAlerts)),
                for (final n in items)
                  ListTile(
                    leading: Icon(n['readAt'] == null ? Icons.notifications_active : Icons.notifications_none),
                    title: Text(n['title'] as String),
                    subtitle: Text('${n['body'] ?? ''}'),
                    onTap: n['readAt'] == null ? () => _read(n['id'] as String) : null,
                  ),
              ]);
            },
          ),
        ),
      );
}
