'use client';

import { t } from '@/lib/i18n';
import Link from 'next/link';
import { api } from '@/lib/api';
import { Action, Card, Form, Table, useLoad } from '@/lib/ui';
import { useWorkspace } from '../layout';

export default function Recalls() {
  const { base } = useWorkspace();
  const notices = useLoad(`${base}/recalls`);
  const matches = useLoad(`${base}/recalls/matches`);
  const review = (r: any, status: string) => api('PUT', `${base}/recalls/${r.recallId}/assets/${r.assetId}`, { status }).then(matches.reload);
  return (
    <>
      <h1>{t("Product recalls")}</h1>
      <Card title="Your assets that may be affected">
        <Table rows={matches.data} empty="No matches for the notices entered." columns={[
          ['Asset', r => <Link href={`/assets/${r.assetId}`}>{r.assetName}</Link>], 'title', 'authority', 'confidence', 'reason', 'risk', 'recommendedAction',
          ['Source', r => <a href={r.sourceUrl} rel="noreferrer" target="_blank">{t("Official notice")}</a>], 'checkedOn', 'reviewStatus',
        ]} actions={r => (
          <>
            <Action plain run={() => review(r, 'REVIEWED')}>{t("Reviewed")}</Action>
            <Action plain run={() => review(r, 'RESOLVED')}>{t("Resolved")}</Action>
            <Action plain run={() => review(r, 'NOT_AFFECTED')}>{t("Not affected")}</Action>
          </>
        )} />
      </Card>
      <Card title="Notices you have entered" add={close => (
        <Form submit="Add notice" fields={[
          { name: 'title', required: true }, { name: 'authority', label: 'Issuing authority', required: true },
          { name: 'announcedOn', type: 'date', required: true }, { name: 'brand', required: true }, { name: 'model', required: true },
          { name: 'serialFrom' }, { name: 'serialTo' }, { name: 'sourceUrl', label: 'Official link', required: true },
          { name: 'risk', type: 'textarea', required: true }, { name: 'recommendedAction', type: 'textarea', required: true },
        ]} onSubmit={async v => { await api('POST', `${base}/recalls`, v); notices.reload(); matches.reload(); close(); }} />
      )}>
        <p className="muted">{t("No official recall feed is connected, so only notices entered here are checked.")}</p>
        <Table rows={notices.data} empty="None." columns={['title', 'authority', 'announcedOn', 'brand', 'model']}
          actions={r => <Action plain confirm="Remove this notice?" run={() => api('DELETE', `${base}/recalls/${r.id}`).then(() => { notices.reload(); matches.reload(); })}>Remove</Action>} />
      </Card>
    </>
  );
}
