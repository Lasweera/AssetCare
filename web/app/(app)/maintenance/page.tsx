'use client';

import { t } from '@/lib/i18n';
import Link from 'next/link';
import { useSearchParams } from 'next/navigation';
import { Suspense } from 'react';
import { useLoad, Card, Table } from '@/lib/ui';
import { useWorkspace } from '../layout';

export default function Page() {
  return <Suspense><Maintenance /></Suspense>;
}

function Maintenance() {
  const { base } = useWorkspace();
  // From the home figure: only what it counts, the next 30 days and anything overdue.
  const due = useSearchParams().get('show') === 'due';
  const plans = useLoad(`${base}/maintenance?days=${due ? 30 : 365}`);
  return (
    <>
      <h1>{t("Maintenance")}</h1>
      <Card title={due ? 'Maintenance due' : 'Due and overdue, next 12 months'}>
        <Table rows={plans.data} empty="Nothing scheduled. Open an asset to add a schedule."
          columns={[['Task', r => <Link href={`/assets/${r.assetId}`}>{r.title}</Link>], 'purpose', 'nextDueOn', 'nextDueUsage', 'due']} />
      </Card>
    </>
  );
}
