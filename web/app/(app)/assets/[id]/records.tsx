'use client';

import { t } from '@/lib/i18n';
import { useState } from 'react';
import { api, blobUrl, downloadLink } from '@/lib/api';
import { Action, Card, Field, Form, Table, conditions, useLoad, words } from '@/lib/ui';

export type Props = { path: string; asset: any; changed: () => void };

const money: Field[] = [
  { name: 'price', type: 'number' },
  { name: 'currency', hint: 'Three letters, such as LKR' },
];

export function Purchases({ path }: Props) {
  const list = useLoad(`${path}/purchases`);
  const [editing, setEditing] = useState<any>();
  const fields = (p: any = {}): Field[] => [
    { name: 'purchasedOn', label: 'Purchase date', type: 'date', value: p.purchasedOn },
    { ...money[0], value: p.price }, { ...money[1], value: p.currency ?? 'LKR' },
    { name: 'vendor', value: p.vendor }, { name: 'location', label: 'Where bought', value: p.location },
    { name: 'invoiceNumber', value: p.invoiceNumber }, { name: 'paymentRef', label: 'Payment reference', value: p.paymentRef },
    { name: 'notes', type: 'textarea', value: p.notes },
  ];
  const save = (id?: string) => async (v: any) => {
    await api(id ? 'PUT' : 'POST', `${path}/purchases${id ? `/${id}` : ''}`, v);
    setEditing(undefined);
    list.reload();
  };
  return (
    <Card title="Purchases" add={close => <Form submit="Add purchase" fields={fields()} onSubmit={v => save()(v).then(close)} />}>
      {editing && <Form key={editing.id} submit="Save purchase" fields={fields(editing)} onSubmit={save(editing.id)} />}
      <Table rows={list.data} empty="No purchase recorded. Add one to keep proof of what you paid."
        columns={['purchasedOn', 'vendor', ['Price', r => (r.price == null ? '—' : `${r.currency} ${r.price}`)], 'invoiceNumber']}
        actions={r => !r.fromPreviousOwner && <button className="plain" onClick={() => setEditing(r)}>{t("Edit")}</button>} />
    </Card>
  );
}

export function Warranties({ path }: Props) {
  const list = useLoad(`${path}/warranties`);
  const [open, setOpen] = useState<any>();
  const fields = (w: any = {}): Field[] => [
    { name: 'name', required: true, value: w.name }, { name: 'provider', value: w.provider },
    { name: 'type', type: 'select', required: true, value: w.type, options: ['MANUFACTURER', 'RETAILER', 'EXTENDED', 'SERVICE_CONTRACT', 'PARTS', 'LABOUR'] },
    { name: 'startsOn', type: 'date', value: w.startsOn }, { name: 'endsOn', type: 'date', value: w.endsOn },
    { name: 'claimContact', value: w.claimContact },
    { name: 'coverage', type: 'textarea', value: w.coverage }, { name: 'exclusions', type: 'textarea', value: w.exclusions },
  ];
  return (
    <>
      <Card title="Warranties" add={close => (
        <Form submit="Add warranty" fields={fields()} onSubmit={async v => { await api('POST', `${path}/warranties`, v); list.reload(); close(); }} />
      )}>
        <Table rows={list.data} empty="No warranty recorded. Add one and you will be reminded before it ends."
          columns={['name', 'type', 'provider', 'endsOn', 'state']}
          actions={r => !r.fromPreviousOwner && <button className="plain" onClick={() => setOpen(r)}>{t("Open")}</button>} />
      </Card>
      {open && (
        <>
          <Card title={`Edit ${open.name}`}>
            <Form key={open.id} submit="Save warranty" fields={fields(open)} onSubmit={async v => {
              await api('PUT', `${path}/warranties/${open.id}`, { ...v, documentId: open.documentId, componentId: open.componentId });
              list.reload();
              return 'Saved.';
            }} />
          </Card>
          <Claims key={open.id} path={`${path}/warranties/${open.id}/claims`} />
        </>
      )}
    </>
  );
}

function Claims({ path }: { path: string }) {
  const list = useLoad(path);
  const [editing, setEditing] = useState<any>();
  const fields = (c: any = {}): Field[] => [
    { name: 'submittedOn', type: 'date', required: true, value: c.submittedOn }, { name: 'reference', value: c.reference },
    { name: 'status', type: 'select', value: c.status, options: ['SUBMITTED', 'IN_REVIEW', 'APPROVED', 'REJECTED', 'RESOLVED'] },
    { name: 'reason', type: 'textarea', required: true, value: c.reason }, { name: 'notes', type: 'textarea', value: c.notes },
    { name: 'resolution', type: 'textarea', value: c.resolution },
  ];
  return (
    <Card title="Claims" addLabel="New claim" add={close => (
      <Form submit="Record claim" fields={fields()} onSubmit={async v => { await api('POST', path, v); list.reload(); close(); }} />
    )}>
      {editing && <Form key={editing.id} submit="Save claim" fields={fields(editing)} onSubmit={async v => {
        await api('PUT', `${path}/${editing.id}`, v); setEditing(undefined); list.reload();
      }} />}
      <Table rows={list.data} empty="No claims." columns={['submittedOn', 'reference', 'reason', 'status']}
        actions={r => <button className="plain" onClick={() => setEditing(r)}>{t("Update")}</button>} />
    </Card>
  );
}

