'use client';

import { t } from '@/lib/i18n';
import { useState } from 'react';
import { download } from '@/lib/api';
import { Action, Card, Table, useLoad, words } from '@/lib/ui';
import { useWorkspace } from '../layout';

export default function Reports() {
  const { base } = useWorkspace();
  const keys = useLoad(`${base}/reports`);
  const [key, setKey] = useState('register');
  const [by, setBy] = useState('category');
  const report = useLoad(`${base}/reports/${key}`);
  const costs = useLoad<any[]>(`${base}/analytics/costs?by=${by}`);
  const names: string[] = Array.isArray(keys.data) ? keys.data : Object.keys(keys.data ?? {});
  const most = Math.max(1, ...(costs.data ?? []).map(c => Number(c.total)));
  return (
    <>
      <h1>{t("Reports")}</h1>
      <Card title="Cost of ownership">
        <label>By{' '}
          <select value={by} onChange={e => setBy(e.target.value)}>
            {['asset', 'category', 'location', 'department', 'month'].map(v => <option key={v}>{v}</option>)}
          </select>
        </label>
        <Table rows={costs.data} empty="No costs recorded." columns={[
          'label', 'currency', 'purchase', 'maintenance', 'repair', 'other', 'recoveries', 'total',
          ['Share', r => <div aria-hidden style={{ background: 'var(--teal)', height: 10, width: `${Math.max(2, (Number(r.total) / most) * 160)}px` }} />],
        ]} />
        <small>{t("Recorded actual amounts. Unfinished repairs are estimates and are not included in totals.")}</small>
      </Card>
      <Card title="Reports">
        <div className="bar">
          <select aria-label="Report" value={key} onChange={e => setKey(e.target.value)}>
            {names.map(n => <option key={n} value={n}>{words(n.toUpperCase().replaceAll('-', '_'))}</option>)}
          </select>
          {['csv', 'pdf'].map(f => <Action key={f} plain run={() => download(`${base}/reports/${key}?format=${f}`)}>Download {f.toUpperCase()}</Action>)}
        </div>
        <Table rows={report.data?.rows.map((r: string[]) => Object.fromEntries(r.map((v, i) => [i, v])))} empty="Nothing to report."
          columns={(report.data?.columns ?? []).map((title: string, i: number) => [title, (r: any) => words(r[i])])} />
      </Card>
    </>
  );
}
