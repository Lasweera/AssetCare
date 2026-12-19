'use client';

import Link from 'next/link';
import { usePathname, useRouter } from 'next/navigation';
import { createContext, useContext, useEffect, useState } from 'react';
import { api, refresh, signOut } from '@/lib/api';
import { LanguagePicker, t } from '@/lib/i18n';
import { applyPrefs } from '@/lib/prefs';
import { Icon, IconName, Logo } from '@/lib/icons';

export type Workspace = { id: string; name: string; type: string; role: string };

const Context = createContext<{ ws: Workspace; base: string; all: Workspace[]; reload: () => Promise<void> }>(null!);
export const useWorkspace = () => useContext(Context);

const icons: Record<string, IconName> = {
  '/': 'home', '/assets': 'box', '/maintenance': 'wrench', '/repairs': 'tool', '/warranties': 'shield',
  '/documents': 'file', '/providers': 'store', '/people': 'people', '/locations': 'pin', '/reports': 'chart',
  '/notifications': 'bell', '/settings': 'settings', '/business': 'briefcase', '/recalls': 'alert',
  '/transfers': 'inbox', '/service-jobs': 'layers', '/scan': 'scan', '/admin': 'settings',
};

// The third entry says in which kinds of workspace a page belongs; without it, in all of them.
const shared = ['HOUSEHOLD', 'BUSINESS', 'SERVICE_PROVIDER'];
const links: [string, string, string[]?][] = [
  ['/', 'Overview'], ['/assets', 'Assets'], ['/maintenance', 'Maintenance'], ['/repairs', 'Repairs'],
  ['/warranties', 'Warranties'], ['/documents', 'Documents'], ['/providers', 'Service providers'],
  ['/people', 'People', shared], ['/locations', 'Locations', shared], ['/reports', 'Reports'],
  ['/notifications', 'Notifications'], ['/settings', 'Settings'],
  ['/business', 'Operations', shared], ['/recalls', 'Recalls'], ['/transfers', 'Incoming'],
  ['/service-jobs', 'Service jobs'], ['/scan', 'Scan'],
];

export default function App({ children }: { children: React.ReactNode }) {
  const router = useRouter();
  const path = usePathname();
  const [all, setAll] = useState<Workspace[]>();
  const [current, setCurrent] = useState<string>();
  const [unread, setUnread] = useState(0);
  const [admin, setAdmin] = useState(false);
  const [failed, setFailed] = useState('');

  async function load() {
    const [list, me] = await Promise.all([api<Workspace[]>('GET', '/workspaces'), api('GET', '/users/me')]);
    applyPrefs(me);
    setAll(list);
    const wanted = new URLSearchParams(location.search).get('ws') ?? localStorage.getItem('ac-ws') ?? me.defaultWorkspaceId;
    setCurrent(list.find(w => w.id === wanted)?.id ?? list[0].id);
  }

  useEffect(() => {
    refresh().then(ok => {
      // 403 means an administrator who still has to turn on two-step sign-in.
      if (ok) api('GET', '/admin/me').then(() => setAdmin(true), e => setAdmin(e.status === 403));
      // Said on screen, rather than leaving "Loading" there for ever.
      if (ok) return load().catch(e => setFailed(e.message));
      // Come back to the emailed link after signing in.
      sessionStorage.setItem('ac-next', location.pathname + location.search + location.hash);
      router.replace('/login');
    });
  }, []);

  useEffect(() => {
    if (all) api('GET', '/notifications').then(n => setUnread(n.unread), () => {});
  }, [all, path]);

  const ws = all?.find(w => w.id === current);
  if (failed) return <p className="narrow error" role="alert">{failed} <a href="">{t("Try again")}</a></p>;
  if (!ws || !all) return <p className="narrow">{t("Loading…")}</p>;
  return (
    <Context.Provider value={{ ws, base: `/workspaces/${ws.id}`, all, reload: load }}>
      <div className="shell">
        <div className="side">
          <div className="brand"><Logo />AssetCare</div>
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
            {[...links.filter(([, , only]) => !only || only.includes(ws.type)), ...(admin ? [['/admin', 'Administration']] : [])].map(([href, text]) => (
              <Link key={href as string} href={href as string} aria-current={(href === '/' ? path === '/' : path.startsWith(href as string)) ? 'page' : undefined}>
                <Icon name={icons[href as string]} />
                {t(text as string)}
                {href === '/notifications' && unread > 0 && <span className="badge">{unread}</span>}
              </Link>
            ))}
          </nav>
          <div className="foot">
            <LanguagePicker />
            <button className="plain" onClick={async () => { await signOut(); router.replace('/login'); }}>{t("Sign out")}</button>
          </div>
        </div>
        {/* Remounted per workspace, so nothing from another one stays on screen. */}
        <main key={ws.id}>{children}</main>
      </div>
    </Context.Provider>
  );
}