export const documentTypes = ['RECEIPT', 'INVOICE', 'WARRANTY', 'MANUAL', 'SPECIFICATION', 'SERVICE_REPORT', 'INSPECTION_REPORT', 'INSURANCE', 'PHOTO', 'OTHER'];

export function Documents({ path, asset, changed }: Props) {
  const list = useLoad<any[]>(`${path}/documents`);
  const [preview, setPreview] = useState<{ url: string; type: string; title: string }>();
  const [suggested, setSuggested] = useState<any>();
  const latest = (d: any) => d.versions[d.versions.length - 1];
  return (
    <>
      <Card title="Documents and photos" addLabel="Upload" add={close => (
        <Form submit="Upload" fields={[
          { name: 'file', type: 'file', required: true, hint: 'PDF, PNG, JPEG or WebP, up to 10 MB' },
          { name: 'type', type: 'select', required: true, options: documentTypes },
          { name: 'title', required: true }, { name: 'expiresOn', type: 'date' },
        ]} onSubmit={async ({ file, ...query }) => {
          const body = new FormData();
          body.append('file', file);
          await api('POST', `${path}/documents?${new URLSearchParams(query as Record<string, string>)}`, body);
          list.reload();
          close();
        }} />
      )}>
        <Table rows={list.data} empty="No documents. Upload receipts, manuals and photos to keep them with the item."
          columns={['title', 'type', 'expiresOn', ['Versions', r => r.versions.length]]}
          actions={r => (
            <>
              <Action plain run={async () => setPreview({ url: await blobUrl(`${path}/documents/${r.id}/download`), type: latest(r).mimeType, title: r.title })}>View</Action>
              <Action plain run={() => downloadLink(`${path}/documents/${r.id}/link`)}>Download</Action>
              {!r.fromPreviousOwner && r.type === 'PHOTO' && asset.photoDocumentId !== r.id && (
                <Action plain run={() => api('PUT', `${path}/photo`, { documentId: r.id }).then(changed)}>Use as main photo</Action>
              )}
              {!r.fromPreviousOwner && ['RECEIPT', 'INVOICE', 'WARRANTY', 'PHOTO'].includes(r.type) && (
                <Action plain run={async () => setSuggested(await api('GET', `${path}/documents/${r.id}/suggestions`))}>Read details</Action>
              )}
              {!r.fromPreviousOwner && (
                <Action plain confirm={`Delete "${r.title}"?`} run={() => api('DELETE', `${path}/documents/${r.id}`).then(list.reload)}>Delete</Action>
              )}
            </>
          )} />
      </Card>
      {suggested && (
        <Card title="Read from the document. Check it before recording anything.">
          {Object.entries(suggested).map(([k, v]) => <p key={k}><b>{k}:</b> {typeof v === 'object' ? JSON.stringify(v) : words(v)}</p>)}
        </Card>
      )}
      {preview && (
        <Card title={preview.title}>
          {preview.type.startsWith('image/')
            ? <img src={preview.url} alt={preview.title} style={{ maxWidth: '100%' }} />
            : <iframe src={preview.url} title={preview.title} style={{ width: '100%', height: '70vh', border: 0 }} />}
          <button className="plain" onClick={() => setPreview(undefined)}>{t("Close preview")}</button>
        </Card>
      )}
    </>
  );
}

export function Inspections({ path, changed }: Props) {
  const list = useLoad(`${path}/inspections`);
  const condition = useLoad(`${path}/condition`);
  return (
    <>
      {condition.data && (
        <Card title="Condition">
          <p>{t("Now:")} <b>{words(condition.data.current)}</b> · {t("Trend")}: {words(condition.data.trend)} · {t("Repairs in the last year")}: {condition.data.repairsInLastYear}</p>
          {condition.data.notes.map((n: string) => <p key={n} className="muted">{n}</p>)}
        </Card>
      )}
      <Card title="Inspections" add={close => (
        <Form submit="Record inspection" fields={[
          { name: 'condition', type: 'select', required: true, options: conditions },
          { name: 'inspectedAt', type: 'datetime' },
          { name: 'checklist', type: 'textarea', hint: 'One item per line. Start with ! if it failed.' },
          { name: 'observations', type: 'textarea' }, { name: 'defects', type: 'textarea' }, { name: 'recommendation', type: 'textarea' },
        ]} onSubmit={async ({ checklist, ...v }) => {
          const items = String(checklist ?? '').split('\n').map(l => l.trim()).filter(Boolean)
            .map(l => ({ item: l.replace(/^!\s*/, ''), passed: !l.startsWith('!') }));
          await api('POST', `${path}/inspections`, { ...v, checklist: items });
          list.reload(); condition.reload(); changed(); close();
        }} />
      )}>
        <Table rows={list.data} empty="No inspections yet." columns={['inspectedAt', 'condition', 'observations', 'defects', 'recommendation']} />
      </Card>
    </>
  );
}

