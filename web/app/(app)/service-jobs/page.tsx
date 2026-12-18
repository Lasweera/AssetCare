'use client';

import { t } from '@/lib/i18n';
import Link from 'next/link';
import { api } from '@/lib/api';
import { Card, Form, Table, useLoad, words } from '@/lib/ui';

export default function Jobs() {
  const jobs = useLoad(`/service-jobs`);
  const check = useLoad('/users/me/provider-verification');
  const v = check.data;
  return (
    <>
      <h1>{t("Service jobs")}</h1>
      <Card title="Work customers have asked you to do">
        <Table rows={jobs.data} empty="No service requests for your email address."
          columns={[['Issue', r => <Link href={`/service-jobs/${r.invitationId}`}>{r.issue}</Link>], 'assetName', 'ownerName', 'status', 'expiresAt']} />
      </Card>
      <Card title="Verified provider">
        <p className="muted">{t('The service checks what you give here. Customers then see that your work comes from a verified provider.')}</p>
        {v && <p>{t('Status')}: <b>{words(v.status)}</b>{v.note && ` · ${v.note}`}</p>}
        <Form key={v?.status ?? 'new'} submit={v ? 'Ask again' : 'Ask to be verified'} fields={[
          { name: 'providerName', label: 'Your name or trading name', required: true, value: v?.providerName },
          { name: 'organisation', value: v?.organisation },
          { name: 'evidence', label: 'How we can check', type: 'textarea', required: true, value: v?.evidence, hint: 'A registration number, licence, website or other reference' },
        ]} onSubmit={async body => { await api('PUT', '/users/me/provider-verification', body); check.reload(); return 'Sent.'; }} />
      </Card>
    </>
  );
}
