'use client';

import { t } from '@/lib/i18n';
import { useParams } from 'next/navigation';
import { useEffect, useState } from 'react';
import { api, blobUrl } from '@/lib/api';
import { Action, Card, Failed, Form, Table, useLoad, words } from '@/lib/ui';
import { useWorkspace } from '../../layout';
import { assetBody, assetFields } from '../fields';
import { Components, Documents, Inspections, Money, Purchases, Warranties } from './records';
import { Custody, Maintenance, Repairs, Sharing, Passport } from './work';

const tabs = ['Overview', 'Timeline', 'Documents', 'Purchase', 'Warranty', 'Maintenance', 'Repairs', 'Inspections', 'Components', 'Costs', 'Custody', 'Sharing', 'Passport'];

export default function Asset() {
  const { id } = useParams<{ id: string }>();
  const { base } = useWorkspace();
  const path = `${base}/assets/${id}`;
  const asset = useLoad(path);
  const [tab, setTab] = useState('Overview');
  const [photo, setPhoto] = useState('');
  const a = asset.data;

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
      <h1>{a.name}</h1>
      <p className="muted">
        {[a.brand, a.model].filter(Boolean).join(' ')} · {a.publicCode} · {words(a.status)}
        {a.condition && ` · Condition: ${a.conditionLabel ?? words(a.condition)}`}
        {a.archivedAt && ' · Archived'}
      </p>
      {photo && <img className="thumb" src={photo} alt={`Photo of ${a.name}`} />}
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
  return (
    <Card title="Details">
      {categories.data && (
        <Form key={asset.version} submit="Save changes" fields={assetFields(categories.data, asset)} onSubmit={async v => {
          await api('PUT', path, { ...assetBody(v), version: asset.version, customFields: asset.customFields });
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
  const { data } = useLoad(`${path}/timeline?page=${page}`);
  const kinds = [...new Set<string>((data?.items ?? []).map((e: any) => e.type.split('.')[0]))];
  return (
    <Card title="History">
      <div className="bar">
        <label>Show{' '}
          <select value={kind} onChange={e => setKind(e.target.value)}>
            <option value="">Everything</option>
            {kinds.map(k => <option key={k} value={k}>{words(k.toUpperCase())}</option>)}
          </select>
        </label>
      </div>
      <Table rows={data?.items.filter((e: any) => !kind || e.type.startsWith(kind + '.'))} empty="No history yet."
        columns={[['When', r => words(r.occurredAt)], ['What happened', r => r.summary], 'verification', 'source']} />
      {data && data.total > data.size && (
        <div className="bar">
          <button className="plain" disabled={!page} onClick={() => setPage(page - 1)}>{t("Newer")}</button>
          <button className="plain" disabled={(page + 1) * data.size >= data.total} onClick={() => setPage(page + 1)}>Older</button>
        </div>
      )}
    </Card>
  );
}