export function Components({ path }: Props) {
  const list = useLoad<any[]>(`${path}/components`);
  return (
    <Card title="Components" add={close => (
      <Form submit="Add component" fields={[
        { name: 'name', required: true }, { name: 'manufacturer' }, { name: 'model' }, { name: 'serialNumber' },
        { name: 'condition', type: 'select', options: conditions }, { name: 'installedOn', type: 'date' },
        { name: 'replacesId', label: 'Replaces', type: 'select', options: (list.data ?? []).filter(c => c.current).map(c => [c.id, c.name]) },
      ]} onSubmit={async ({ replacesId, ...component }) => {
        await api('POST', `${path}/components`, { component, replacesId });
        list.reload(); close();
      }} />
    )}>
      <Table rows={list.data} empty="No components tracked." columns={['name', 'model', 'serialNumber', 'condition', 'installedOn', 'removedOn']}
        actions={r => r.current && !r.fromPreviousOwner && (
          <Action plain confirm={`Record ${r.name} as removed?`} run={() => api('POST', `${path}/components/${r.id}/remove`, {}).then(list.reload)}>Remove</Action>
        )} />
    </Card>
  );
}

export function Money({ path }: Props) {
  const costs = useLoad(`${path}/costs`);
  const insurance = useLoad(`${path}/insurance`);
  const i = insurance.data;
  const [result, setResult] = useState<any>();
  return (
    <>
      <Card title="Other costs and recoveries" add={close => (
        <Form submit="Add entry" fields={[
          { name: 'kind', type: 'select', required: true, options: ['INSURANCE', 'RENTAL', 'DOWNTIME', 'PARTS', 'OTHER', 'RECOVERY'] },
          { name: 'amount', type: 'number', required: true }, { name: 'currency', required: true, value: 'LKR' },
          { name: 'incurredOn', label: 'Date', type: 'date', required: true }, { name: 'note' },
        ]} onSubmit={async v => { await api('POST', `${path}/costs`, v); costs.reload(); close(); }} />
      )}>
        <Table rows={costs.data} empty="No extra costs recorded." columns={['incurredOn', 'kind', 'currency', 'amount', 'note']}
          actions={r => <Action plain confirm="Delete this entry?" run={() => api('DELETE', `${path}/costs/${r.id}`).then(costs.reload)}>Delete</Action>} />
      </Card>
      <Card title="Insurance">
        {insurance.data !== undefined || insurance.error ? (
          <Form submit="Save insurance" fields={[
            { name: 'insurer', value: i?.insurer }, { name: 'policyNumber', value: i?.policyNumber },
            { name: 'insuredUntil', type: 'date', value: i?.insuredUntil },
            { name: 'replacementValue', type: 'number', value: i?.replacementValue }, { name: 'currency', value: i?.currency ?? 'LKR' },
          ]} onSubmit={async v => { await api('PUT', `${path}/insurance`, v); insurance.reload(); return 'Saved.'; }} />
        ) : <p className="muted">{t("Loading…")}</p>}
      </Card>
      <Card title="Repair or replace?">
        <Form submit="Compare" fields={[
          { name: 'currency', required: true, value: 'LKR' },
          { name: 'repairCost', type: 'number', required: true }, { name: 'replacementCost', type: 'number', required: true },
          { name: 'yearsIfRepaired', type: 'number', required: true }, { name: 'replacementYears', label: 'Years a replacement lasts', type: 'number', required: true },
          { name: 'furtherRepairs', type: 'number' }, { name: 'yearlyUpkeepRepaired', type: 'number' },
          { name: 'yearlyUpkeepReplacement', type: 'number' }, { name: 'resaleIfReplaced', type: 'number' }, { name: 'currentValue', type: 'number' },
        ]} onSubmit={async v => setResult(await api('POST', `${path}/repair-or-replace`, v))} />
        {result && <Result value={result} />}
        <p className="muted">{t("An estimate from the figures you enter, not a recommendation or a guarantee.")}</p>
      </Card>
    </>
  );
}

/** Shows a calculation result as it comes, so no assumption is hidden. */
function Result({ value }: { value: any }) {
  if (value === null || typeof value !== 'object') return <>{words(value)}</>;
  if (Array.isArray(value)) return <ul>{value.map((v, i) => <li key={i}><Result value={v} /></li>)}</ul>;
  return (
    <ul>
      {Object.entries(value).map(([k, v]) => (
        <li key={k}><b>{words(k.replace(/([A-Z])/g, ' $1'))}:</b> <Result value={v} /></li>
      ))}
    </ul>
  );
}
