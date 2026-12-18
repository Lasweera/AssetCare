'use client';

import { units } from '@/lib/prefs';
import { t } from '@/lib/i18n';
import { useState } from 'react';
import { api, blobUrl, download } from '@/lib/api';
import { Action, Card, Field, Form, Table, conditions, shareable, useLoad, words } from '@/lib/ui';
import { useWorkspace } from '../../layout';
import type { Props } from './records';

const work: Field[] = [
  { name: 'completedAt', type: 'datetime' }, { name: 'providerName', label: 'Service provider' },
  { name: 'cost', type: 'number' }, { name: 'currency', value: 'LKR' },
  { name: 'usageValue', label: 'Usage reading', type: 'number' }, { name: 'partsUsed' },
  { name: 'description', type: 'textarea' }, { name: 'notes', type: 'textarea' },
];
/** A currency without a cost is not sent. */
const tidy = (v: any) => (v.cost === undefined ? { ...v, currency: undefined } : v);

export function Maintenance({ path }: Props) {
  const plans = useLoad(`${path}/maintenance-plans`);
  const records = useLoad(`${path}/maintenance-records`);
  const readings = useLoad(`${path}/maintenance-readings`);
  const suggestions = useLoad<any[]>(`${path}/maintenance-suggestions`);
  const [doing, setDoing] = useState<any>();
  const reload = () => { plans.reload(); records.reload(); readings.reload(); };
  return (
    <>
      <Card title="Schedules" add={close => (
        <Form submit="Add schedule" fields={[
          { name: 'title', required: true },
          { name: 'purpose', type: 'select', options: ['MAINTENANCE', 'INSPECTION'] },
          { name: 'kind', label: 'Repeats', type: 'select', required: true, options: [['ONE_TIME', 'Once'], ['DATE_RECURRING', 'Every few days'], ['USAGE_BASED', 'By usage'], ['MANUAL_INSPECTION', 'Manual inspection']] },
          { name: 'intervalDays', label: 'Every how many days', type: 'number' }, { name: 'nextDueOn', label: 'Next due', type: 'date' },
          { name: 'usageUnit', hint: 'km, hours, pages…' }, { name: 'usageInterval', type: 'number' }, { name: 'nextDueUsage', label: 'Next due at reading', type: 'number' },
        ]} onSubmit={async v => { await api('POST', `${path}/maintenance-plans`, v); reload(); close(); }} />
      )}>
        {suggestions.data && (
          <div className="bar">
            {suggestions.data.map(s => (
              <Action key={s.title} plain confirm={`${s.source}.\nAdd "${s.title}" every ${s.intervalDays} days?`} run={async () => {
                const next = new Date(Date.now() + s.intervalDays * 86400000).toISOString().slice(0, 10);
                await api('POST', `${path}/maintenance-plans`, { title: s.title, kind: 'DATE_RECURRING', intervalDays: s.intervalDays, nextDueOn: next });
                reload();
              }}>Suggested: {s.title}</Action>
            ))}
          </div>
        )}
        <Table rows={plans.data} empty="Nothing scheduled. Add a schedule to be reminded."
          columns={['title', 'purpose', 'nextDueOn', 'nextDueUsage', 'due', 'active']}
          actions={r => r.active && (
            <>
              <button className="plain" onClick={() => setDoing(r)}>{t("Mark done")}</button>
              <Action plain confirm="Record this occurrence as missed?" run={() => api('POST', `${path}/maintenance-plans/${r.id}/miss`).then(reload)}>{t("Missed")}</Action>
            </>
          )} />
        {doing && <Form key={doing.id} submit={`Complete "${doing.title}"`} fields={work} onSubmit={async v => {
          await api('POST', `${path}/maintenance-plans/${doing.id}/complete`, tidy(v)); setDoing(undefined); reload();
        }} />}
      </Card>
      <Card title="Maintenance history" addLabel="Record work" add={close => (
        <Form submit="Record" fields={[
          { name: 'title', required: true },
          { name: 'status', type: 'select', required: true, value: 'COMPLETED', options: ['SCHEDULED', 'COMPLETED', 'MISSED', 'CANCELLED'] },
          { name: 'scheduledOn', type: 'date' }, ...work,
        ]} onSubmit={async ({ title, status, scheduledOn, ...rest }) => {
          await api('POST', `${path}/maintenance-records`, { title, status, scheduledOn, work: tidy(rest) }); reload(); close();
        }} />
      )}>
        <Table rows={records.data} empty="No maintenance recorded." columns={['title', 'status', 'scheduledOn', 'completedAt', 'providerName', 'cost']} />
      </Card>
      <Card title="Usage readings" add={close => (
        <Form submit="Add reading" fields={[{ name: 'unit', required: true, value: units() === 'IMPERIAL' ? 'miles' : 'km' }, { name: 'value', type: 'number', required: true }, { name: 'readAt', type: 'datetime' }]}
          onSubmit={async v => { await api('POST', `${path}/maintenance-readings`, v); reload(); close(); }} />
      )}>
        <Table rows={readings.data} empty="No readings." columns={['readAt', 'value', 'unit']} />
      </Card>
    </>
  );
}

