'use client';

import { useRouter } from 'next/navigation';
import { useState } from 'react';
import { api, signIn } from '@/lib/api';
import { Form } from '@/lib/ui';

export default function Login() {
  const router = useRouter();
  const [mode, setMode] = useState<'in' | 'register' | 'forgot'>('in');
  return (
    <main className="narrow">
      <h1>AssetCare</h1>
      <p className="muted">Your assets. Their complete history.</p>
      <section className="card">
        {mode === 'in' && (
          <Form key="in" submit="Sign in" fields={[
            { name: 'email', type: 'email', required: true },
            { name: 'password', type: 'password', required: true },
          ]} onSubmit={async v => {
            await signIn(v.email, v.password);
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
          {mode !== 'in' && <button className="plain" onClick={() => setMode('in')}>Sign in</button>}
          {mode !== 'register' && <button className="plain" onClick={() => setMode('register')}>Create account</button>}
          {mode !== 'forgot' && <button className="plain" onClick={() => setMode('forgot')}>Forgot password</button>}
        </div>
      </section>
    </main>
  );
}
