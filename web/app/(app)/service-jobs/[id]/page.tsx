'use client';

import { useParams } from 'next/navigation';
import { api } from '@/lib/api';
import { Action, Card, Failed, Field, Form, Table, useLoad, words } from '@/lib/ui';

export default function Job() {
  const { id } = useParams<{ id: string }>();
  const path = `/service-jobs/${id}`;
  const { data: job, error, reload } = useLoad(path);
  const cost: Field[] = [{ name: 'labourCost', type: 'number' }, { name: 'partsCost', type: 'number' }, { name: 'currency', value: 'LKR' }];
  if (!job) return <Failed error={error || 'Loading…'} />;
  return (
    <>
      <h1>{job.issue}</h1>
      <p>{job.asset.name} · {[job.asset.brand, job.asset.model, job.asset.serialNumber].filter(Boolean).join(' ')} · {words(job.status)}</p>
      <p>{job.description}</p>
      <div className="bar">
        <Action run={() => api('POST', `${path}/accept`).then(reload)}>Accept job</Action>
        <Action plain confirm="Decline this job?" run={() => api('POST', `${path}/reject`).then(reload)}>Decline</Action>
      </div>
      <Card title="Diagnosis and estimate">
        <Form submit="Send diagnosis" fields={[
          { name: 'providerName', label: 'Your business name', required: true }, { name: 'technician' },
          { name: 'diagnosis', type: 'textarea', required: true, value: job.diagnosis }, ...cost,
        ]} onSubmit={async ({ providerName, technician, diagnosis, ...estimate }) => {
          await api('POST', `${path}/diagnosis`, { providerName, technician, diagnosis, estimate }); reload(); return 'Sent to the owner.';
        }} />
      </Card>
      <Card title="Completed work">
        <Form submit="Submit record" fields={[{ name: 'actions', label: 'What was done', type: 'textarea', required: true, value: job.actions }, ...cost]}
          onSubmit={async ({ actions, ...c }) => { await api('POST', `${path}/complete`, { actions, cost: c }); reload(); return 'Sent for the owner to review.'; }} />
        <Form submit="Attach file" fields={[{ name: 'file', type: 'file', required: true }, { name: 'type', type: 'select', required: true, options: ['SERVICE_REPORT', 'INVOICE', 'PHOTO'] }, { name: 'title', required: true }]}
          onSubmit={async ({ file, ...query }) => {
            const body = new FormData(); body.append('file', file);
            await api('POST', `${path}/documents?${new URLSearchParams(query as Record<string, string>)}`, body); return 'Attached.';
          }} />
      </Card>
      <Card title="Earlier repairs shared with you">
        <Table rows={job.repairHistory} empty="None shared." columns={['issue', 'actions', 'completedOn']} />
      </Card>
    </>
  );
}
