'use client';

import { t } from '@/lib/i18n';
import { useParams, useRouter } from 'next/navigation';
import { useEffect, useState } from 'react';
import { api, refresh } from '@/lib/api';
import { Form, words } from '@/lib/ui';
import { formatDate } from '@/lib/prefs';

const serviceNames: Record<string, string> = {
  'maintenance.completed': 'Maintenance completed',
  'repair.completed': 'Repair completed',
  'inspection.recorded': 'Inspection recorded',
};

function ReportPage({ token }: { token: string }) {
  const [open, setOpen] = useState(false);
  const [sent, setSent] = useState(false);
  if (sent) return <p role="status">{t("Thank you. The report was sent.")}</p>;
  if (!open) return <button className="plain" onClick={() => setOpen(true)}>{t("Report this page")}</button>;
  return (
    <section className="card">
      <Form submit="Send report" fields={[{ name: 'message', label: 'What is wrong', type: 'textarea', required: true }]}
        onSubmit={async v => { await api('POST', `/public/passports/${token}/report`, v); setSent(true); }} />
    </section>
  );
}

/** Where a scanned label lands. People with access go to the record; others see what was made public. */
export default function Scanned() {
  const { token } = useParams<{ token: string }>();
  const router = useRouter();
  const [passport, setPassport] = useState<any>();
  const [error, setError] = useState('');
  useEffect(() => {
    (async () => {
      if (await refresh()) {
        const found = await api('GET', `/qr/${token}`).catch(() => null);
        if (found) return router.replace(`/assets/${found.assetId}?ws=${found.workspaceId}`);
      }
      setPassport(await api('GET', `/public/passports/${token}`));
    })().catch(() => setError('There is nothing public here. Sign in if this item is yours.'));
  }, [token, router]);
  const asset = passport?.asset ?? passport;
  return (
    <main className="narrow">
      <h1>{asset?.name ?? 'AssetCare'}</h1>
      {error && <p>{error} <a href="/login">{t("Sign in")}</a></p>}
      {asset && (
        <section className="card">
          {Object.entries(asset).filter(([, v]) => v !== null && typeof v !== 'object').map(([k, v]) => (
            <p key={k}><b>{words(k.replace(/([A-Z])/g, ' $1'))}:</b> {words(v)}</p>
          ))}
          {asset.history && (
            <>
              <h2>{t("Service history")}</h2>
              {asset.history.length === 0 && <p>{t("No completed service recorded.")}</p>}
              <ul>
                {asset.history.map((h: any, i: number) => (
                  <li key={i}>{formatDate(h.date)}: {t(serviceNames[h.type])} ({words(h.verification)})</li>
                ))}
              </ul>
            </>
          )}
          <p className="muted">{t("Shown as recorded by the owner. This is not proof of quality or authenticity.")}</p>
        </section>
      )}
      {asset && <ReportPage token={token} />}
    </main>
  );
}
