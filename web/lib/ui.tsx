'use client';

import { FormEvent, ReactNode, useCallback, useEffect, useId, useState } from 'react';
import { api } from './api';
import { t } from './i18n';
import { formatDate } from './prefs';

/** Loads a GET path. Pass null to wait. */
export function useLoad<T = any>(path: string | null) {
  const [data, setData] = useState<T>();
  const [error, setError] = useState('');
  const [version, setVersion] = useState(0);
  useEffect(() => {
    if (!path) return;
    let live = true;
    setError('');
    api<T>('GET', path).then(
      d => live && setData(d),
      e => live && (setData(undefined), setError(e.message)),
    );
    return () => {
      live = false;
    };
  }, [path, version]);
  const reload = useCallback(() => setVersion(v => v + 1), []);
  return { data, error, reload };
}

export function words(value: unknown): string {
  if (value === null || value === undefined || value === '') return '—';
  if (typeof value === 'boolean') return t(value ? 'Yes' : 'No');
  if (Array.isArray(value)) return value.map(words).join(', ') || '—';
  const text = String(value);
  if (/^\d{4}-\d\d-\d\d([T ]\d\d:|$)/.test(text)) return formatDate(text);
  if (/^[A-Z][A-Z_]+$/.test(text)) return t(text[0] + text.slice(1).toLowerCase().replaceAll('_', ' '));
  return text;
}

export type Field = {
  name: string;
  label?: string;
  type?: 'text' | 'number' | 'date' | 'datetime' | 'email' | 'password' | 'textarea' | 'checkbox' | 'select' | 'multi' | 'file';
  options?: (string | [string, string])[];
  required?: boolean;
  value?: unknown;
  hint?: string;
};

const label = (f: Field) => t(f.label ?? f.name.replace(/([A-Z])/g, ' $1').toLowerCase().replace(/^./, c => c.toUpperCase()));

/** Reads a form back into a JSON body: blanks are left out, numbers and dates typed. */
function collect(fields: Field[], form: HTMLFormElement) {
  const data = new FormData(form);
  const out: Record<string, any> = {};
  for (const f of fields) {
    if (f.type === 'checkbox') out[f.name] = data.has(f.name);
    else if (f.type === 'multi') out[f.name] = data.getAll(f.name);
    else if (f.type === 'file') out[f.name] = data.get(f.name);
    else {
      const raw = String(data.get(f.name) ?? '').trim();
      if (!raw) continue;
      out[f.name] = f.type === 'number' ? Number(raw) : f.type === 'datetime' ? new Date(raw).toISOString() : raw;
    }
  }
  return out;
}

export function Form({ fields, submit, onSubmit, children }: {
  fields: Field[];
  submit: string;
  onSubmit: (values: Record<string, any>) => Promise<unknown>;
  children?: ReactNode;
}) {
  const id = useId();
  const [error, setError] = useState('');
  const [done, setDone] = useState('');
  const [busy, setBusy] = useState(false);
  async function handle(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const form = event.currentTarget;
    setBusy(true);
    setError('');
    setDone('');
    try {
      const message = await onSubmit(collect(fields, form));
      if (typeof message === 'string') setDone(message);
    } catch (e: any) {
      setError(e.message);
    } finally {
      setBusy(false);
    }
  }
  return (
    <form onSubmit={handle} className="form">
      {fields.map(f => {
        const key = `${id}-${f.name}`;
        const common = { id: key, name: f.name, required: f.required, defaultValue: (f.value ?? '') as string };
        const options = (f.options ?? []).map(o => (Array.isArray(o) ? o : [o, words(o)]));
        if (f.type === 'checkbox')
          return (
            <label key={key} className="check">
              <input type="checkbox" name={f.name} defaultChecked={Boolean(f.value)} /> {label(f)}
            </label>
          );
        if (f.type === 'multi')
          return (
            <fieldset key={key} className="wide">
              <legend>{label(f)}</legend>
              {options.map(([v, text]) => (
                <label key={v} className="check">
                  <input type="checkbox" name={f.name} value={v} defaultChecked={(f.value as string[] | undefined)?.includes(v)} /> {text}
                </label>
              ))}
            </fieldset>
          );
        return (
          <div key={key} className={f.type === 'textarea' ? 'field wide' : 'field'}>
            <label htmlFor={key}>
              {label(f)}
              {f.required && <span aria-hidden> *</span>}
            </label>
            {f.type === 'textarea' ? (
              <textarea {...common} rows={3} />
            ) : f.type === 'select' ? (
              <select {...common}>
                <option value="">{f.required ? t('Choose…') : '—'}</option>
                {options.map(([v, text]) => (
                  <option key={v} value={v}>{text}</option>
                ))}
              </select>
            ) : f.type === 'file' ? (
              <input id={key} name={f.name} type="file" required={f.required} />
            ) : (
              <input {...common} type={f.type === 'datetime' ? 'datetime-local' : f.type ?? 'text'} step={f.type === 'number' ? 'any' : undefined} />
            )}
            {f.hint && <small>{t(f.hint)}</small>}
          </div>
        );
      })}
      {children}
      <div className="wide actions">
        <button disabled={busy}>{t(busy ? 'Working…' : submit)}</button>
        {error && <p role="alert" className="error">{error}</p>}
        {done && <p role="status" className="ok">{t(done)}</p>}
      </div>
    </form>
  );
}

