'use client';

import { t } from '@/lib/i18n';
import { useState } from 'react';
import { api } from '@/lib/api';
import { Action, Card, Failed, Form, Table, useLoad, words } from '@/lib/ui';
import { Requests, Running } from './operations';

export default function Admin() {
  const me = useLoad<{ role: string }>('/admin/me');
  if (!me.data) return <><h1>{t("Administration")}</h1><Failed error={me.error} /></>;
  // Support staff see the requests and nothing else.
  if (me.data.role === 'SUPPORT') return <><h1>{t("Administration")}</h1><Requests /></>;
  return <Everything />;
}

function Everything() {
  const [q, setQ] = useState('');
  const [page, setPage] = useState(0);
  const overview = useLoad('/admin/overview');
  const users = useLoad(`/admin/users?q=${encodeURIComponent(q)}&page=${page}`);
  const events = useLoad('/admin/audit');
  const checks = useLoad<any[]>('/admin/provider-verifications');
  const [checking, setChecking] = useState<any>();
  const o = overview.data;
  const act = (path: string) => () => api('POST', `/admin/users/${path}`).then(() => { users.reload(); events.reload(); });
  return (
    <>
      <h1>{t("Administration")}</h1>
      <Failed error={overview.error} />
      {o && (
        <Card title="Service">
          <p>
            Accounts: {o.users} · Active in 30 days: {o.activeUsers} · Workspaces: {o.workspaces} · Assets: {o.assets}
            {' '}· Documents: {o.documents} ({(o.storedBytes / 1048576).toFixed(1)} MB) · Emails waiting: {o.pendingEmails}
          </p>
        </Card>
      )}
      <Card title={`Accounts (${users.data?.total ?? 0})`}>
        <Form submit="Search" fields={[{ name: 'q', label: 'Name or email' }]} onSubmit={async v => { setQ(v.q ?? ''); setPage(0); }} />
        <Table rows={users.data?.items} empty="No accounts match."
          columns={['displayName', 'email', 'status', 'verified', ['Two-step', r => words(r.mfa)], 'workspaces', 'createdAt', 'lastSeenAt']}
          actions={r => (
            <>
              {r.status === 'ACTIVE' && <Action plain confirm={`Suspend ${r.email}? They are signed out at once.`} run={act(`${r.id}/suspend`)}>{t("Suspend")}</Action>}
              {r.status === 'SUSPENDED' && <Action plain run={act(`${r.id}/restore`)}>{t("Restore")}</Action>}
              {r.mfa && <Action plain confirm={`Turn off two-step sign-in for ${r.email}? Confirm who is asking first.`} run={act(`${r.id}/reset-mfa`)}>{t("Reset two-step")}</Action>}
            </>
          )} />
        <div className="bar">
          <button className="plain" disabled={!page} onClick={() => setPage(page - 1)}>{t("Previous")}</button>
          <button className="plain" disabled={(page + 1) * 50 >= (users.data?.total ?? 0)} onClick={() => setPage(page + 1)}>Next</button>
        </div>
      </Card>
      <Card title="Provider verification requests">
        <Table rows={checks.data} empty="No requests." columns={['email', 'providerName', 'organisation', 'evidence', 'status', 'note']}
          actions={r => <button className="plain" onClick={() => setChecking(r)}>{t('Decide')}</button>} />
        {checking && <Form key={checking.userId} submit="Record decision" fields={[
          { name: 'status', label: 'Decision', type: 'select', required: true, options: ['IDENTITY_VERIFIED', 'ORGANISATION_VERIFIED', 'REJECTED'] },
          { name: 'note', label: 'What you checked, or why not', required: true },
        ]} onSubmit={async v => {
          await api('POST', `/admin/provider-verifications/${checking.userId}`, v);
          setChecking(undefined); checks.reload(); events.reload();
        }} />}
      </Card>
      <Requests canUnpublish />
      <Running />
      <Card title="Recent sign-in and administration events">
        <Table rows={events.data} empty="Nothing yet." columns={['at', 'action', 'actor', 'ip']} />
      </Card>
    </>
  );
}
