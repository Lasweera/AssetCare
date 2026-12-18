'use client';

import { useEffect, useState } from 'react';
import { blobUrl } from '@/lib/api';
import { t } from '@/lib/i18n';

/** The warranty that lasts longest decides what is shown. */
export function warrantyState(rows: { assetId: string; state: string; endsOn?: string }[] | undefined, assetId: string) {
  const own = (rows ?? []).filter(w => w.assetId === assetId);
  if (!own.length) return { text: 'No warranty', tone: '' };
  const soon = new Date(Date.now() + 30 * 86400000).toISOString().slice(0, 10);
  const active = own.filter(w => w.state === 'ACTIVE');
  if (active.some(w => (w.endsOn ?? '') > soon)) return { text: 'Under warranty', tone: 'good' };
  if (active.length) return { text: 'Warranty ending soon', tone: 'warn' };
  if (own.some(w => w.state === 'EXPIRED')) return { text: 'Warranty ended', tone: 'bad' };
  return { text: 'Warranty recorded', tone: '' };
}

export function Badge({ state }: { state: { text: string; tone: string } }) {
  return <span className={`badge ${state.tone}`}>{t(state.text)}</span>;
}

export function Photo({ path, documentId, name, small }: { path: string; documentId?: string; name: string; small?: boolean }) {
  const [url, setUrl] = useState('');
  useEffect(() => {
    let live = true, made = '';
    if (documentId) blobUrl(`${path}/documents/${documentId}/download`).then(u => { made = u; if (live) setUrl(u); }, () => {});
    return () => { live = false; setUrl(''); if (made) URL.revokeObjectURL(made); };
  }, [path, documentId]);
  const kind = small ? 'mini' : 'noimg';
  return url ? <img className={small ? 'mini' : undefined} src={url} alt={name} /> : <span className={kind} aria-hidden />;
}
