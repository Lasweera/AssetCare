'use client';

import { t } from '@/lib/i18n';
import Link from 'next/link';
import { Card, Table, useLoad } from '@/lib/ui';

export default function Jobs() {
  const jobs = useLoad(`/service-jobs`);
  return (
    <>
      <h1>{t("Service jobs")}</h1>
      <Card title="Work customers have asked you to do">
        <Table rows={jobs.data} empty="No service requests for your email address."
          columns={[['Issue', r => <Link href={`/service-jobs/${r.invitationId}`}>{r.issue}</Link>], 'assetName', 'ownerName', 'status', 'expiresAt']} />
      </Card>
    </>
  );
}
