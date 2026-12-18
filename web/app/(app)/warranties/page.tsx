'use client';

import { t } from '@/lib/i18n';
import Link from 'next/link';
import { Card, Failed, Table, useLoad, words } from '@/lib/ui';
import { useWorkspace } from '../layout';

export default function Warranties() {
  const { base } = useWorkspace();
  const list = useLoad<any[]>(`${base}/warranties`);
  return (
    <>
      <h1>{t("Warranties")}</h1>
      <Failed error={list.error} />
      <Card title="Ending soonest first">
        <Table rows={list.data} empty="No warranties yet. Add one on an asset to be reminded before it ends."
          columns={[['Asset', r => <Link href={`/assets/${r.assetId}?tab=Warranty`}>{r.assetName}</Link>], 'name',
            'provider', 'type', 'endsOn', ['State', r => words(r.state)]]} />
      </Card>
    </>
  );
}
