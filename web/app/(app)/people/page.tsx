'use client';

import { t } from '@/lib/i18n';
import Link from 'next/link';
import { useState } from 'react';
import { api } from '@/lib/api';
import { Action, Card, Form, Table, useLoad } from '@/lib/ui';
import { useWorkspace } from '../layout';

export default function People() {
  const { base } = useWorkspace();
  const locations = useLoad<any[]>(`${base}/locations`);
  const departments = useLoad<any[]>(`${base}/departments`);
  const employees = useLoad<any[]>(`${base}/employees`);
  const [editing, setEditing] = useState<any>();
  const named = (list: any[] | undefined): [string, string][] => (list ?? []).map(x => [x.id, x.name]);
  return (
    <>
      <h1>{t("People")}</h1>
      <Card title="Departments, teams and projects" add={close => (
        <Form submit="Add" fields={[{ name: 'name', required: true }, { name: 'kind', type: 'select', options: ['DEPARTMENT', 'TEAM', 'PROJECT'] }]}
          onSubmit={async v => { await api('POST', `${base}/departments`, v); departments.reload(); close(); }} />
      )}>
        <Table rows={departments.data} empty="None yet." columns={['name', 'kind']}
          actions={r => <Action plain confirm={`Remove ${r.name}?`} run={() => api('DELETE', `${base}/departments/${r.id}`).then(departments.reload)}>Remove</Action>} />
      </Card>
      <Card title="People">
        <p className="muted">Invite people from <Link href="/settings">{t("Settings")}</Link>.</p>
        {editing && <Form key={editing.memberId} submit={`Save ${editing.displayName}`} fields={[
          { name: 'jobTitle', value: editing.jobTitle },
          { name: 'departmentId', label: 'Department', type: 'select', value: editing.departmentId, options: named(departments.data) },
          { name: 'locationId', label: 'Location', type: 'select', value: editing.locationId, options: named(locations.data) },
          { name: 'suspended', label: 'Access suspended', type: 'checkbox', value: editing.suspended },
        ]} onSubmit={async v => { await api('PUT', `${base}/employees/${editing.memberId}`, v); setEditing(undefined); employees.reload(); }} />}
        <Table rows={employees.data} empty="Only you so far." columns={['displayName', 'email', 'role', 'jobTitle', 'assignedAssets', 'suspended']}
          actions={r => <button className="plain" onClick={() => setEditing(r)}>{t("Edit")}</button>} />
      </Card>
    </>
  );
}
