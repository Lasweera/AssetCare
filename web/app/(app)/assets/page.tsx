'use client';

import { t } from '@/lib/i18n';
import Link from 'next/link';
import { useState } from 'react';
import { api, download } from '@/lib/api';
import { Action, Card, Failed, Form, Table, conditions, statuses, useLoad, words } from '@/lib/ui';
import { useWorkspace } from '../layout';

export default function Assets() {
  const { base } = useWorkspace();
  const [query, setQuery] = useState('');
  const [page, setPage] = useState(0);
  const [picked, setPicked] = useState<string[]>([]);
  const list = useLoad(`${base}/assets?${query}&page=${page}`);
  const categories = useLoad(`${base}/categories`);
  const locations = useLoad(`${base}/locations`);
  const saved = useLoad(`${base}/saved-filters`);
  const current = new URLSearchParams(query);

  return (
    <>
      <h1>{t("Assets")}</h1>
      <div className="bar">
        <Link className="button" href="/assets/new">{t("Add asset")}</Link>
        {picked.length > 0 && (
          <Action run={() => download(`${base}/labels`, 'POST', { assetIds: picked })}>Print {picked.length} labels</Action>
        )}
        {picked.length > 0 && (
          <Action plain run={() => download(`${base}/recovery-pack`, 'POST', { assetIds: picked })}>Recovery pack</Action>
        )}
        <Action plain run={() => download(`${base}/reports/register?format=csv`)}>Export CSV</Action>
        {(saved.data ?? []).map((f: any) => (
          <button key={f.id} className="plain" onClick={() => { setQuery(f.query); setPage(0); }}>{f.name}</button>
        ))}
      </div>
      <Card title="Search and filter">
        <Form key={query} submit="Apply" fields={[
          { name: 'q', label: 'Name, serial, brand, model, code', value: current.get('q') },
          { name: 'categoryId', label: 'Category', type: 'select', value: current.get('categoryId'), options: (categories.data ?? []).map((c: any) => [c.id, c.name]) },
          { name: 'status', type: 'select', options: statuses, value: current.get('status') },
          { name: 'condition', type: 'select', options: conditions, value: current.get('condition') },
          { name: 'locationId', label: 'Location', type: 'select', value: current.get('locationId'), options: (locations.data ?? []).map((l: any) => [l.id, l.name]) },
          { name: 'warranty', type: 'select', options: ['active', 'expiring', 'expired', 'none'], value: current.get('warranty') },
          { name: 'maintenance', type: 'select', options: ['overdue', 'due', 'scheduled', 'none'], value: current.get('maintenance') },
          { name: 'purchasedFrom', type: 'date', value: current.get('purchasedFrom') },
          { name: 'purchasedTo', type: 'date', value: current.get('purchasedTo') },
          { name: 'priceMin', label: 'Price from', type: 'number', value: current.get('priceMin') },
          { name: 'priceMax', label: 'Price to', type: 'number', value: current.get('priceMax') },
          { name: 'saveAs', label: 'Save this filter as' },
        ]} onSubmit={async ({ saveAs, ...v }) => {
          const next = new URLSearchParams(v as Record<string, string>).toString();
          if (saveAs && next) {
            await api('POST', `${base}/saved-filters`, { name: saveAs, query: next });
            saved.reload();
          }
          setQuery(next);
          setPage(0);
        }}>
          {query && <button type="button" className="plain" onClick={() => setQuery('')}>{t("Clear")}</button>}
        </Form>
      </Card>
      <Failed error={list.error} />
      <Table rows={list.data?.items} empty="No assets here. Add one to start its history." columns={[
        ['Select', r => (
          <input type="checkbox" aria-label={`Select ${r.name}`} checked={picked.includes(r.id)}
            onChange={e => setPicked(e.target.checked ? [...picked, r.id] : picked.filter(i => i !== r.id))} />
        )],
        ['Name', r => <Link href={`/assets/${r.id}`}>{r.name}</Link>],
        ['Brand and model', r => [r.brand, r.model].filter(Boolean).join(' ') || '—'],
        ['Category', r => words(categories.data?.find((c: any) => c.id === r.categoryId)?.name)],
        'status', 'condition',
        ['Location', r => words(locations.data?.find((l: any) => l.id === r.locationId)?.name)],
      ]} />
      {list.data && list.data.total > list.data.size && (
        <div className="bar">
          <button className="plain" disabled={!page} onClick={() => setPage(page - 1)}>{t("Previous")}</button>
          <span>Page {page + 1} of {Math.ceil(list.data.total / list.data.size)}</span>
          <button className="plain" disabled={(page + 1) * list.data.size >= list.data.total} onClick={() => setPage(page + 1)}>Next</button>
        </div>
      )}
    </>
  );
}
