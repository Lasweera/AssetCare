'use client';

import Link from 'next/link';
import { api } from '@/lib/api';
import { Form } from '@/lib/ui';

export default function Reset() {
  return (
    <main className="narrow">
      <h1>Set a new password</h1>
      <Form submit="Save password" fields={[{ name: 'password', label: 'New password', type: 'password', required: true }]}
        onSubmit={async v => {
          const token = new URLSearchParams(location.hash.slice(1)).get('token');
          await api('POST', '/auth/reset-password', { token, password: v.password });
          return 'Password changed. You can sign in.';
        }} />
      <Link href="/login">Go to sign in</Link>
    </main>
  );
}
