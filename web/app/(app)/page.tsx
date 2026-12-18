'use client';

import { t } from '@/lib/i18n';
import Link from 'next/link';
import { useLoad, Card, Table, Failed, words } from '@/lib/ui';
import { useWorkspace } from './layout';

export default function Home() {
  const { ws, base } = useWorkspace();
  const { data, error } = useLoad(`${base}/dashboard`);
  const insights = useLoad(`${base}/insights`);
  const due = useLoad<any[]>(`${base}/maintenance?days=30`);
  const stats: [string, number | undefined][] = [
    ['Assets', data?.totalAssets], ['Active', data?.activeAssets], ['Under repair', data?.underRepair],
    ['Unassigned', data?.unassigned], ['Maintenance due', data?.upcomingMaintenance],
    ['Warranties ending', data?.expiringWarranties], ['Pending moves', data?.pendingMovements],
  ];
  return (
    <>
      <h1>{ws.name}</h1>
      <Failed error={error} />
      <div className="stats">
        {stats.map(([name, n]) => <div className="stat" key={name}><b>{n ?? '–'}</b>{name}</div>)}
      </div>
      <div className="bar">
        <Link className="button" href="/assets/new">{t("Add asset")}</Link>
        <Link className="button" href="/scan">{t("Scan a label")}</Link>
      </div>
      <Card title="Maintenance and inspections due">
        <Table rows={due.data} empty="Nothing due in the next 30 days."
          columns={[['Task', r => <Link href={`/assets/${r.assetId}`}>{r.title}</Link>], 'nextDueOn', 'due']} />
      </Card>
      {(insights.data ?? []).map((i: any) => (
        <Card key={i.title} title={i.title}>
          <Table rows={i.assets} empty="Nothing to report."
            columns={[['Asset', r => <Link href={`/assets/${r.assetId}`}>{r.assetName}</Link>], 'detail']} />
          <small>{i.rule}</small>
        </Card>
      ))}
      {data && (
        <Card title="Spend and allocation">
          <Table rows={data.spend} empty="No repair or maintenance costs recorded." columns={['currency', 'repairs', 'maintenance']} />
          <Table rows={data.byLocation} empty="No assets yet." columns={[['Location', r => words(r.name)], 'assets']} />
        </Card>
      )}
    </>
  );
}
