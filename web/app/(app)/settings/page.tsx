'use client';

import { t } from '@/lib/i18n';
import { useRouter } from 'next/navigation';
import { useState } from 'react';
import { api, download } from '@/lib/api';
import { Action, Card, Form, Table, useLoad } from '@/lib/ui';
import { useWorkspace } from '../layout';
import { applyPrefs } from '@/lib/prefs';
import { TwoStep } from './two-step';
import { Categories, MemberAccess, Statuses } from './register';
import { Help } from './help';

const roles = ['OWNER', 'ADMIN', 'MANAGER', 'STAFF', 'MEMBER'];
const topics = ['asset', 'purchase', 'warranty', 'claim', 'document', 'maintenance', 'repair', 'inspection', 'component', 'assignment', 'movement', 'ownership'];

export default function Settings() {
  const { ws, base, all, reload } = useWorkspace();
  const router = useRouter();
  const me = useLoad(`/users/me`);
  const sessions = useLoad(`/auth/sessions`);
  const consents = useLoad<any[]>(`/users/me/consents`);
  const push = consents.data?.find(c => c.purpose === 'PUSH_NOTIFICATIONS');
  const members = useLoad(`/workspaces/${ws.id}/members`);
  const admin = ws.role === 'OWNER' || ws.role === 'ADMIN';
  const invitations = useLoad(admin ? `/workspaces/${ws.id}/invitations` : null);
  const keys = useLoad(admin ? `${base}/api-keys` : null);
  const hooks = useLoad(admin ? `${base}/webhooks` : null);
  const [secret, setSecret] = useState('');
  const [access, setAccess] = useState<any>();
  const reading = consents.data?.find(c => c.purpose === 'AUTOMATIC_READING');
  const u = me.data;
  return (
    <>
      <h1>{t("Settings")}</h1>
      {u && (
        <Card title={`Profile · ${u.email}`}>
          <Form submit="Save profile" fields={[
            { name: 'displayName', label: 'Name', value: u.displayName }, { name: 'currency', value: u.currency },
            { name: 'timeZone', value: u.timeZone }, { name: 'language', type: 'select', value: u.language, options: [['en', 'English'], ['si', 'සිංහල'], ['ta', 'தமிழ்']] },
          ]} onSubmit={async v => { await api('PATCH', '/users/me', v); return 'Saved.'; }} />
          <Form submit="Save display settings" fields={[
            { name: 'theme', type: 'select', value: u.theme, options: ['SYSTEM', 'LIGHT', 'DARK'] },
            { name: 'dateFormat', type: 'select', value: u.dateFormat, options: [['AUTO', t('Follow this device')], ['DMY', '31/12/2026'], ['MDY', '12/31/2026'], ['YMD', '2026-12-31']] },
            { name: 'units', type: 'select', value: u.units, options: ['METRIC', 'IMPERIAL'] },
            { name: 'defaultWorkspaceId', label: 'Default workspace', type: 'select', value: u.defaultWorkspaceId, options: all.map(w => [w.id, w.name]) },
            { name: 'largeText', type: 'checkbox', value: u.largeText },
            { name: 'reducedMotion', type: 'checkbox', value: u.reducedMotion },
          ]} onSubmit={async v => { applyPrefs(await api('PATCH', '/users/me', v)); me.reload(); return 'Saved.'; }} />
          <Form submit="Change password" fields={[
            { name: 'currentPassword', type: 'password', required: true }, { name: 'newPassword', type: 'password', required: true },
          ]} onSubmit={async v => { await api('POST', '/auth/change-password', v); sessions.reload(); return 'Password changed.'; }} />
        </Card>
      )}
      {push && (
        <Card title="Privacy">
          <p className="muted">{t("Phone notifications are delivered through Google, which receives their text. They are off unless you agree.")}</p>
          <p>{t("Phone notifications")}: <b>{t(push.granted ? 'Allowed' : 'Not allowed')}</b></p>
          <Action plain run={() => api('PUT', '/users/me/consents/PUSH_NOTIFICATIONS', { granted: !push.granted }).then(consents.reload)}>
            {push.granted ? 'Withdraw' : 'Allow'}
          </Action>
          {reading && (
            <>
              <p className="muted">{t("Automatic reading suggests details from your documents. It runs on this service; nothing is sent elsewhere.")}</p>
              <p>{t("Automatic reading")}: <b>{t(reading.granted ? 'On' : 'Off')}</b></p>
              <Action plain run={() => api('PUT', '/users/me/consents/AUTOMATIC_READING', { granted: !reading.granted }).then(consents.reload)}>
                {reading.granted ? 'Turn off' : 'Turn on'}
              </Action>
            </>
          )}
        </Card>
      )}
      <TwoStep />
      <Card title="New workspace" addLabel="Create" add={close => (
        <Form submit="Create workspace" fields={[
          { name: 'name', required: true }, { name: 'type', type: 'select', required: true, options: ['HOUSEHOLD', 'BUSINESS', 'SERVICE_PROVIDER'] },
        ]} onSubmit={async v => { await api('POST', '/workspaces', v); await reload(); close(); }} />
      )}>
        <p className="muted">{t("Use a household or business workspace to manage things together.")}</p>
      </Card>
      <Card title={`Members of ${ws.name}`} addLabel="Invite" add={admin ? close => (
        <Form submit="Send invitation" fields={[{ name: 'email', type: 'email', required: true }, { name: 'role', type: 'select', required: true, options: roles }]}
          onSubmit={async v => { await api('POST', `/workspaces/${ws.id}/invitations`, v); invitations.reload(); close(); }} />
      ) : undefined}>
        <Table rows={members.data} empty="—" columns={['displayName', 'email', 'role', 'joinedAt']}
          actions={admin ? r => (
            <>
              <select aria-label={`Role of ${r.displayName}`} value={r.role} onChange={e =>
                api('PATCH', `/workspaces/${ws.id}/members/${r.id}`, { role: e.target.value }).then(members.reload, x => alert(x.message))}>
                {roles.map(role => <option key={role}>{role}</option>)}
              </select>
              {(r.role === 'MANAGER' || r.role === 'STAFF') && <button className="plain" onClick={() => setAccess(r)}>{t('Access')}</button>}
              <Action plain confirm={`Remove ${r.displayName}?`} run={() => api('DELETE', `/workspaces/${ws.id}/members/${r.id}`).then(members.reload)}>Remove</Action>
            </>
          ) : undefined} />
        {admin && <Table rows={invitations.data} empty="No open invitations." columns={['email', 'role', 'status', 'expiresAt']}
          actions={r => r.status === 'PENDING' && <Action plain run={() => api('DELETE', `/workspaces/${ws.id}/invitations/${r.id}`).then(invitations.reload)}>{t("Cancel")}</Action>} />}
      </Card>
      {access && <MemberAccess key={access.id} member={access} done={() => setAccess(undefined)} />}
      <Categories />
      {admin && <Statuses />}
      {admin && (
        <>
          {secret && <Card title="Copy this now. It is not shown again."><code style={{ wordBreak: 'break-all' }}>{secret}</code></Card>}
          <Card title="API keys" add={close => (
            <Form submit="Create key" fields={[{ name: 'name', required: true }, { name: 'canWrite', label: 'May add and change', type: 'checkbox' }, { name: 'expiresInDays', type: 'number', value: 90 }]}
              onSubmit={async v => { setSecret((await api('POST', `${base}/api-keys`, v)).key); keys.reload(); close(); }} />
          )}>
            <Table rows={keys.data} empty="No keys." columns={['name', 'canWrite', 'expiresAt', 'lastUsedAt', 'revokedAt']}
              actions={r => !r.revokedAt && <Action plain confirm="Revoke this key?" run={() => api('DELETE', `${base}/api-keys/${r.id}`).then(keys.reload)}>Revoke</Action>} />
          </Card>
          <Card title="Webhooks" add={close => (
            <Form submit="Add webhook" fields={[{ name: 'url', label: 'https address', required: true }, { name: 'topics', type: 'multi', options: topics.map(t => [t, t] as [string, string]) }]}
              onSubmit={async v => { setSecret((await api('POST', `${base}/webhooks`, v)).secret); hooks.reload(); close(); }} />
          )}>
            <Table rows={hooks.data} empty="No webhooks." columns={['url', 'topics']}
              actions={r => <Action plain confirm="Remove this webhook?" run={() => api('DELETE', `${base}/webhooks/${r.id}`).then(hooks.reload)}>Remove</Action>} />
          </Card>
        </>
      )}
      <Card title="Signed-in devices">
        <Table rows={sessions.data} empty="—" columns={['userAgent', 'ipAddress', 'lastUsedAt', 'current']}
          actions={r => !r.current && <Action plain run={() => api('DELETE', `/auth/sessions/${r.id}`).then(sessions.reload)}>{t("Sign out")}</Action>} />
      </Card>
      <Card title="Your data">
        <Action plain run={() => download('/users/me/export')}>Export my account data</Action>
        <p>{t("Closing your account removes your name, email and sign-in. Asset records stay. This cannot be undone.")}</p>
        <Form submit="Close my account" fields={[{ name: 'password', type: 'password', required: true }]} onSubmit={async v => {
          if (!window.confirm('Close your account permanently?')) return;
          await api('POST', '/users/me/close', v);
          router.replace('/login');
        }} />
      </Card>
      <Help />
    </>
  );
}
