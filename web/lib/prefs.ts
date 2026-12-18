/** Display preferences from the account, remembered on this device so pages do not flash. */
export type Prefs = { dateFormat?: string; theme?: string; largeText?: boolean; reducedMotion?: boolean; units?: string };

let current: Prefs = {};

export function applyPrefs(next?: Prefs) {
  if (next) localStorage.setItem('ac-prefs', JSON.stringify(current = {
    dateFormat: next.dateFormat, theme: next.theme, largeText: next.largeText,
    reducedMotion: next.reducedMotion, units: next.units,
  }));
  else current = JSON.parse(localStorage.getItem('ac-prefs') ?? '{}');
  const root = document.documentElement;
  root.dataset.theme = (current.theme ?? 'SYSTEM').toLowerCase();
  root.classList.toggle('large-text', !!current.largeText);
  root.classList.toggle('reduced-motion', !!current.reducedMotion);
}

export const units = () => current.units ?? 'METRIC';

/** A calendar date (yyyy-mm-dd) or a moment, in the chosen order. */
export function formatDate(text: string): string {
  const day = text.length === 10;
  const date = new Date(day ? text + 'T00:00:00' : text);
  const two = (n: number) => String(n).padStart(2, '0');
  const y = date.getFullYear(), m = two(date.getMonth() + 1), d = two(date.getDate());
  const chosen = { DMY: `${d}/${m}/${y}`, MDY: `${m}/${d}/${y}`, YMD: `${y}-${m}-${d}` }[current.dateFormat ?? ''];
  if (!chosen) return day ? date.toLocaleDateString() : date.toLocaleString();
  return day ? chosen : `${chosen} ${two(date.getHours())}:${two(date.getMinutes())}`;
}
