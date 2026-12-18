'use client';

import { t } from '@/lib/i18n';
import Link from 'next/link';
import { useState } from 'react';
import { downloadLink } from '@/lib/api';
import { Action, Card, Form, Table, useLoad } from '@/lib/ui';
import { useWorkspace } from '../layout';
import { documentTypes } from '../assets/[id]/records';

export default function Documents() {
  const { base } = useWorkspace();
  const [query, setQuery] = useState('');
  const list = useLoad(`${base}/documents?${query}`);
  return (
    <>
      <h1>{t("Documents")}</h1>
      <Card title="Search">
        <Form submit="Search" fields={[{ name: 'q', label: 'Title or asset name' }, { name: 'type', type: 'select', options: documentTypes }]}
          onSubmit={async v => setQuery(new URLSearchParams(v as Record<string, string>).toString())} />
        <Table rows={list.data} empty="No documents found."
          columns={['title', 'type', ['Asset', r => <Link href={`/assets/${r.assetId}`}>{r.assetName}</Link>], 'expiresOn']}
          actions={r => <Action plain run={() => downloadLink(`${base}/assets/${r.assetId}/documents/${r.id}/link`)}>Download</Action>} />
      </Card>
    </>
  );
}
