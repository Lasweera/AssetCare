'use client';

import { api } from '@/lib/api';
import { Action, Card } from '@/lib/ui';
import { useWorkspace } from '../layout';

export default function Invitation() {
  const { reload } = useWorkspace();
  const token = () => new URLSearchParams(location.hash.slice(1)).get('token');
  return (
    <>
      <h1>Workspace invitation</h1>
      <Card title="Would you like to join?">
        <div className="bar">
          <Action run={async () => { await api('POST', '/invitations/accept', { token: token() }); await reload(); alert('Joined. Choose it from the list on the left.'); }}>Accept</Action>
          <Action plain run={async () => { await api('POST', '/invitations/reject', { token: token() }); alert('Declined.'); }}>Decline</Action>
        </div>
      </Card>
    </>
  );
}