const repairStatuses = ['REPORTED', 'AWAITING_INSPECTION', 'DIAGNOSED', 'AWAITING_APPROVAL', 'IN_PROGRESS', 'AWAITING_PARTS', 'COMPLETED', 'REJECTED', 'CANCELLED'];

export function Repairs({ path, changed }: Props) {
  const list = useLoad(`${path}/repairs`);
  const [open, setOpen] = useState<any>();
  const fields = (r: any = {}): Field[] => [
    { name: 'issue', required: true, value: r.issue }, { name: 'providerName', label: 'Service provider', value: r.providerName },
    { name: 'technician', value: r.technician }, { name: 'labourCost', type: 'number', value: r.labourCost },
    { name: 'partsCost', type: 'number', value: r.partsCost }, { name: 'currency', value: r.currency ?? 'LKR' },
    { name: 'description', type: 'textarea', value: r.description }, { name: 'diagnosis', type: 'textarea', value: r.diagnosis },
    { name: 'actions', label: 'Work done', type: 'textarea', value: r.actions },
  ];
  const done = () => { list.reload(); changed(); setOpen(undefined); };
  return (
    <>
      <Card title="Repairs" addLabel="Report a problem" add={close => (
        <Form submit="Report" fields={fields()} onSubmit={async v => { await api('POST', `${path}/repairs`, v); done(); close(); }} />
      )}>
        <Table rows={list.data} empty="No repairs. Report a problem to start one."
          columns={['issue', 'status', 'verification', 'providerName', 'totalCost', 'reportedAt']}
          actions={r => !r.fromPreviousOwner && <button className="plain" onClick={() => setOpen(r)}>{t("Open")}</button>} />
      </Card>
      {open && (
        <>
          <Card title={`Repair: ${open.issue}`}>
            <Form key={`${open.id}-${open.version}`} submit="Save details" fields={fields(open)} onSubmit={async v => {
              await api('PUT', `${path}/repairs/${open.id}`, { ...v, version: open.version }); done();
            }} />
            <Form submit="Change status" fields={[{ name: 'status', type: 'select', required: true, options: repairStatuses }]}
              onSubmit={async v => { await api('POST', `${path}/repairs/${open.id}/status`, v); done(); }} />
            <div className="bar">
              <Action run={() => api('POST', `${path}/repairs/${open.id}/approval`, { approved: true }).then(done)}>Approve proposed work</Action>
              <Action plain run={() => api('POST', `${path}/repairs/${open.id}/approval`, { approved: false }).then(done)}>Decline proposal</Action>
              <Action run={() => api('POST', `${path}/repairs/${open.id}/review`, { approved: true }).then(done)}>Accept provider's record</Action>
              <Action plain run={() => api('POST', `${path}/repairs/${open.id}/review`, { approved: false }).then(done)}>Send record back</Action>
            </div>
          </Card>
          <Invitations key={open.id} path={`${path}/repairs/${open.id}/invitations`} />
        </>
      )}
    </>
  );
}

function Invitations({ path }: { path: string }) {
  const list = useLoad(path);
  return (
    <Card title="Invite a service provider" addLabel="Invite" add={close => (
      <Form submit="Send invitation" fields={[
        { name: 'providerEmail', type: 'email', required: true },
        { name: 'share', label: 'Also share', type: 'multi', options: ['REPAIR', 'COMPONENT'] },
      ]} onSubmit={async v => { await api('POST', path, v); list.reload(); close(); }} />
    )}>
      <Table rows={list.data} empty="No provider invited." columns={['providerEmail', 'status', 'expiresAt']}
        actions={r => r.live && <Action plain run={() => api('POST', `${path}/${r.id}/revoke`).then(list.reload)}>Withdraw</Action>} />
    </Card>
  );
}

export function Custody({ path, changed }: Props) {
  const { base } = useWorkspace();
  const assignments = useLoad<any[]>(`${path}/assignments`);
  const movements = useLoad(`${path}/movements`);
  const employees = useLoad<any[]>(`${base}/employees`);
  const departments = useLoad<any[]>(`${base}/departments`);
  const locations = useLoad<any[]>(`${base}/locations`);
  const held = assignments.data?.find(a => !a.returnedAt);
  const reload = () => { assignments.reload(); movements.reload(); changed(); };
  return (
    <>
      <Card title="Assignment">
        {held ? (
          <Form submit={`Check in from ${held.assigneeName}`} fields={[
            { name: 'condition', type: 'select', required: true, options: conditions }, { name: 'note' },
          ]} onSubmit={async v => { await api('POST', `${path}/assignments/return`, v); reload(); }} />
        ) : (
          <Form submit="Check out" fields={[
            { name: 'memberId', label: 'Person', type: 'select', options: (employees.data ?? []).map(e => [e.memberId, e.displayName]) },
            { name: 'departmentId', label: 'Or department, team, project', type: 'select', options: (departments.data ?? []).map(d => [d.id, d.name]) },
            { name: 'dueBackOn', type: 'date' }, { name: 'note' },
          ]} onSubmit={async v => { await api('POST', `${path}/assignments`, v); reload(); }} />
        )}
        <Table rows={assignments.data} empty="Never assigned." columns={['assigneeName', 'assignedAt', 'dueBackOn', 'returnedAt', 'returnCondition', 'note']} />
      </Card>
      <Card title="Location">
        <Form submit="Move" fields={[
          { name: 'toLocationId', label: 'To', type: 'select', required: true, options: (locations.data ?? []).map(l => [l.id, l.name]) },
          { name: 'reason' },
        ]} onSubmit={async v => { await api('POST', `${path}/movements`, v); reload(); }} />
        <Table rows={movements.data} empty="No movements." columns={['movedAt', 'fromLocation', 'toLocation', 'custodianName', 'reason', 'status']} />
      </Card>
    </>
  );
}

