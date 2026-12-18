'use client';

import { t } from '@/lib/i18n';
import Link from 'next/link';
import { useLoad, Card, Table } from '@/lib/ui';
import { useWorkspace } from '../layout';

export default function Repairs() {
  const { base } = useWorkspace();
  const list = useLoad(`${base}/repairs`);
  return (
    <>
      <h1>{t("Repairs")}</h1>
      <Card title="Open an asset to report or update a repair">
        <Table rows={list.data} empty="No repairs recorded."
          columns={[['Issue', r => <Link href={`/assets/${r.assetId}`}>{r.issue}</Link>], 'status', 'providerName', 'totalCost', 'reportedAt']} />
      </Card>
    </>
  );
}
