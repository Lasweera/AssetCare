'use client';

import { useState } from 'react';
import { api } from '@/lib/api';
import { Action, Card, Failed, Form, Table, useLoad, words } from '@/lib/ui';

export function Requests({ canUnpublish }: { canUnpublish?: boolean }) {
  const requests = useLoad<any[]>('/admin/support');
  const [answering, setAnswering] = useState<any>();
  return (
    <Card title="Support requests and abuse reports">
      <Failed error={requests.error} />
      <Table rows={requests.data} empty="No requests."
        columns={['createdAt', 'kind', 'status', ['From', r => r.from ?? 'Public page'], 'about', 'subject', 'message', 'reply']}
        actions={r => (
          <>
            <button className="plain" onClick={() => setAnswering(r)}>Answer</button>
            {canUnpublish && r.assetId && (
              <Action plain confirm={`Make the public pages of ${r.about} private?`}
                run={() => api('POST', `/admin/support/${r.id}/unpublish`).then(requests.reload)}>Take down page</Action>
            )}
          </>
        )} />
      {answering && <Form key={answering.id} submit="Save answer" fields={[
        { name: 'reply', label: `Answer to: ${answering.subject}`, type: 'textarea', required: true, value: answering.reply },
        { name: 'resolved', type: 'checkbox', value: true },
      ]} onSubmit={async v => {
        await api('POST', `/admin/support/${answering.id}`, v);
        setAnswering(undefined);
        requests.reload();
      }} />}
    </Card>
  );
}

const measures: Record<string, string> = {
  registeredUsers: 'Registered users', addedAnAsset: 'Added an asset', uploadedADocument: 'Uploaded a document',
  recordedMaintenance: 'Recorded maintenance', monthlyActiveUsers: 'Active in 30 days',
  assetsPerWorkspace: 'Assets per workspace', remindersRead30d: 'Reminders read in 30 days',
  maintenanceCompleted30d: 'Maintenance completed in 30 days', activeBusinessWorkspaces: 'Active business workspaces',
  assetsPerBusiness: 'Assets per business', businessMembers: 'Business members', completedAudits: 'Completed audits',
  serviceRecords: 'Repair records', requests: 'Requests', server_errors: 'Server errors',
  sync_ok: 'Phone changes saved', sync_failed: 'Phone changes refused', upload_failures: 'Document uploads refused',
  qr_scans: 'Label scans', timeline_views: 'Timeline views',
};

/** Categories, connections, notification delivery, workspaces and usage. */
export function Running() {
  const categories = useLoad<any[]>('/admin/categories');
  const integrations = useLoad<any[]>('/admin/integrations');
  const delivery = useLoad('/admin/notifications');
  const workspaces = useLoad<any[]>('/admin/workspaces');
  const usage = useLoad('/admin/usage');
  const [renaming, setRenaming] = useState<any>();
  const d = delivery.data;
  const u = usage.data;
  const day30: Record<string, number> = Object.fromEntries((u?.last30Days ?? []).map((c: any) => [c.name, c.total]));
  const percent = (bad: number, all: number) => (all ? `${((bad / all) * 100).toFixed(1)}%` : '—');
  const rows = (group: Record<string, unknown> = {}) =>
    Object.entries(group).map(([k, v]) => <li key={k}>{measures[k] ?? k}: {words(v)}</li>);
  return (
    <>
      <Card title="Usage">
        <Failed error={usage.error} />
        {u && (
          <>
            <h3>Activation</h3><ul>{rows(u.activation)}</ul>
            <h3>Engagement</h3><ul>{rows(u.engagement)}</ul>
            <h3>Business</h3><ul>{rows(u.business)}</ul>
            <h3>Reliability, last 30 days</h3>
            <ul>
              {rows(day30)}
              <li>Server error rate: {percent(day30.server_errors ?? 0, day30.requests ?? 0)}</li>
              <li>Phone changes saved: {percent(day30.sync_ok ?? 0, (day30.sync_ok ?? 0) + (day30.sync_failed ?? 0))}</li>
            </ul>
            <p className="muted">Totals only. Nothing here is linked to a person.</p>
          </>
        )}
      </Card>
      <Card title="Notification delivery">
        <Failed error={delivery.error} />
        {d && (
          <p>
            Email: {d.emailConfigured ? 'set up' : 'not set up'} · Phone push: {d.pushConfigured ? 'set up' : 'not set up'}
            {' '}· Created in 7 days: {d.created7d} · Read: {d.read7d} · Emails waiting: {d.emailsWaiting}
            {d.oldestWaiting ? ` (oldest ${words(d.oldestWaiting)})` : ''} · Pushes sent: {d.pushesSent7d}
            {' '}· Phones registered: {d.devices} · Webhooks waiting: {d.webhooksPending} · failed: {d.webhooksFailed7d}
          </p>
        )}
      </Card>
      <Card title="Categories for everyone">
        <Table rows={categories.data} empty="No categories." columns={['name', 'parent', 'assets']}
          actions={r => (
            <>
              <button className="plain" onClick={() => setRenaming(r)}>Rename</button>
              <Action plain confirm={`Remove ${r.name}?`}
                run={() => api('DELETE', `/admin/categories/${r.id}`).then(categories.reload)}>Remove</Action>
            </>
          )} />
        {renaming && <Form key={renaming.id} submit="Rename" fields={[{ name: 'name', required: true, value: renaming.name }]}
          onSubmit={async v => { await api('POST', `/admin/categories/${renaming.id}`, v); setRenaming(undefined); categories.reload(); }} />}
        <Form submit="Add category" fields={[
          { name: 'name', label: 'New category', required: true },
          { name: 'parentId', label: 'Under', type: 'select',
            options: (categories.data ?? []).filter(c => !c.parentId).map(c => [c.id, c.name] as [string, string]) },
        ]} onSubmit={async v => { await api('POST', '/admin/categories', v); categories.reload(); }} />
      </Card>
      <Card title="Integrations">
        <Table rows={integrations.data} empty="Nothing connected." columns={['workspace', 'kind', 'detail', 'lastUsedAt', 'failed']}
          actions={r => <Action plain confirm={`Disconnect ${r.detail} from ${r.workspace}? It stops at once.`}
            run={() => api('DELETE', `/admin/integrations/${r.id}`).then(integrations.reload)}>Disconnect</Action>} />
      </Card>
      <Card title="Workspaces">
        <Table rows={workspaces.data} empty="None." columns={['name', 'type', 'members', 'assets', 'createdAt']} />
      </Card>
    </>
  );
}
