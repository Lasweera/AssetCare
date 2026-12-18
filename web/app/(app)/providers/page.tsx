'use client';

import { t } from '@/lib/i18n';
import Link from 'next/link';
import { Card, Failed, Table, useLoad } from '@/lib/ui';
import { useWorkspace } from '../layout';

export default function Providers() {
  const { base } = useWorkspace();
  const list = useLoad<any[]>(`${base}/service-providers`);
  return (
    <>
      <h1>{t("Service providers")}</h1>
      <Failed error={list.error} />
      <Card title="Invited to your repairs">
        <Table rows={list.data} empty="None yet. Invite one from a repair to share just that job."
          columns={['email', 'name', 'jobs', 'open', 'lastInvited']} />
        <Link className="button" href="/repairs">{t("Repairs")}</Link>
      </Card>
    </>
  );
}
