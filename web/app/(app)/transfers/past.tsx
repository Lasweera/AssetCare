'use client';

import { useState } from 'react';
import { download } from '@/lib/api';
import { t } from '@/lib/i18n';
import { Action, Card, Table, useLoad } from '@/lib/ui';

const sections: [string, string, string[]][] = [
  ['purchases', 'Purchases', ['purchasedOn', 'vendor', 'price', 'currency', 'invoiceNumber']],
  ['warranties', 'Warranties', ['provider', 'type', 'startsOn', 'endsOn']],
  ['maintenance', 'Maintenance', ['title', 'status', 'description']],
  ['repairs', 'Repairs', ['issue', 'status', 'diagnosis']],
  ['inspections', 'Inspections', ['inspectedAt', 'condition']],
  ['components', 'Components', ['name', 'manufacturer', 'model', 'serialNumber']],
];

/** What this workspace recorded about things it has since passed on. Read-only. */
export function PastAssets({ base }: { base: string }) {
  const list = useLoad<any[]>(`${base}/past-assets`);
  const [open, setOpen] = useState<string>();
  const records = useLoad<any>(open ? `${base}/past-assets/${open}` : null);
  return (
    <Card title="Assets you have passed on">
      <Table rows={list.data?.map(a => ({ ...a, id: a.assetId }))} empty="Nothing passed on." columns={['publicCode', 'name', 'brand', 'model', 'ownedUntil']}
        actions={a => (
          <button type="button" className="plain" onClick={() => setOpen(open === a.assetId ? undefined : a.assetId)}>
            {t(open === a.assetId ? 'Close' : 'Your records')}
          </button>
        )} />
      {open && records.data && records.data.asset.assetId === open && (
        <>
          {sections.map(([key, title, columns]) => records.data[key].length > 0 && (
            <div key={key}>
              <h2>{t(title)}</h2>
              <Table rows={records.data[key]} empty="" columns={columns} />
            </div>
          ))}
          {records.data.documents.length > 0 && (
            <div>
              <h2>{t('Documents')}</h2>
              <Table rows={records.data.documents} empty="" columns={['title', 'type']}
                actions={d => <Action plain run={() => download(`${base}/past-assets/${open}/documents/${d.id}/download`)}>Download</Action>} />
            </div>
          )}
        </>
      )}
    </Card>
  );
}
