'use client';

import { t } from '@/lib/i18n';
import Link from 'next/link';
import { useRouter } from 'next/navigation';
import { useEffect, useState } from 'react';
import { useLoad, Card, Table, Failed, words } from '@/lib/ui';
import { useWorkspace } from './layout';
import { Arranged } from './arrange';
import { Icon, IconName } from '@/lib/icons';

const quick = [['Upload document', 'Documents'], ['Record maintenance', 'Maintenance'], ['Report damage', 'Repairs']];

export default function Home() {
  const { ws, base } = useWorkspace();
  const router = useRouter();
  const me = useLoad('/users/me');
  const home = useLoad(`${base}/home`);
  const dashboard = useLoad(`${base}/dashboard`);
  const insights = useLoad(`${base}/insights`);
  const due = useLoad<any[]>(`${base}/maintenance?days=30`);
  const incoming = useLoad<any[]>('/transfers');
  const expiring = useLoad<any[]>(`${base}/warranties/expiring?days=30`);
  const assets = useLoad(`${base}/assets?page=0`);
  const [picked, setPicked] = useState('');
  // A member without the whole register has no overview; their assets are on the Assets page.
  const shared = useLoad<any[]>(`${base}/shared-assets`);
  useEffect(() => {
    if (home.error && shared.data?.length) router.replace('/assets');
  }, [home.error, shared.data, router]);
  const h = home.data, d = dashboard.data;
  const business = ws.type === 'BUSINESS';
  const asset = picked || assets.data?.items[0]?.id;

  const stats: [string, number | undefined][] = [
    ['Total assets', d?.totalAssets],
    ...(business ? [['Active', d?.activeAssets], ['Under repair', d?.underRepair], ['Unassigned', d?.unassigned]] : []) as [string, number][],
    ['Maintenance due', d?.upcomingMaintenance], ['Active warranties', h?.activeWarranties],
    ['Warranties ending', d?.expiringWarranties],
  ];
  const statIcons: Record<string, IconName> = {
    'Total assets': 'box', 'Active': 'shield', 'Under repair': 'tool', 'Unassigned': 'people',
    'Maintenance due': 'wrench', 'Active warranties': 'shield', 'Warranties ending': 'alert',
  };
  // Each figure opens the list it counts.
  const statLinks: Record<string, string> = {
    'Total assets': '/assets', 'Active': '/assets', 'Under repair': '/repairs', 'Unassigned': '/assets',
    'Maintenance due': '/maintenance?show=due', 'Active warranties': '/warranties?show=active',
    'Warranties ending': '/warranties?show=ending',
  };
  const attention: { href: string; text: string }[] = [
    ...(h?.overdueMaintenance ? [{ href: '/maintenance', text: `${h.overdueMaintenance} ${t('overdue maintenance')}` }] : []),
    ...(expiring.data ?? []).slice(0, 5).map(w => ({ href: `/assets/${w.assetId}?tab=Warranty`, text: `${t('Warranty ending soon')}: ${w.name}` })),
    ...(h?.approvals ?? []).map((a: any) => ({ href: `/assets/${a.assetId}?tab=Repairs`, text: `${t('Repair waiting for approval')}: ${a.assetName} – ${a.detail}` })),
    ...(h?.transfers ?? []).map((a: any) => ({ href: `/assets/${a.assetId}?tab=Sharing`, text: `${t('Transfer waiting')}: ${a.assetName} → ${a.detail}` })),
    ...(incoming.data?.length ? [{ href: '/transfers', text: `${incoming.data.length} ${t('incoming transfers')}` }] : []),
    ...(d?.pendingMovements ? [{ href: '/business', text: `${d.pendingMovements} ${t('moves waiting for approval')}` }] : []),
  ];
  const link = (r: any) => <Link href={`/assets/${r.assetId}`}>{r.assetName}</Link>;

  return (
    <>
      <h1>{t('Hello')}{me.data ? `, ${me.data.displayName}` : ''}</h1>
      <p className="muted">{ws.name}</p>
      <Failed error={home.error || dashboard.error} />
      <div className="stats">
        {stats.map(([name, n]) => <Link className="stat" key={name} href={statLinks[name]}><Icon name={statIcons[name]} /><b>{n ?? '–'}</b>{t(name)}</Link>)}
      </div>
      <div className="bar">
        <Link className="button" href="/assets/new"><Icon name="plus" />{t('Add asset')}</Link>
        <Link className="button plain" href="/scan"><Icon name="scan" />{t('Scan a label')}</Link>
        {business && <Link className="button plain" href="/business">{t('Start audit')}</Link>}
        {assets.data?.items.length > 0 && (
          <>
            <label>{t('For')}{' '}
              <select value={asset} onChange={e => setPicked(e.target.value)}>
                {assets.data.items.map((a: any) => <option key={a.id} value={a.id}>{a.name}</option>)}
              </select>
            </label>
            {quick.map(([text, tab]) => (
              <button key={tab} className="plain" onClick={() => router.push(`/assets/${asset}?tab=${tab}`)}>{t(text)}</button>
            ))}
          </>
        )}
      </div>
      {me.data && <Arranged saved={me.data.homeLayout} sections={{
        attention: ['Attention required', (
          <section className="card attention">
              <h2>{t('Attention required')}</h2>
            {attention.length === 0
              ? <p className="empty">{t('Nothing needs your attention.')}</p>
              : <ul>{attention.map((a, i) => <li key={i}><Icon name="alert" /><Link href={a.href}>{a.text}</Link></li>)}</ul>}
          </section>
        )],
        frequent: ['Frequently opened', (
          <Card title="Frequently opened">
            <Table rows={h?.frequent} empty="Nothing opened yet." columns={[['Asset', link], ['Brand', r => words(r.detail)]]} />
          </Card>
        )],
        due: ['Maintenance and inspections due', (
          <Card title="Maintenance and inspections due">
            <Table rows={due.data} empty="Nothing due in the next 30 days."
              columns={[['Task', r => <Link href={`/assets/${r.assetId}?tab=Maintenance`}>{r.title}</Link>], 'nextDueOn', 'due']} />
          </Card>
        )],
        activity: ['Recent activity', (
          <Card title="Recent activity">
            <Table rows={h?.activity} empty="No history yet."
              columns={[['When', r => words(r.occurredAt)], ['Asset', link], ['What happened', r => r.summary]]} />
          </Card>
        )],
        added: ['Recently added', (
          <Card title="Recently added">
            <Table rows={h?.added} empty="No assets yet." columns={[['Asset', link], ['Brand', r => words(r.detail)]]} />
          </Card>
        )],
        updated: ['Recently updated', (
          <Card title="Recently updated">
            <Table rows={h?.updated} empty="Nothing updated yet." columns={[['Asset', link], ['Brand', r => words(r.detail)]]} />
          </Card>
        )],
        ...(business && d ? { money: ['Financial overview', (
            <Card title="Financial overview">
              <Table rows={d.spend} empty="No repair or maintenance costs recorded." columns={['currency', 'repairs', 'maintenance']} />
              <Table rows={h?.ownershipCost} empty="No costs recorded." columns={['currency', ['Total ownership cost', r => r.total]]} />
              <Table rows={d.byLocation} empty="No assets yet." columns={[['Location', r => words(r.name)], 'assets']} />
              {d.latestAudit && <p>{t('Latest audit')}: <Link href={`/audits/${d.latestAudit.id}`}>{d.latestAudit.name}</Link> ({d.latestAudit.verified}/{d.latestAudit.total})</p>}
            </Card>
        )] as [string, React.ReactNode] } : {}),
        insights: ['Insights', <>
          {(insights.data ?? []).map((i: any) => (
            <Card key={i.title} title={i.title}>
              <Table rows={i.assets} empty="Nothing to report." columns={[['Asset', link], 'detail']} />
              <small>{i.rule}</small>
            </Card>
          ))}
        </>],
      }} />}
    </>
  );
}
