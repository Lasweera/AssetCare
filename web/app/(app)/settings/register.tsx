'use client';

import { useState } from 'react';
import { api } from '@/lib/api';
import { t } from '@/lib/i18n';
import { Action, Card, Failed, Form, Table, statuses, useLoad, words } from '@/lib/ui';
import { useWorkspace } from '../layout';

export const categoryName = (all: any[] | undefined, id: string) => {
  const found = all?.find(c => c.id === id);
  if (!found) return '—';
  const parent = all?.find(c => c.id === found.parentId);
  return parent ? `${parent.name} › ${found.name}` : found.name;
};

export function Categories() {
  const { base } = useWorkspace();
  const list = useLoad<any[]>(`${base}/categories`);
  const top = (list.data ?? []).filter(c => !c.parentId);
  return (
    <Card title="Categories" add={close => (
      <Form submit="Add" fields={[
        { name: 'name', required: true },
        { name: 'parentId', label: 'Inside category', type: 'select', options: top.map(c => [c.id, c.name] as [string, string]) },
      ]} onSubmit={async v => { await api('POST', `${base}/categories`, v); list.reload(); close(); }} />
    )}>
      <p className="muted">{t('Add your own categories, or subcategories inside an existing one.')}</p>
      <Table rows={list.data?.filter(c => c.custom)} empty="No categories of your own yet."
        columns={[['Name', r => categoryName(list.data, r.id)]]} />
    </Card>
  );
}

export function Statuses() {
  const { base } = useWorkspace();
  const list = useLoad<any[]>(`${base}/statuses`);
  return (
    <Card title="Statuses" add={close => (
      <Form submit="Add" fields={[
        { name: 'name', required: true },
        { name: 'base', label: 'Counts as', type: 'select', required: true, options: statuses },
      ]} onSubmit={async v => { await api('POST', `${base}/statuses`, v); list.reload(); close(); }} />
    )}>
      <p className="muted">{t('Your own names for stages of use. Each counts as one of the standard statuses in reports and filters.')}</p>
      <Table rows={list.data} empty="No statuses of your own yet." columns={['name', ['Counts as', r => words(r.base)]]}
        actions={r => <Action plain confirm="Remove this status?" run={() => api('DELETE', `${base}/statuses/${r.id}`).then(list.reload)}>Remove</Action>} />
    </Card>
  );
}

/** What a manager is responsible for, or which single assets a limited member may see. */
export function MemberAccess({ member, done }: { member: any; done: () => void }) {
  const { base } = useWorkspace();
  const access = useLoad(`${base}/members/${member.id}/access`);
  const locations = useLoad<any[]>(`${base}/locations`);
  const departments = useLoad<any[]>(`${base}/departments`);
  const [find, setFind] = useState('');
  const assets = useLoad(`${base}/assets?q=${encodeURIComponent(find)}&sort=name`);
  const [shares, setShares] = useState<Record<string, boolean>>();
  const current = shares ?? Object.fromEntries((access.data?.shares ?? []).map((s: any) => [s.assetId, s.canWrite]));
  const manager = member.role === 'MANAGER';
  const set = (id: string, value: boolean | undefined) => {
    const next = { ...current };
    if (value === undefined) delete next[id];
    else next[id] = value;
    setShares(next);
  };
  const named = (list: any[] | undefined): [string, string][] => (list ?? []).map(x => [x.id, x.name]);
  const a = access.data;
  if (!a) return <Card title={`Access of ${member.displayName}`}><Failed error={access.error} /></Card>;
  return (
    <Card title={`Access of ${member.displayName}`}>
      <p className="muted">{t(manager
        ? 'Leave both empty for the whole register. With one chosen, this manager only sees those assets and any ticked below.'
        : 'This member sees only the assets ticked below, and what is assigned to them.')}</p>
      <label>{t('Find an asset')}{' '}<input value={find} onChange={e => setFind(e.target.value)} /></label>
      <Table rows={assets.data?.items} empty="No assets found." columns={[
        'name',
        ['See', r => <input type="checkbox" aria-label={`See ${r.name}`} checked={r.id in current}
          onChange={e => set(r.id, e.target.checked ? false : undefined)} />],
        ['Change', r => <input type="checkbox" aria-label={`Change ${r.name}`} checked={current[r.id] === true}
          onChange={e => set(r.id, e.target.checked)} />],
      ]} />
      <Form submit="Save access" fields={manager ? [
        { name: 'limitLocationId', label: 'Responsible for location', type: 'select', value: a.limitLocationId, options: named(locations.data) },
        { name: 'limitDepartmentId', label: 'Responsible for department', type: 'select', value: a.limitDepartmentId, options: named(departments.data) },
      ] : []} key={`${locations.data?.length}-${departments.data?.length}`} onSubmit={async v => {
        await api('PUT', `${base}/members/${member.id}/access`,
          { ...v, shares: Object.entries(current).map(([assetId, canWrite]) => ({ assetId, canWrite })) });
        done();
      }} />
    </Card>
  );
}
