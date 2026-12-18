'use client';

import { t } from '@/lib/i18n';
import { useParams } from 'next/navigation';
import { api } from '@/lib/api';
import { Action, Card, Failed, Form, Table, conditions, useLoad } from '@/lib/ui';
import { useWorkspace } from '../../layout';

export default function Audit() {
  const { id } = useParams<{ id: string }>();
  const { base } = useWorkspace();
  const path = `${base}/audits/${id}`;
  const { data, error, reload } = useLoad(path);
  const locations = useLoad<any[]>(`${base}/locations`);
  if (!data) return <Failed error={error} />;
  const resolve = (item: any, action: string) => async () => {
    const resolution = window.prompt('What was done about it?');
    if (resolution) await api('POST', `${path}/items/${item.id}/resolve`, { action, resolution }).then(reload);
  };
  return (
    <>
      <h1>{data.audit.name}</h1>
      {!data.audit.completedAt && (
        <Card title="Verify an item">
          <Form submit="Mark as found" fields={[
            { name: 'publicCode', label: 'AssetCare code on the label', required: true },
            { name: 'foundLocationId', label: 'Found at', type: 'select', options: (locations.data ?? []).map(l => [l.id, l.name]) },
            { name: 'condition', type: 'select', options: conditions }, { name: 'note' },
          ]} onSubmit={async v => { await api('POST', `${path}/verify`, v); reload(); return 'Recorded.'; }} />
          <Action confirm="Complete the audit? Unverified items are reported missing." run={() => api('POST', `${path}/complete`).then(reload)}>{t("Complete audit")}</Action>
        </Card>
      )}
      <Card title="Items">
        <Table rows={data.items} empty="No items." columns={['assetName', 'publicCode', 'result', 'discrepancy', 'condition', 'note', 'resolution']}
          actions={r => r.discrepancy && !r.resolution && (
            <>
              <Action plain run={resolve(r, 'NOTE')}>{t("Add note")}</Action>
              <Action plain run={resolve(r, 'MOVE_TO_FOUND')}>Accept new place</Action>
              <Action plain run={resolve(r, 'MARK_LOST')}>{t("Mark lost")}</Action>
            </>
          )} />
      </Card>
    </>
  );
}
