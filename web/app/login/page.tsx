'use client';

import { LanguagePicker, t } from '@/lib/i18n';
import { useRouter } from 'next/navigation';
import { useState } from 'react';
import { api, signIn } from '@/lib/api';
import { Form } from '@/lib/ui';
import { Icon, Logo } from '@/lib/icons';

export default function Login() {
  const router = useRouter();
  const [mode, setMode] = useState<'in' | 'register' | 'forgot'>('in');
  const [needsCode, setNeedsCode] = useState(false);
  return (
    <div className="auth">
    <aside>
      <Logo />
      <p>{t("Your assets. Their complete history.")}</p>
      <ul>
        <li><Icon name="shield" />{t("Warranties")}</li>
        <li><Icon name="wrench" />{t("Maintenance")}</li>
        <li><Icon name="file" />{t("Documents")}</li>
        <li><Icon name="scan" />{t("Scan a label")}</li>
      </ul>
    </aside>
    <main>
      <h1>AssetCare</h1>
      <section className="card">
        {mode === 'in' && (
          <Form key="in" submit="Sign in" fields={[
            { name: 'email', type: 'email', required: true },
            { name: 'password', type: 'password', required: true },
            ...(needsCode ? [{ name: 'code', label: 'Authenticator code', required: true, hint: 'Or one of your recovery codes' }] : []),
          ]} onSubmit={async v => {
            try {
              await signIn(v.email, v.password, v.code);
            } catch (e: any) {
              if (/authenticator code/i.test(e.message)) setNeedsCode(true);
              throw e;
            }
            const next = sessionStorage.getItem('ac-next');
            sessionStorage.removeItem('ac-next');
            router.replace(next ?? '/');
          }} />
        )}
        {mode === 'register' && (
          <Form key="register" submit="Create account" fields={[
            { name: 'displayName', label: 'Your name', required: true },
            { name: 'email', type: 'email', required: true },
            { name: 'password', type: 'password', required: true, hint: 'At least 10 characters' },
          ]} onSubmit={async v => (await api('POST', '/auth/register', v)).message} />
        )}
        {mode === 'forgot' && (
          <Form key="forgot" submit="Send reset link" fields={[{ name: 'email', type: 'email', required: true }]}
            onSubmit={async v => (await api('POST', '/auth/forgot-password', v)).message} />
        )}
        <div className="actions">
          {mode !== 'in' && <button className="plain" onClick={() => setMode('in')}>{t("Sign in")}</button>}
          {mode !== 'register' && <button className="plain" onClick={() => setMode('register')}>{t("Create account")}</button>}
          {mode !== 'forgot' && <button className="plain" onClick={() => setMode('forgot')}>{t("Forgot password")}</button>}
        </div>
      </section>
      <div><LanguagePicker /></div>
    </main>
    </div>
  );
}
