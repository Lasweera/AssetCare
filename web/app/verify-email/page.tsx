'use client';

import { t } from '@/lib/i18n';
import Link from 'next/link';
import { api } from '@/lib/api';
import { Form } from '@/lib/ui';

export default function Verify() {
  return (
    <main className="narrow">
      <h1>{t("Confirm your email")}</h1>
      <Form submit="Confirm" fields={[]} onSubmit={async () => {
        // The token is in the fragment, which is never sent to a server log.
        const token = new URLSearchParams(location.hash.slice(1)).get('token');
        await api('POST', '/auth/verify-email', { token });
        return 'Email confirmed. You can sign in.';
      }} />
      <Link href="/login">{t("Go to sign in")}</Link>
    </main>
  );
}