export function Table({ rows, columns, empty, actions }: {
  rows: any[] | undefined;
  columns: (string | [string, (row: any) => ReactNode])[];
  empty: string;
  actions?: (row: any) => ReactNode;
}) {
  if (!rows) return <p className="muted">{t('Loading…')}</p>;
  if (!rows.length) return <p className="empty">{t(empty)}</p>;
  const cols = columns.map(c => (typeof c === 'string' ? ([label({ name: c }), (r: any) => words(r[c])] as const) : c));
  return (
    <div className="scroll">
      <table>
        <thead>
          <tr>
            {cols.map(([title]) => <th key={title} scope="col">{t(title)}</th>)}
            {actions && <th scope="col"><span className="hidden">{t('Actions')}</span></th>}
          </tr>
        </thead>
        <tbody>
          {rows.map((row, i) => (
            <tr key={row.id ?? `${row.assetId}-${i}`}>
              {cols.map(([title, render]) => <td key={title}>{render(row)}</td>)}
              {actions && <td className="row-actions">{actions(row)}</td>}
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  );
}

/** A button that runs something and says so if it fails. */
export function Action({ children, run, confirm, plain }: {
  children: ReactNode;
  run: () => Promise<unknown>;
  confirm?: string;
  plain?: boolean;
}) {
  const [busy, setBusy] = useState(false);
  return (
    <button
      type="button"
      className={plain ? 'plain' : ''}
      disabled={busy}
      onClick={async () => {
        if (confirm && !window.confirm(t(confirm))) return;
        setBusy(true);
        try {
          await run();
        } catch (e: any) {
          window.alert(e.message);
        } finally {
          setBusy(false);
        }
      }}
    >
      {typeof children === 'string' ? t(children) : children}
    </button>
  );
}

export function Card({ title, children, add, addLabel }: {
  title: string;
  children: ReactNode;
  add?: (close: () => void) => ReactNode;
  addLabel?: string;
}) {
  const [open, setOpen] = useState(false);
  return (
    <section className="card">
      <header>
        <h2>{t(title)}</h2>
        {add && (
          <button type="button" className="plain" aria-expanded={open} onClick={() => setOpen(!open)}>
            {t(open ? 'Close' : addLabel ?? 'Add')}
          </button>
        )}
      </header>
      {open && add?.(() => setOpen(false))}
      {children}
    </section>
  );
}

/** Bars drawn with plain elements; the figure is written beside each, so colour and length are not the only cue. */
export function Bars({ rows, empty }: { rows: { label: string; value: number }[] | undefined; empty: string }) {
  if (!rows) return <p className="muted">{t('Loading…')}</p>;
  if (!rows.some(r => r.value > 0)) return <p className="empty">{t(empty)}</p>;
  const most = Math.max(...rows.map(r => r.value));
  return (
    <dl className="bars">
      {rows.map(r => (
        <div key={r.label}>
          <dt>{r.label}</dt>
          <dd><span aria-hidden style={{ width: `${(r.value / most) * 100}%` }} /></dd>
          <dd>{r.value.toLocaleString()}</dd>
        </div>
      ))}
    </dl>
  );
}

export function Failed({ error }: { error: string }) {
  return error ? <p role="alert" className="error">{error}</p> : null;
}

export const statuses = ['ACTIVE', 'IN_USE', 'AVAILABLE', 'UNDER_MAINTENANCE', 'UNDER_REPAIR', 'DAMAGED', 'LOST', 'STOLEN', 'SOLD', 'DISPOSED'];
export const conditions = ['NEW', 'EXCELLENT', 'GOOD', 'FAIR', 'POOR', 'DAMAGED', 'NON_FUNCTIONAL'];
export const shareable = ['PURCHASE', 'WARRANTY', 'REPAIR', 'MAINTENANCE', 'INSPECTION', 'COMPONENT', 'PHOTO'];
