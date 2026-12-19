'use client';

import { Fragment, ReactNode, useState } from 'react';
import { api } from '@/lib/api';
import { t } from '@/lib/i18n';

type Entry = { key: string; shown: boolean };

/** The saved order, with anything added since at the end. */
function read(saved: string | undefined | null, keys: string[]): Entry[] {
  const kept = (saved ?? '').split(',').filter(Boolean).map(k => ({ key: k.replace('-', ''), shown: !k.startsWith('-') }));
  return [...kept, ...keys.filter(k => !kept.some(e => e.key === k)).map(key => ({ key, shown: true }))];
}

/** Home screen sections in the order the person chose, which follows them to the phone. */
export function Arranged({ saved, sections }: { saved?: string | null; sections: Record<string, [string, ReactNode]> }) {
  const [open, setOpen] = useState(false);
  const [changed, setChanged] = useState<Entry[]>();
  const [error, setError] = useState('');
  const all = changed ?? read(saved, Object.keys(sections));
  // Names only the phone uses are kept in the saved order but not offered here.
  const here = all.filter(e => e.key in sections);

  function save(next: Entry[]) {
    setChanged(next);
    setError('');
    api('PATCH', '/users/me', { homeLayout: next.map(e => (e.shown ? '' : '-') + e.key).join(',') })
      .catch(e => setError(e.message));
  }
  function move(key: string, by: number) {
    const other = here[here.findIndex(e => e.key === key) + by];
    const next = [...all];
    const from = next.findIndex(e => e.key === key), to = next.findIndex(e => e.key === other.key);
    [next[from], next[to]] = [next[to], next[from]];
    save(next);
  }

  return (
    <>
      <div className="bar">
        <button type="button" className="plain" aria-expanded={open} onClick={() => setOpen(!open)}>
          {t(open ? 'Done' : 'Arrange home')}
        </button>
      </div>
      {open && (
        <section className="card" aria-label={t('Arrange home')}>
          {error && <p className="error" role="alert">{error}</p>}
          <ul className="arrange">
            {here.map((e, i) => {
              const name = t(sections[e.key][0]);
              return (
                <li key={e.key}>
                  <label className="check">
                    <input type="checkbox" checked={e.shown}
                      onChange={() => save(all.map(x => (x.key === e.key ? { ...x, shown: !x.shown } : x)))} /> {name}
                  </label>
                  <button type="button" className="plain" disabled={i === 0} aria-label={`${t('Move up')}: ${name}`}
                    onClick={() => move(e.key, -1)}>↑</button>
                  <button type="button" className="plain" disabled={i === here.length - 1} aria-label={`${t('Move down')}: ${name}`}
                    onClick={() => move(e.key, 1)}>↓</button>
                </li>
              );
            })}
          </ul>
        </section>
      )}
      {here.filter(e => e.shown).map(e => <Fragment key={e.key}>{sections[e.key][1]}</Fragment>)}
    </>
  );
}
