'use client';

import { t } from '@/lib/i18n';
import { useState } from 'react';
import { api } from '@/lib/api';
import { Card, Form, useLoad } from '@/lib/ui';

export function TwoStep() {
  const status = useLoad<{ enabled: boolean }>('/auth/mfa');
  const [setup, setSetup] = useState<{ secret: string; image: string }>();
  const [codes, setCodes] = useState<string[]>();
  if (!status.data) return null;
  return (
    <Card title={`Two-step sign-in: ${status.data.enabled ? 'on' : 'off'}`}>
      {codes && (
        <>
          <p><b>{t("Save these recovery codes now.")}</b> Each signs you in once if you lose your phone. They are not shown again.</p>
          <pre>{codes.join('\n')}</pre>
        </>
      )}
      {!status.data.enabled && !setup && (
        <>
          <p>{t("Ask for a code from an authenticator app each time you sign in.")}</p>
          <Form submit="Set up" fields={[{ name: 'password', type: 'password', required: true }]}
            onSubmit={async v => setSetup(await api('POST', '/auth/mfa/setup', v))} />
        </>
      )}
      {!status.data.enabled && setup && (
        <>
          <p>Scan this with your authenticator app, or type the key <code>{setup.secret}</code>. Then enter the code it shows.</p>
          <img src={setup.image} alt="QR code for your authenticator app" width={240} />
          <Form submit="Turn on" fields={[{ name: 'code', required: true }]} onSubmit={async v => {
            setCodes((await api('POST', '/auth/mfa/enable', v)).recoveryCodes);
            setSetup(undefined);
            status.reload();
          }} />
        </>
      )}
      {status.data.enabled && (
        <Form submit="Turn off" fields={[
          { name: 'password', type: 'password', required: true },
          { name: 'code', label: 'Authenticator or recovery code', required: true },
        ]} onSubmit={async v => { await api('POST', '/auth/mfa/disable', v); setCodes(undefined); status.reload(); }} />
      )}
    </Card>
  );
}
