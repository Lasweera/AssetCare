'use client';

import { t } from '@/lib/i18n';
import { useRouter } from 'next/navigation';
import { api } from '@/lib/api';
import { Card, Form, useLoad } from '@/lib/ui';
import { useWorkspace } from '../../layout';
import { assetBody, assetFields } from '../fields';

export default function NewAsset() {
  const { base } = useWorkspace();
  const router = useRouter();
  const categories = useLoad(`${base}/categories`);
  return (
    <>
      <h1>{t("Add asset")}</h1>
      <Card title="Only the name is required. The rest can be added later.">
        <Form submit="Save asset" fields={assetFields(categories.data)} onSubmit={async v => {
          const made = await api('POST', `${base}/assets`, assetBody(v));
          if (made.duplicateSerialNumber) alert('Another asset already has this serial number.');
          router.push(`/assets/${made.asset.id}`);
        }} />
      </Card>
      <Card title="Or import a CSV file">
        <Form submit="Import" fields={[
          { name: 'file', type: 'file', required: true },
          { name: 'mapping', hint: 'Only if your column names differ, for example Item=name,Make=brand' },
          { name: 'dryRun', label: 'Only check the file', type: 'checkbox', value: true },
        ]} onSubmit={async v => {
          const body = new FormData();
          body.append('file', v.file);
          const query = new URLSearchParams({ dryRun: String(v.dryRun), ...(v.mapping ? { mapping: v.mapping } : {}) });
          const r = await api('POST', `${base}/assets/import?${query}`, body);
          if (r.errors.length) throw new Error(r.errors.map((e: any) => `Row ${e.row}: ${e.message}`).join('; '));
          return v.dryRun ? `${r.rows} rows are fine. Untick the box to import.` : `Imported ${r.imported} assets.`;
        }} />
      </Card>
    </>
  );
}
