'use client';

import Link from 'next/link';
import { usePathname, useRouter } from 'next/navigation';
import { createContext, useContext, useEffect, useState } from 'react';
import { api, refresh, signOut } from '@/lib/api';
import { LanguagePicker, t } from '@/lib/i18n';

export type Workspace = { id: string; name: string; type: string; role: string };

const Context = createContext<{ ws: Workspace; base: string; all: Workspace[]; reload: () => Promise<void> }>(null!);
export const useWorkspace = () => useContext(Context);

const links = [
  ['/', 'Home'], ['/assets', 'Assets'], ['/maintenance', 'Maintenance'], ['/repairs', 'Repairs'],
  ['/documents', 'Documents'], ['/business', 'Business'], ['/reports', 'Reports'], ['/recalls', 'Recalls'],
  ['/transfers', 'Incoming'], ['/service-jobs', 'Service jobs'], ['/scan', 'Scan'],
  ['/notifications', 'Notifications'], ['/settings', 'Settings'],
];

export default function App({ children }: { children: React.ReactNode }) {
  const router = useRouter();
  const path = usePathname();
  const [all, setAll] = useState<Workspace[]>();
  const [current, setCurrent] = useState<string>();
  const [unread, setUnread] = useState(0);
  const [admin, setAdmin] = useState(false);

  async function load() {
    const list = await api<Workspace[]>('GET', '/workspaces');
    setAll(list);
    const wanted = new URLSearchParams(location.search).get('ws') ?? localStorage.getItem('ac-ws');
    setCurrent(list.find(w => w.id === wanted)?.id ?? list[0].id);
  }

  useEffect(() => {
    refresh().then(ok => {
      // 403 means an administrator who still has to turn on two-step sign-in.
      if (ok) api('GET', '/admin/overview').then(() => setAdmin(true), e => setAdmin(e.status === 403));
      if (ok) return load();
      // Come back to the emailed link after signing in.
      sessionStorage.setItem('ac-next', location.pathname + location.search + location.hash);
      router.replace('/login');
    });
  }, []);

  useEffect(() => {
    if (all) api('GET', '/notifications').then(n => setUnread(n.unread), () => {});
  }, [all, path]);

  const ws = all?.find(w => w.id === current);
  if (!ws || !all) return <p className="narrow">{t("Loading…")}</p>;
  return (
    <Context.Provider value={{ ws, base: `/workspaces/${ws.id}`, all, reload: load }}>
      <div className="shell">
        <div className="side">
          <div className="brand">AssetCare</div>
          <label>
            <span className="hidden">{t("Workspace")}</span>
            <select value={ws.id} onChange={e => {
              localStorage.setItem('ac-ws', e.target.value);
              setCurrent(e.target.value);
              router.push('/');
            }}>
              {all.map(w => <option key={w.id} value={w.id}>{w.name}</option>)}
            </select>
          </label>
          <nav aria-label="Main">
            {(admin ? [...links, ['/admin', 'Administration']] : links).map(([href, text]) => (
              <Link key={href} href={href} aria-current={(href === '/' ? path === '/' : path.startsWith(href)) ? 'page' : undefined}>
                {t(text)}{href === '/notifications' && unread > 0 ? ` (${unread})` : ''}
              </Link>
            ))}
          </nav>
          <LanguagePicker />
          <button className="plain" onClick={async () => { await signOut(); router.replace('/login'); }}>{t("Sign out")}</button>
        </div>
        {/* Remounted per workspace, so nothing from another one stays on screen. */}
        <main key={ws.id}>{children}</main>
      </div>
    </Context.Provider>
  );
}