export function Sharing({ path, changed }: Props) {
  const codes = useLoad(`${path}/qr-codes`);
  const transfers = useLoad(`${path}/transfers`);
  const documents = useLoad<any[]>(`${path}/documents`);
  const photos = (documents.data ?? []).filter(d => d.type === 'PHOTO').map(d => [d.id, d.title] as [string, string]);
  const [image, setImage] = useState('');
  return (
    <>
      <Card title="QR codes" addLabel="New code" add={close => (
        <Form submit="Create code" fields={[
          { name: 'publicView', label: 'Anyone who scans it may see the fields ticked below', type: 'checkbox' },
          { name: 'publicFields', type: 'multi', options: ['name', 'brand', 'model', 'category', 'condition', 'warranty', 'history'] },
          { name: 'expiresAt', label: 'Stops working on', type: 'datetime' },
        ]} onSubmit={async v => { await api('POST', `${path}/qr-codes`, v); codes.reload(); close(); }} />
      )}>
        <Table rows={codes.data} empty="No code yet." columns={['url', 'publicView', 'publicFields', 'expiresAt', 'revokedAt']}
          actions={r => !r.revokedAt && (
            <>
              <Action plain run={async () => setImage(await blobUrl(`${path}/qr-codes/${r.id}/image`))}>Show</Action>
              <Action plain confirm="Revoke this code? Printed copies stop working." run={() => api('DELETE', `${path}/qr-codes/${r.id}`).then(codes.reload)}>Revoke</Action>
            </>
          )} />
        {image && <img src={image} alt="QR code" width={220} />}
      </Card>
      <Card title="Transfer ownership" addLabel="Start transfer" add={close => (
        <Form submit="Send to new owner" fields={[
          { name: 'recipientEmail', type: 'email', required: true },
          { name: 'share', label: 'History to pass on (private documents never go)', type: 'multi', options: shareable },
          ...(photos.length ? [{ name: 'photoIds', label: 'Or only these photographs', type: 'multi' as const, options: photos }] : []),
        ]} onSubmit={async v => {
          if (!window.confirm(`Once ${v.recipientEmail} accepts, this asset leaves your workspace. Continue?`)) return;
          await api('POST', `${path}/transfers`, v); transfers.reload(); changed(); close();
        }} />
      )}>
        <Table rows={transfers.data} empty="No transfers." columns={['recipientEmail', 'status', 'share', 'expiresAt']}
          actions={r => r.status === 'PENDING' && <Action plain run={() => api('POST', `${path}/transfers/${r.id}/cancel`).then(transfers.reload)}>{t("Cancel")}</Action>} />
      </Card>
    </>
  );
}

export function Passport({ path }: Props) {
  const { data } = useLoad(`${path}/passport`);
  const [chosen, setChosen] = useState<string[]>([]);
  const photos: any[] = data?.documents.filter((d: any) => d.type === 'PHOTO') ?? [];
  return (
    <Card title="Digital passport">
      <div className="bar">
        {['pdf', 'json', 'csv', 'condition'].map(f => (
          <Action key={f} plain={f !== 'pdf'} run={() => download(`${path}/passport/export?format=${f}${f === 'condition' ? chosen.map(id => `&photo=${id}`).join('') : ''}`)}>
            {f === 'condition' ? 'Condition report' : f.toUpperCase()}
          </Action>
        ))}
      </div>
      {!!photos.length && (
        <fieldset>
          <legend>{t('Photographs to put in the condition report (up to 8)')}</legend>
          {photos.map(d => (
            <label key={d.id} className="check">
              <input type="checkbox" checked={chosen.includes(d.id)} disabled={chosen.length >= 8 && !chosen.includes(d.id)}
                onChange={e => setChosen(e.target.checked ? [...chosen, d.id] : chosen.filter(i => i !== d.id))} /> {d.title}
            </label>
          ))}
        </fieldset>
      )}
      {data && (
        <>
          <p>Owners: {data.ownership.length} · Warranties: {data.warranties.length} · Repairs: {data.repairs.length} · Maintenance: {data.maintenance.length} · Inspections: {data.inspections.length} · Documents: {data.documents.length}</p>
          <Table rows={data.ownership} empty="—" columns={['from', 'to', ['Owner', r => (r.yours ? 'You' : 'An earlier owner')]]} />
          <p className="muted">{words('Entries are reported by owners unless marked otherwise.')}</p>
        </>
      )}
    </Card>
  );
}
