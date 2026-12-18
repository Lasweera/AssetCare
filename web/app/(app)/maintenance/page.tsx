'use client';

import { t } from '@/lib/i18n';
import Link from 'next/link';
import { useLoad, Card, Table } from '@/lib/ui';
import { useWorkspace } from '../layout';

export default function Maintenance() {
  const { base } = useWorkspace();
  const plans = useLoad(`${base}/maintenance?days=365`);
  return (
    <>
      <h1>{t("Maintenance")}</h1>
      <Card title="Due and overdue, next 12 months">
        <Table rows={plans.data} empty="Nothing scheduled. Open an asset to add a schedule."
          columns={[['Task', r => <Link href={`/assets/${r.assetId}`}>{r.title}</Link>], 'purpose', 'nextDueOn', 'nextDueUsage', 'due']} />
      </Card>
    </>
  );
}
