'use client';

import { t } from '@/lib/i18n';
import Link from 'next/link';
import { useEffect, useState } from 'react';
import { api, download } from '@/lib/api';
import { Action, Card, Failed, Form, Table, conditions, statuses, useLoad, words } from '@/lib/ui';
import { useWorkspace } from '../layout';
import { Badge, Photo, warrantyState } from './badges';
import { categoryName } from '../settings/register';

export default function Assets() {
  const { base } = useWorkspace();
  const [query, setQuery] = useState('');
  const [page, setPage] = useState(0);
  const [picked, setPicked] = useState<string[]>([]);
  const [sort, setSort] = useState('created');
  const [grid, setGrid] = useState(false);
  const list = useLoad(`${base}/assets?${query}&page=${page}&sort=${sort}`);
  const warranties = useLoad<any[]>(`${base}/warranties`);
  useEffect(() => setGrid(localStorage.getItem('ac-grid') === '1'), []);
  const categories = useLoad(`${base}/categories`);
  const locations = useLoad(`${base}/locations`);
  const saved = useLoad(`${base}/saved-filters`);
  // For members who do not see the whole register.
  const shared = useLoad<any[]>(`${base}/shared-assets`);
  const current = new URLSearchParams(query);
  const items: any[] | undefined = list.data?.items;
  const category = (r: any) => categoryName(categories.data, r.categoryId);
  const place = (r: any) => words(locations.data?.find((l: any) => l.id === r.locationId)?.name);
  const pick = (r: any) => (
    <input type="checkbox" aria-label={`Select ${r.name}`} checked={picked.includes(r.id)}
      onChange={e => setPicked(e.target.checked ? [...picked, r.id] : picked.filter(i => i !== r.id))} />
  );

  /** One request each, so a failure names the item and leaves the rest as they were. */
  async function onEach(change: (asset: any) => Promise<unknown>) {
    for (const id of picked) await change(await api('GET', `${base}/assets/${id}`));
    setPicked([]);
    list.reload();
  }

  return (
    <>
      <h1>{t("Assets")}</h1>
      {list.error && !!shared.data?.length && (
        <Card title="Open to you">
          <Table rows={shared.data} empty="—" columns={[['Name', r => <Link href={`/assets/${r.assetId}`}>{r.name}</Link>], 'brand', 'model', 'publicCode']} />
        </Card>
      )}
      <div className="bar">
        <Link className="button" href="/assets/new">{t("Add asset")}</Link>
        {picked.length > 0 && (
          <Action run={() => download(`${base}/labels`, 'POST', { assetIds: picked })}>Print {picked.length} labels</Action>
        )}
        {picked.length > 0 && (
          <Action plain run={() => download(`${base}/recovery-pack`, 'POST', { assetIds: picked })}>Recovery pack</Action>
        )}
        {picked.length > 0 && (
          <Action plain confirm="Archive the selected assets? Their history is kept."
            run={() => onEach(a => api('DELETE', `${base}/assets/${a.id}`))}>Archive selected</Action>
        )}
        {picked.length > 0 && (
          <label>{t('Set status')}{' '}
            <select value="" onChange={e => {
              const status = e.target.value;
              onEach(a => api('PUT', `${base}/assets/${a.id}`, { ...a, status, statusLabel: null })).catch(x => window.alert(x.message));
            }}>
              <option value="">—</option>
              {statuses.map(v => <option key={v} value={v}>{words(v)}</option>)}
            </select>
          </label>
        )}
        <Action plain run={() => download(`${base}/reports/register?format=csv`)}>Export CSV</Action>
        <label>{t('Sort by')}{' '}
          <select value={sort} onChange={e => { setSort(e.target.value); setPage(0); }}>
            <option value="created">{t('Newest')}</option>
            <option value="updated">{t('Recently updated')}</option>
            <option value="name">{t('Name')}</option>
          </select>
        </label>
        <button className="plain" aria-pressed={grid} onClick={() => {
          localStorage.setItem('ac-grid', grid ? '0' : '1');
          setGrid(!grid);
        }}>{t(grid ? 'Show as list' : 'Show as grid')}</button>
        {(saved.data ?? []).map((f: any) => (
          <button key={f.id} className="plain" onClick={() => { setQuery(f.query); setPage(0); }}>{f.name}</button>
        ))}
      </div>
      <details className="card filters" open={query ? true : undefined}>
        <summary>{t("Search and filter")}</summary>
        <Form key={query} submit="Apply" fields={[
          { name: 'q', label: 'Name, serial, brand, model, code', value: current.get('q') },
          { name: 'categoryId', label: 'Category', type: 'select', value: current.get('categoryId'), options: (categories.data ?? []).map((c: any) => [c.id, categoryName(categories.data, c.id)]) },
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
      </details>
      <Failed error={list.error} />
      {grid && items?.length ? (
        <div className="grid">
          {items.map(r => (
            <div className="tile" key={r.id}>
              <Photo path={`${base}/assets/${r.id}`} documentId={r.photoDocumentId} name={r.name} />
              <div>{pick(r)} <Link href={`/assets/${r.id}`}>{r.name}</Link></div>
              <small>{[r.brand, r.model].filter(Boolean).join(' ') || '—'} · {category(r)}</small>
              <small>{words(r.status)} · {words(r.condition)} · {place(r)}</small>
              <div><Badge state={warrantyState(warranties.data, r.id)} /></div>
            </div>
          ))}
        </div>
      ) : (
        <Table rows={items} empty="No assets here. Add one to start its history." columns={[
          ['Select', pick],
          ['Image', r => <Photo small path={`${base}/assets/${r.id}`} documentId={r.photoDocumentId} name={r.name} />],
          ['Name', r => <Link href={`/assets/${r.id}`}>{r.name}</Link>],
          ['Brand and model', r => [r.brand, r.model].filter(Boolean).join(' ') || '—'],
          ['Category', category],
          'status', 'condition',
          ['Warranty', r => <Badge state={warrantyState(warranties.data, r.id)} />],
          ['Location', place],
        ]} />
      )}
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
