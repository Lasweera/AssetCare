'use client';

import { t } from '@/lib/i18n';
import { api } from '@/lib/api';
import { Action, Card, Form, Table, useLoad } from '@/lib/ui';
import { useWorkspace } from '../layout';

export default function Locations() {
  const { base } = useWorkspace();
  const locations = useLoad<any[]>(`${base}/locations`);
  return (
    <>
      <h1>{t("Locations")}</h1>
      <Card title="Locations" add={close => (
        <Form submit="Add location" fields={[{ name: 'name', required: true }, { name: 'address' }]}
          onSubmit={async v => { await api('POST', `${base}/locations`, v); locations.reload(); close(); }} />
      )}>
        <Table rows={locations.data} empty="No locations yet." columns={['name', 'address']}
          actions={r => <Action plain confirm={`Remove ${r.name}?`} run={() => api('DELETE', `${base}/locations/${r.id}`).then(locations.reload)}>Remove</Action>} />
      </Card>
    </>
  );
}
