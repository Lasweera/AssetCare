'use client';

import { t } from '@/lib/i18n';
import { useParams } from 'next/navigation';
import { useEffect, useState } from 'react';
import { api, blobUrl, downloadLink } from '@/lib/api';
import { Action, Card, Failed, Form, Table, useLoad, words } from '@/lib/ui';
import { useWorkspace } from '../../layout';
import { Badge, warrantyState } from '../badges';
import { assetBody, assetFields } from '../fields';
import { Components, Documents, Inspections, Money, Purchases, Warranties } from './records';
import { Custody, Maintenance, Repairs, Sharing, Passport } from './work';

const tabs = ['Overview', 'Timeline', 'Documents', 'Purchase', 'Warranty', 'Maintenance', 'Repairs', 'Inspections', 'Components', 'Costs', 'Custody', 'Sharing', 'Passport'];

export default function Asset() {
  const { id } = useParams<{ id: string }>();
  const { base, ws } = useWorkspace();
  const path = `${base}/assets/${id}`;
  const purchases = useLoad<any[]>(`${path}/purchases`);
  const warranties = useLoad<any[]>(`${path}/warranties`);
  const locations = useLoad<any[]>(`${base}/locations`);
  const asset = useLoad(path);
  const [tab, setTab] = useState('Overview');
  const [photo, setPhoto] = useState('');
  const a = asset.data;

  // For the home screen's frequently opened list; nothing is lost if it fails.
  useEffect(() => { api('POST', `${path}/opened`).catch(() => {}); }, [path]);

  // Links from the home screen and lists open a particular tab.
  useEffect(() => {
    const wanted = new URLSearchParams(location.search).get('tab');
    if (wanted && tabs.includes(wanted)) setTab(wanted);
  }, [id]);

  useEffect(() => {
    if (a?.photoDocumentId) blobUrl(`${path}/documents/${a.photoDocumentId}/download`).then(setPhoto, () => setPhoto(''));
    else setPhoto('');
  }, [a?.photoDocumentId, path]);

  if (!a) return <><Failed error={asset.error} />{!asset.error && <p className="muted">{t("Loading…")}</p>}</>;
  const props = { path, asset: a, changed: asset.reload };
  return (
    <>
      <section className="card hero">
        {photo && <img className="thumb" src={photo} alt={`Photo of ${a.name}`} />}
        <div>
          <h1>{a.name}</h1>
          <p className="muted">
            {[[a.brand, a.model].filter(Boolean).join(' '), a.publicCode, a.statusLabel ?? words(a.status)].filter(Boolean).join(' · ')}
            {a.condition && ` · Condition: ${a.conditionLabel ?? words(a.condition)}`}
            {a.archivedAt && ' · Archived'}
          </p>
          <dl className="summary">
            <div><dt>{t('Purchase date')}</dt><dd>{words(purchases.data?.map(p => p.purchasedOn).filter(Boolean).sort()[0])}</dd></div>
            <div><dt>{t('Owner')}</dt><dd>{ws.name}</dd></div>
            <div><dt>{t('Location')}</dt><dd>{words(locations.data?.find(l => l.id === a.locationId)?.name)}</dd></div>
            <div><dt>{t('Condition')}</dt><dd>{words(a.conditionLabel ?? a.condition)}</dd></div>
            <div><dt>{t('Warranty')}</dt><dd><Badge state={warrantyState(warranties.data?.map(w => ({ ...w, assetId: a.id })), a.id)} /></dd></div>
            <div><dt>{t('QR code')}</dt><dd><button className="plain" onClick={() => setTab('Sharing')}>{t('Show or print')}</button></dd></div>
          </dl>
        </div>
      </section>
      <div className="tabs" role="tablist">
        {tabs.map(name => <button key={name} role="tab" aria-selected={name === tab} onClick={() => setTab(name)}>{t(name)}</button>)}
      </div>
      {tab === 'Overview' && <Overview {...props} />}
      {tab === 'Timeline' && <Timeline path={path} />}
      {tab === 'Documents' && <Documents {...props} />}
      {tab === 'Purchase' && <Purchases {...props} />}
      {tab === 'Warranty' && <Warranties {...props} />}
      {tab === 'Maintenance' && <Maintenance {...props} />}
      {tab === 'Repairs' && <Repairs {...props} />}
      {tab === 'Inspections' && <Inspections {...props} />}
      {tab === 'Components' && <Components {...props} />}
      {tab === 'Costs' && <Money {...props} />}
      {tab === 'Custody' && <Custody {...props} />}
      {tab === 'Sharing' && <Sharing {...props} />}
      {tab === 'Passport' && <Passport {...props} />}
    </>
  );
}

function Overview({ path, asset, changed }: { path: string; asset: any; changed: () => void }) {
  const { base } = useWorkspace();
  const categories = useLoad(`${base}/categories`);
  const own = useLoad<any[]>(`${base}/statuses`);
  return (
    <Card title="Details">
      {categories.data && own.data && (
        <Form key={asset.version} submit="Save changes" fields={assetFields(categories.data, asset, own.data)} onSubmit={async v => {
          await api('PUT', path, { ...assetBody(v), version: asset.version });
          changed();
          return 'Saved.';
        }} />
      )}
      {asset.archivedAt ? (
        <Action plain run={() => api('POST', `${path}/restore`).then(changed)}>{t("Restore")}</Action>
      ) : (
        <Action plain confirm="Archive this asset? Its history is kept." run={() => api('DELETE', path).then(changed)}>Archive</Action>
      )}
    </Card>
  );
}

function Timeline({ path }: { path: string }) {
  const [page, setPage] = useState(0);
  const [kind, setKind] = useState('');
  const { data } = useLoad(`${path}/timeline?page=${page}&kind=${kind}`);
  const documents = useLoad<any[]>(`${path}/documents`);
  const kinds = ['asset', 'purchase', 'document', 'warranty', 'claim', 'maintenance', 'repair', 'inspection', 'component', 'ownership', 'assignment', 'movement'];
  const related = (e: any) => (documents.data ?? []).filter(d => e.recordId && (d.id === e.recordId || d.recordId === e.recordId));
  return (
    <Card title="History">
      <div className="bar">
        <label>{t('Show')}{' '}
          <select value={kind} onChange={e => { setKind(e.target.value); setPage(0); }}>
            <option value="">{t('Everything')}</option>
            {kinds.map(k => <option key={k} value={k}>{words(k.toUpperCase())}</option>)}
          </select>
        </label>
      </div>
      <Table rows={data?.items} empty="No history yet." columns={[
        ['When', r => words(r.occurredAt)], ['What happened', r => r.summary],
        ['Who', r => r.actorName ?? (r.source === 'PROVIDER' ? t('Service provider') : '—')], 'verification',
        ['Related documents', r => related(r).map(d => (
          <Action key={d.id} plain run={() => downloadLink(`${path}/documents/${d.id}/link`)}>{d.title}</Action>
        ))],
      ]} />
      {data && data.total > data.size && (
        <div className="bar">
          <button className="plain" disabled={!page} onClick={() => setPage(page - 1)}>{t("Newer")}</button>
          <button className="plain" disabled={(page + 1) * data.size >= data.total} onClick={() => setPage(page + 1)}>{t("Older")}</button>
        </div>
      )}
    </Card>
  );
}
