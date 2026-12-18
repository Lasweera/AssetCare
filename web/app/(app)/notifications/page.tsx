'use client';

import { t } from '@/lib/i18n';
import Link from 'next/link';
import { useEffect } from 'react';
import { api } from '@/lib/api';
import { Action, Card, Form, Table, useLoad, words } from '@/lib/ui';
import { useWorkspace } from '../layout';

export default function Notifications() {
  const { all } = useWorkspace();
  const inbox = useLoad(`/notifications`);
  const settings = useLoad(`/notification-settings`);
  const s = settings.data;
  useEffect(() => { api('POST', '/notifications/refresh').then(inbox.reload, () => {}); }, []);
  return (
    <>
      <h1>{t("Notifications")}</h1>
      <Card title={`${inbox.data?.unread ?? 0} unread`}>
        <Action plain run={() => api('POST', '/notifications/read-all').then(inbox.reload)}>Mark all read</Action>
        <Table rows={inbox.data?.items} empty="Nothing yet. Reminders about warranties, maintenance and documents appear here."
          columns={[
            ['When', r => words(r.createdAt)],
            ['What', r => (
              <>
                <b style={{ fontWeight: r.readAt ? 400 : 700 }}>{r.title}</b><br />
                {r.assetId ? <Link href={`/assets/${r.assetId}?ws=${r.workspaceId}`}>{r.body}</Link> : r.body}
              </>
            )],
          ]}
          actions={r => !r.readAt && <Action plain run={() => api('POST', `/notifications/${r.id}/read`).then(inbox.reload)}>Mark read</Action>} />
      </Card>
      {s && (
        <Card title="What to send me">
          <Form submit="Save preferences" fields={[
            { name: 'remindDaysBefore', label: 'Remind me this many days ahead', type: 'number', required: true, value: s.remindDaysBefore },
            { name: 'quietFrom', label: 'Quiet from hour', type: 'number', value: s.quietFrom, hint: '0 to 23, in your time zone' },
            { name: 'quietTo', label: 'Until hour', type: 'number', value: s.quietTo },
            { name: 'inApp', label: 'Show in the app', type: 'multi', options: s.categories.map((c: any) => c.category), value: s.categories.filter((c: any) => c.inApp).map((c: any) => c.category) },
            { name: 'email', label: 'Send by email', type: 'multi', options: s.categories.map((c: any) => c.category), value: s.categories.filter((c: any) => c.email).map((c: any) => c.category) },
            { name: 'push', label: 'Send to my phone', type: 'multi', options: s.categories.map((c: any) => c.category), value: s.categories.filter((c: any) => c.push).map((c: any) => c.category) },
            { name: 'mutedWorkspaces', label: 'Mute these workspaces', type: 'multi', options: all.map(w => [w.id, w.name] as [string, string]), value: s.mutedWorkspaces },
          ]} onSubmit={async ({ inApp, email, push, ...v }) => {
            const categories = s.categories.map((c: any) => ({ category: c.category, inApp: inApp.includes(c.category), email: email.includes(c.category), push: push.includes(c.category) }));
            await api('PUT', '/notification-settings', { ...v, categories });
            settings.reload();
            return 'Saved.';
          }} />
        </Card>
      )}
    </>
  );
}
