'use client';

import { Fragment, ReactNode, useEffect, useState } from 'react';
import { applyPrefs } from './prefs';
import translations from './translations.json';

/** The English text is the key, so anything without a translation simply stays in English. */
const table = translations as Record<string, string[]>;
const languages: Record<string, string> = { en: 'English', si: 'සිංහල', ta: 'தமிழ்' };
let language = 'en';
let show: (code: string) => void = () => {};

function apply(code: string) {
  language = code in languages ? code : 'en';
  document.documentElement.lang = language;
  show(language);
}

export function t(text: string): string {
  return language === 'en' ? text : table[text]?.[language === 'si' ? 0 : 1] ?? text;
}

/** Starts in English, as the server rendered it, then changes to the saved language. */
export function Localised({ children }: { children: ReactNode }) {
  const [shown, setShown] = useState('en');
  useEffect(() => {
    show = setShown;
    applyPrefs();
    apply(localStorage.getItem('ac-lang') ?? 'en');
  }, []);
  return <Fragment key={shown}>{children}</Fragment>;
}

export function LanguagePicker() {
  return (
    <>
      <select aria-label={t('Language')} value={language} onChange={e => {
        localStorage.setItem('ac-lang', e.target.value);
        // Redrawn in place: reloading could cut off a sign-in refresh halfway and end the session.
        apply(e.target.value);
      }}>
        {Object.entries(languages).map(([code, name]) => <option key={code} value={code}>{name}</option>)}
      </select>
      {language !== 'en' && <small>{t('Draft translation. Some messages are still in English.')}</small>}
    </>
  );
}
