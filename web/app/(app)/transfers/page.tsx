'use client';

import { t } from '@/lib/i18n';
import { api } from '@/lib/api';
import { Action, Card, Table, useLoad } from '@/lib/ui';
import { useWorkspace } from '../layout';
import { PastAssets } from './past';

/** Things other people want to give you. They join the workspace selected on the left. */
export default function Incoming() {
  const { ws, base, reload } = useWorkspace();
  const transfers = useLoad(`/transfers`);
  const handovers = useLoad(`/handovers`);
  return (
    <>
      <h1>{t("Incoming")}</h1>
      <p>{t("Anything you accept goes into")} <b>{ws.name}</b></p>
      <Card title="Ownership transfers">
        <Table rows={transfers.data} empty="No transfers waiting." columns={['assetName', 'brand', 'model', 'senderName', 'senderEmail', 'share', 'expiresAt']}
          actions={r => (
            <>
              <Action run={() => api('POST', `/transfers/${r.id}/accept`, { workspaceId: ws.id }).then(() => { transfers.reload(); reload(); })}>{t("Accept")}</Action>
              <Action plain confirm="Reject this transfer?" run={() => api('POST', `/transfers/${r.id}/reject`).then(transfers.reload)}>{t("Reject")}</Action>
            </>
          )} />
      </Card>
      <Card title="Purchases to register">
        <Table rows={handovers.data} empty="Nothing from a seller." columns={['name', 'brand', 'model', 'serialNumber', 'senderName', 'senderEmail', 'price', 'warrantyMonths']}
          actions={r => (
            <>
              <Action run={() => api('POST', `/handovers/${r.id}/accept`, { workspaceId: ws.id }).then(handovers.reload)}>Add to my assets</Action>
              <Action plain run={() => api('POST', `/handovers/${r.id}/reject`).then(handovers.reload)}>Not mine</Action>
            </>
          )} />
      </Card>
      <PastAssets base={base} />
    </>
  );
}
