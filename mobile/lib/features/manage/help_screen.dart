import 'package:flutter/material.dart';

import '../../core/api.dart';

import '../common.dart';
import 'asset_records.dart';
import 'resource_screen.dart';

/// Questions and abuse reports, with the answers. Needs a connection.
Widget helpScreen(BuildContext context) {
  final t = context.t;
  return ResourceScreen(
    title: t.helpReports,
    path: '/support',
    heading: (c, r) => r['subject'] as String,
    detail: (c, r) => line([c.value(r['status']), r['message'], r['reply']]),
    actions: [
      formAct(
          t.askOrReport,
          (_) => [
                Field('kind', t.aboutWhat,
                    options: const ['SUPPORT', 'ABUSE'],
                    labels: {'SUPPORT': t.needHelp, 'ABUSE': t.notHere},
                    value: 'SUPPORT',
                    required: true),
                Field('subject', t.subject, required: true),
                Field('message', t.message, lines: 4, required: true),
              ],
          (api, _, values) => api.json('POST', '/support', values)),
    ],
  );
}
