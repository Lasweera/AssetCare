'use client';

import { t } from '@/lib/i18n';
import Link from 'next/link';
import { useSearchParams } from 'next/navigation';
import { Suspense } from 'react';
import { Card, Failed, Table, useLoad, words } from '@/lib/ui';
import { useWorkspace } from '../layout';

export default function Page() {
  return <Suspense><Warranties /></Suspense>;
}

function Warranties() {
  const { base } = useWorkspace();
  const list = useLoad<any[]>(`${base}/warranties`);
  // The home figures open this list narrowed to what they count.
  const show = useSearchParams().get('show');
  const day = (ahead: number) => new Date(Date.now() + ahead * 86400000).toISOString().slice(0, 10);
  const rows = show === 'active' ? list.data?.filter(w => w.state === 'ACTIVE')
    : show === 'ending' ? list.data?.filter(w => w.endsOn >= day(0) && w.endsOn <= day(30))
    : list.data;
  return (
    <>
      <h1>{t("Warranties")}</h1>
      <Failed error={list.error} />
      <Card title={show === 'active' ? 'Active warranties' : show === 'ending' ? 'Warranties ending' : 'Ending soonest first'}>
        <Table rows={rows} empty="No warranties yet. Add one on an asset to be reminded before it ends."
          columns={[['Asset', r => <Link href={`/assets/${r.assetId}?tab=Warranty`}>{r.assetName}</Link>], 'name',
            'provider', 'type', 'endsOn', ['State', r => words(r.state)]]} />
      </Card>
    </>
  );
}
