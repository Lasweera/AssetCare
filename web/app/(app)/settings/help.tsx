'use client';

import { api } from '@/lib/api';
import { Card, Form, Table, useLoad } from '@/lib/ui';

/** Questions and abuse reports, with the answers. */
export function Help() {
  const mine = useLoad<any[]>('/support');
  return (
    <Card title="Help and reports">
      <Form submit="Send" fields={[
        { name: 'kind', label: 'About', type: 'select', required: true, value: 'SUPPORT',
          options: [['SUPPORT', 'I need help'], ['ABUSE', 'Something should not be here']] },
        { name: 'subject', required: true },
        { name: 'message', type: 'textarea', required: true },
      ]} onSubmit={async v => {
        await api('POST', '/support', v);
        mine.reload();
        return 'Sent. The answer will appear below.';
      }} />
      <Table rows={mine.data} empty="Nothing sent yet." columns={['createdAt', 'subject', 'status', 'reply']} />
    </Card>
  );
}
