'use client';

import { t } from '@/lib/i18n';
import { useRouter } from 'next/navigation';
import { FormEvent, useEffect, useState } from 'react';
import { api, upload } from '@/lib/api';
import { Card, Form, conditions, statuses, useLoad, words } from '@/lib/ui';
import { useWorkspace } from '../../layout';
import { assetBody, assetFields } from '../fields';
import { documentTypes } from '../[id]/records';
import { categoryName } from '../../settings/register';

const steps = ['Basics', 'Brand and model', 'Purchase', 'Warranty', 'Documents', 'Photos', 'Review'];
const basics = ['name', 'categoryId', 'status', 'statusLabel', 'condition', 'description'];

export default function NewAsset() {
  const { base } = useWorkspace();
  const router = useRouter();
  const categories = useLoad<any[]>(`${base}/categories`);
  const own = useLoad<any[]>(`${base}/statuses`);
  const draftKey = `ac-draft-${base}`;
  const [step, setStep] = useState(0);
  const [draft, setDraft] = useState<Record<string, string>>({});
  const [loaded, setLoaded] = useState(false);
  // Files cannot be kept in a draft, so they stay only while this page is open.
  const [files, setFiles] = useState<{ file: File; type: string }[]>([]);
  const [photos, setPhotos] = useState<File[]>([]);
  const [progress, setProgress] = useState('');
  const [error, setError] = useState('');

  useEffect(() => {
    setDraft(JSON.parse(localStorage.getItem(draftKey) ?? '{}'));
    setLoaded(true);
  }, [draftKey]);
  useEffect(() => {
    if (!loaded) return;
    if (Object.keys(draft).length) localStorage.setItem(draftKey, JSON.stringify(draft));
    else localStorage.removeItem(draftKey);
  }, [draft, loaded, draftKey]);

  const set = (name: string, value: string) => setDraft(d => ({ ...d, [name]: value }));
  const input = (name: string, label: string, type = 'text') => (
    <label className="field" key={name}>{t(label)}
      <input type={type} step={type === 'number' ? 'any' : undefined} value={draft[name] ?? ''} onChange={e => set(name, e.target.value)} />
    </label>
  );
  const choice = (name: string, label: string, options: [string, string][]) => (
    <label className="field" key={name}>{t(label)}
      <select value={draft[name] ?? ''} onChange={e => set(name, e.target.value)}>
        <option value="">—</option>
        {options.map(([v, text]) => <option key={v} value={v}>{text}</option>)}
      </select>
    </label>
  );
  const fields = assetFields(categories.data).filter(f => !basics.includes(f.name));
  // From what this workspace has registered before; nothing is filled in until asked.
  const known = useLoad<any[]>((draft.name?.trim().length ?? 0) >= 3
    ? `${base}/product-suggestions?q=${encodeURIComponent(draft.name.trim())}` : null);

  async function save() {
    setError('');
    if (!draft.name?.trim()) {
      setStep(0);
      setError(t('Give the asset a name first.'));
      return;
    }
    if (draft.warrantyName && !draft.warrantyType) {
      setStep(3);
      setError(t('Choose the kind of warranty.'));
      return;
    }
    const pick = (names: string[]) => Object.fromEntries(names.filter(n => draft[n]).map(n => [n, draft[n]]));
    setProgress(t('Saving…'));
    let id: string;
    try {
      const made = await api('POST', `${base}/assets`,
        assetBody(pick([...basics, ...fields.map(f => f.name)])));
      if (made.duplicateSerialNumber) alert(t('Another asset already has this serial number.'));
      id = made.asset.id;
    } catch (e: any) {
      setProgress('');
      setError(e.message);
      return;
    }
    const path = `${base}/assets/${id}`;
    // The asset exists now; anything that fails after this is reported and can be added on its page.
    const failed: string[] = [];
    const attempt = async (what: string, run: () => Promise<unknown>) => {
      try {
        await run();
      } catch (e: any) {
        failed.push(`${what}: ${e.message}`);
      }
    };
    if (draft.purchasedOn || draft.price || draft.vendor || draft.invoiceNumber) {
      await attempt(t('Purchase'), () => api('POST', `${path}/purchases`, {
        ...pick(['purchasedOn', 'vendor', 'invoiceNumber']),
        ...(draft.price ? { price: Number(draft.price), currency: draft.currency || 'LKR' } : {}),
      }));
    }
    if (draft.warrantyName) {
      await attempt(t('Warranty'), () => api('POST', `${path}/warranties`, {
        name: draft.warrantyName, type: draft.warrantyType,
        ...(draft.warrantyProvider ? { provider: draft.warrantyProvider } : {}),
        ...(draft.warrantyEnds ? { endsOn: draft.warrantyEnds } : {}),
      }));
    }
    const all = [...files, ...photos.map(file => ({ file, type: 'PHOTO' }))];
    let main: string | undefined;
    for (const [index, { file, type }] of all.entries()) {
      await attempt(file.name, async () => {
        const body = new FormData();
        body.append('file', file);
        const query = new URLSearchParams({ type, title: file.name.slice(0, 160) });
        const saved = await upload(`${path}/documents?${query}`, body,
          percent => setProgress(`${t('Uploading')} ${index + 1}/${all.length}: ${percent}%`));
        if (type === 'PHOTO' && !main) main = saved.id;
      });
    }
    if (main) await attempt(t('Photos'), () => api('PUT', `${path}/photo`, { documentId: main }));
    setDraft({});
    localStorage.removeItem(draftKey);
    if (failed.length) alert(`${t('Saved, but these were not added:')}\n${failed.join('\n')}`);
    router.push(`/assets/${id}`);
  }

  function next(event: FormEvent) {
    event.preventDefault();
    if (step < steps.length - 1) setStep(step + 1);
    else save();
  }

  const review = Object.entries(draft).filter(([, v]) => v);
  const reviewText = (name: string, value: string) =>
    name === 'categoryId' ? categoryName(categories.data, value) : words(value);

  return (
    <>
      <h1>{t('Add asset')}</h1>
      <ol className="steps">
        {steps.map((name, i) => (
          <li key={name} aria-current={i === step ? 'step' : undefined}>
            <button type="button" className="plain" onClick={() => setStep(i)}>{i + 1}. {t(name)}</button>
          </li>
        ))}
      </ol>
      <Card title={steps[step]}>
        <p className="muted">{t('Only the name is required. The rest can be added later.')}</p>
        <form className="form" onSubmit={next}>
          {step === 0 && <>
            {input('name', 'Name')}
            {choice('categoryId', 'Category', (categories.data ?? []).map(c => [c.id, categoryName(categories.data, c.id)]))}
            {choice('status', 'Status', statuses.map(v => [v, words(v)]))}
            {!!own.data?.length && choice('statusLabel', 'Your own status', own.data.map(s => [s.name, s.name]))}
            {choice('condition', 'Condition', conditions.map(v => [v, words(v)]))}
            {input('description', 'Notes')}
            {!!known.data?.length && (
              <div className="wide">
                <p className="muted">{t('Like something you registered before?')}</p>
                {known.data.map((k, i) => (
                  <button key={i} type="button" className="plain" onClick={() => setDraft(d => ({
                    ...d, ...Object.fromEntries(['brand', 'manufacturer', 'model', 'categoryId'].filter(n => k[n]).map(n => [n, k[n]])),
                  }))}>
                    {t('Copy from')} {k.source}: {[k.brand, k.model].filter(Boolean).join(' ')}
                  </button>
                ))}
              </div>
            )}
          </>}
          {step === 1 && fields.map(f => {
            const label = f.label ?? f.name.replace(/([A-Z])/g, ' $1').toLowerCase().replace(/^./, c => c.toUpperCase());
            if (f.type === 'select') return choice(f.name, label, (f.options as string[]).map(v => [v, words(v)]));
            if (f.type !== 'textarea') return input(f.name, label);
            return (
              <label className="field wide" key={f.name}>{t(label)}
                <textarea rows={3} value={draft[f.name] ?? ''} onChange={e => set(f.name, e.target.value)} />
                {f.hint && <small>{t(f.hint)}</small>}
              </label>
            );
          })}
          {step === 2 && <>
            {input('purchasedOn', 'Purchase date', 'date')}{input('price', 'Price', 'number')}{input('currency', 'Currency')}
            {input('vendor', 'Vendor')}{input('invoiceNumber', 'Invoice number')}
          </>}
          {step === 3 && <>
            {input('warrantyName', 'Warranty name')}
            {choice('warrantyType', 'Type', ['MANUFACTURER', 'RETAILER', 'EXTENDED', 'SERVICE_CONTRACT', 'PARTS', 'LABOUR'].map(v => [v, words(v)]))}
            {input('warrantyProvider', 'Provider')}{input('warrantyEnds', 'Ends', 'date')}
          </>}
          {step === 4 && <>
            {choice('documentType', 'Kind of document', documentTypes.filter(v => v !== 'PHOTO').map(v => [v, words(v)]))}
            <label className="field">{t('Files')}
              <input type="file" multiple accept=".pdf,.png,.jpg,.jpeg,.webp" onChange={e => {
                const type = draft.documentType || 'RECEIPT';
                setFiles([...files, ...Array.from(e.target.files ?? []).map(file => ({ file, type }))]);
                e.target.value = '';
              }} />
            </label>
            <ul className="wide">
              {files.map((f, i) => (
                <li key={i}>{f.file.name} ({words(f.type)}){' '}
                  <button type="button" className="plain" onClick={() => setFiles(files.filter((_, at) => at !== i))}>{t('Remove')}</button>
                </li>
              ))}
            </ul>
          </>}
          {step === 5 && <>
            <label className="field">{t('Photos')}
              <input type="file" multiple accept="image/png,image/jpeg,image/webp" onChange={e => setPhotos(Array.from(e.target.files ?? []))} />
              <small>{t('The first becomes the main photo.')}</small>
            </label>
            <ul className="wide">{photos.map((p, i) => <li key={i}>{p.name}</li>)}</ul>
          </>}
          {step === 6 && (
            <dl className="summary wide">
              {review.map(([k, v]) => (
                <div key={k}><dt>{t(k.replace(/([A-Z])/g, ' $1').toLowerCase().replace(/^./, c => c.toUpperCase()).replace(' id', ''))}</dt><dd>{reviewText(k, v)}</dd></div>
              ))}
              <div><dt>{t('Files')}</dt><dd>{files.length + photos.length}</dd></div>
            </dl>
          )}
          <div className="wide actions">
            {step > 0 && <button type="button" className="plain" onClick={() => setStep(step - 1)}>{t('Back')}</button>}
            <button disabled={!!progress}>{t(step < steps.length - 1 ? 'Next' : 'Save asset')}</button>
            {step < steps.length - 1 && <button type="button" className="plain" disabled={!!progress} onClick={save}>{t('Save now')}</button>}
            {review.length > 0 && <button type="button" className="plain" onClick={() => { setDraft({}); setStep(0); }}>{t('Discard draft')}</button>}
            {progress && <p role="status">{progress}</p>}
            {error && <p role="alert" className="error">{error}</p>}
          </div>
        </form>
        <small>{t('What you type is kept on this computer until you save or discard it. Files are not.')}</small>
      </Card>
      <Card title="Or import a CSV file">
        <Form submit="Import" fields={[
          { name: 'file', type: 'file', required: true },
          { name: 'mapping', hint: 'Only if your column names differ, for example Item=name,Make=brand' },
          { name: 'dryRun', label: 'Only check the file', type: 'checkbox', value: true },
        ]} onSubmit={async v => {
          const body = new FormData();
          body.append('file', v.file);
          const query = new URLSearchParams({ dryRun: String(v.dryRun), ...(v.mapping ? { mapping: v.mapping } : {}) });
          const r = await api('POST', `${base}/assets/import?${query}`, body);
          if (r.errors.length) throw new Error(r.errors.map((e: any) => `Row ${e.row}: ${e.message}`).join('; '));
          return v.dryRun ? `${r.rows} rows are fine. Untick the box to import.` : `Imported ${r.imported} assets.`;
        }} />
      </Card>
    </>
  );
}
