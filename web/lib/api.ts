'use client';

/** The access token lives in memory only; the refresh token is an HttpOnly cookie. */
let token: string | null = null;
let refreshing: Promise<boolean> | null = null;

export class ApiError extends Error {
  constructor(public status: number, message: string) {
    super(message);
  }
}

export function refresh(): Promise<boolean> {
  // One refresh at a time: each refresh token works only once.
  refreshing ??= navigator.locks
    .request('ac-refresh', async () => {
      const res = await fetch('/api/v1/auth/refresh', { method: 'POST', headers: { 'X-Client': 'web' } });
      token = res.ok ? (await res.json()).accessToken : null;
      return res.ok;
    })
    .finally(() => (refreshing = null)) as Promise<boolean>;
  return refreshing;
}

export async function request(method: string, path: string, body?: unknown): Promise<Response> {
  const send = () => {
    const headers: Record<string, string> = { 'X-Client': 'web', 'Accept-Language': document.documentElement.lang || 'en' };
    if (token) headers.Authorization = `Bearer ${token}`;
    const form = body instanceof FormData;
    if (body !== undefined && !form) headers['Content-Type'] = 'application/json';
    return fetch(`/api/v1${path}`, {
      method,
      headers,
      body: body === undefined ? undefined : form ? body : JSON.stringify(body),
    });
  };
  let res = await send();
  if (res.status === 401 && !path.startsWith('/auth/') && (await refresh())) res = await send();
  if (!res.ok) {
    const problem = await res.json().catch(() => null);
    throw new ApiError(res.status, problem?.detail ?? problem?.message ?? `Request failed (${res.status})`);
  }
  return res;
}

export async function api<T = any>(method: string, path: string, body?: unknown): Promise<T> {
  const res = await request(method, path, body);
  const text = await res.text();
  return (text ? JSON.parse(text) : undefined) as T;
}

export async function signIn(email: string, password: string, code?: string) {
  const res = await api<{ accessToken: string }>('POST', '/auth/login', { email, password, code });
  token = res.accessToken;
}

export async function signOut() {
  await api('POST', '/auth/logout').catch(() => {});
  token = null;
}

/** An upload that reports how far it has got, which fetch cannot do. */
export async function upload<T = any>(path: string, body: FormData, progress: (percent: number) => void): Promise<T> {
  // A light request first, so an expired token is renewed before the file is sent.
  await request('GET', '/users/me');
  return new Promise((resolve, reject) => {
    const xhr = new XMLHttpRequest();
    xhr.open('POST', `/api/v1${path}`);
    xhr.setRequestHeader('X-Client', 'web');
    xhr.setRequestHeader('Accept-Language', document.documentElement.lang || 'en');
    if (token) xhr.setRequestHeader('Authorization', `Bearer ${token}`);
    xhr.upload.onprogress = e => e.lengthComputable && progress(Math.round((e.loaded / e.total) * 100));
    xhr.onload = () => {
      const data = xhr.responseText ? JSON.parse(xhr.responseText) : undefined;
      if (xhr.status < 300) resolve(data);
      else reject(new ApiError(xhr.status, data?.detail ?? data?.message ?? `Request failed (${xhr.status})`));
    };
    xhr.onerror = () => reject(new ApiError(0, 'The upload did not finish'));
    xhr.send(body);
  });
}

/** Files need the token too, so they are fetched and then handed to the browser. */
export async function download(path: string, method = 'GET', body?: unknown) {
  const res = await request(method, path, body);
  const name = /filename="?([^";]+)/.exec(res.headers.get('Content-Disposition') ?? '')?.[1] ?? 'download';
  const url = URL.createObjectURL(await res.blob());
  const link = document.createElement('a');
  link.href = url;
  link.download = name;
  link.click();
  setTimeout(() => URL.revokeObjectURL(url), 1000);
}

/** Lets the browser fetch a file itself, through a link that expires after a minute. */
export async function downloadLink(path: string) {
  const { url } = await api<{ url: string }>('GET', path);
  location.assign(url);
}

export async function blobUrl(path: string) {
  return URL.createObjectURL(await (await request('GET', path)).blob());
}
