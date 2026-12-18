'use client';

import { t } from '@/lib/i18n';
import Link from 'next/link';
import { useEffect, useState } from 'react';
import { api, blobUrl } from '@/lib/api';
import { Action, Card, Form, Table, useLoad } from '@/lib/ui';
import { useWorkspace } from '../layout';

export default function Business() {
  const { base } = useWorkspace();
  const profile = useLoad(`${base}/profile`);
  const locations = useLoad<any[]>(`${base}/locations`);
  const departments = useLoad<any[]>(`${base}/departments`);
  const employees = useLoad<any[]>(`${base}/employees`);
  const movements = useLoad(`${base}/movements`);
  const audits = useLoad(`${base}/audits`);
  const mine = useLoad(`${base}/my-assets`);
  const handovers = useLoad(`${base}/handovers`);
  const [editing, setEditing] = useState<any>();
  const [logo, setLogo] = useState('');
  const loadLogo = () => blobUrl(`${base}/logo`).then(setLogo, () => setLogo(''));
  useEffect(() => { loadLogo(); }, [base]);
  const p = profile.data;
  const named = (list: any[] | undefined): [string, string][] => (list ?? []).map(x => [x.id, x.name]);

  return (
    <>
      <h1>{t("Business and household")}</h1>
      <Card title="Assigned to me">
        <Table rows={mine.data} empty="Nothing is assigned to you." columns={['name', 'brand', 'model', 'location', 'dueBackOn']}
          actions={r => <Action plain run={async () => {
            const issue = window.prompt('What is damaged?');
            if (issue) await api('POST', `${base}/my-assets/${r.assetId}/damage`, { issue });
          }}>{t("Report damage")}</Action>} />
      </Card>
      {p !== undefined && (
        <Card title="Organisation profile">
          {logo && <img className="thumb" src={logo} alt="Organisation logo" />}
          <Form submit="Save profile" fields={[
            { name: 'industry', value: p?.industry }, { name: 'contactEmail', type: 'email', value: p?.contactEmail },
            { name: 'contactPhone', value: p?.contactPhone }, { name: 'address', type: 'textarea', value: p?.address },
          ]} onSubmit={async v => { await api('PUT', `${base}/profile`, v); return 'Saved.'; }} />
          <Form submit="Upload logo" fields={[{ name: 'file', label: 'Logo (PNG or JPEG, under 256 KB)', type: 'file', required: true }]}
            onSubmit={async v => { const body = new FormData(); body.append('file', v.file); await api('PUT', `${base}/logo`, body); await loadLogo(); }} />
        </Card>
      )}
      <Card title="Locations" add={close => (
        <Form submit="Add location" fields={[{ name: 'name', required: true }, { name: 'address' }]}
          onSubmit={async v => { await api('POST', `${base}/locations`, v); locations.reload(); close(); }} />
      )}>
        <Table rows={locations.data} empty="No locations yet." columns={['name', 'address']}
          actions={r => <Action plain confirm={`Remove ${r.name}?`} run={() => api('DELETE', `${base}/locations/${r.id}`).then(locations.reload)}>Remove</Action>} />
      </Card>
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
      <Card title="Movements">
        <Table rows={movements.data} empty="No movements." columns={['movedAt', 'assetName', 'fromLocation', 'toLocation', 'reason', 'status']}
          actions={r => r.status === 'PENDING' && (
            <>
              <Action run={() => api('POST', `${base}/movements/${r.id}/decision`, { approved: true }).then(movements.reload)}>Approve</Action>
              <Action plain run={() => api('POST', `${base}/movements/${r.id}/decision`, { approved: false }).then(movements.reload)}>{t("Reject")}</Action>
            </>
          )} />
      </Card>
      <Card title="Inventory audits" add={close => (
        <Form submit="Start audit" fields={[
          { name: 'name', required: true }, { name: 'locationId', label: 'Only this location', type: 'select', options: named(locations.data) },
          { name: 'scheduledOn', type: 'date' },
        ]} onSubmit={async v => { await api('POST', `${base}/audits`, v); audits.reload(); close(); }} />
      )}>
        <Table rows={audits.data} empty="No audits yet." columns={[['Audit', r => <Link href={`/audits/${r.id}`}>{r.name}</Link>], 'status', 'scheduledOn', 'total', 'pending', 'discrepancies']} />
      </Card>
      <Card title="Sales to hand over to customers" addLabel="New handover" add={close => (
        <Form submit="Send to customer" fields={[
          { name: 'recipientEmail', label: 'Customer email', type: 'email', required: true }, { name: 'name', label: 'Product', required: true },
          { name: 'brand' }, { name: 'model' }, { name: 'serialNumber' }, { name: 'purchasedOn', type: 'date' },
          { name: 'price', type: 'number' }, { name: 'currency', value: 'LKR' }, { name: 'invoiceNumber' }, { name: 'warrantyMonths', type: 'number' },
        ]} onSubmit={async v => { await api('POST', `${base}/handovers`, v); handovers.reload(); close(); }} />
      )}>
        <Table rows={handovers.data} empty="None sent." columns={['name', 'recipientEmail', 'serialNumber', 'status', 'expiresAt']}
          actions={r => r.status === 'PENDING' && <Action plain run={() => api('POST', `${base}/handovers/${r.id}/cancel`).then(handovers.reload)}>{t("Cancel")}</Action>} />
      </Card>
    </>
  );
}
