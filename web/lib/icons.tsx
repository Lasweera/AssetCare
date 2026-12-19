/** Small line icons, drawn here so no icon package is needed. */
const paths = {
  home: 'M3 11l9-8 9 8M5 9.5V21h5v-6h4v6h5V9.5',
  box: 'M21 8l-9-5-9 5 9 5 9-5zM3 8v8l9 5 9-5V8M12 13v8',
  wrench: 'M14.7 6.3a4 4 0 00-5.4 5.4L3 18l3 3 6.3-6.3a4 4 0 005.4-5.4l-2.5 2.5-3-3 2.5-2.5z',
  tool: 'M13 2L3 14h8l-1 8 10-12h-8l1-8z',
  shield: 'M12 3l8 3v5c0 5-3.4 8.6-8 10-4.6-1.4-8-5-8-10V6l8-3zM8.5 12l2.5 2.5 4.5-5',
  file: 'M14 2H6v20h12V6l-4-4zM14 2v4h4M9 13h6M9 17h6',
  store: 'M4 9l1-5h14l1 5M4 9v11h16V9M4 9a2.7 2.7 0 005.3 0 2.7 2.7 0 005.4 0A2.7 2.7 0 0020 9M10 20v-6h4v6',
  people: 'M9 11a4 4 0 100-8 4 4 0 000 8zM2 21a7 7 0 0114 0M16 3.5a4 4 0 010 7.5M18 14.5a7 7 0 014 6.5',
  pin: 'M12 22s7-6.2 7-12A7 7 0 005 10c0 5.800 7 12 7 12zM12 12.500a2.500 2.500 0 100-5 2.500 2.500 0 000 5z',
  chart: 'M4 20V10M10 20V4M16 20v-7M22 20H2',
  bell: 'M18 9a6 6 0 10-12 0c0 7-3 8-3 8h18s-3-1-3-8M10 21h4',
  settings: 'M4 7h10M18 7h2M4 17h2M10 17h10M16 4.500v5M8 14.500v5',
  layers: 'M12 3l9 5-9 5-9-5 9-5zM3 13l9 5 9-5',
  alert: 'M12 3L2 20h20L12 3zM12 10v4M12 17.500v.01',
  inbox: 'M3 13l3-9h12l3 9v7H3v-7zM3 13h5l1.500 3h5l1.500-3h5',
  briefcase: 'M3 7h18v13H3V7zM8 7V4h8v3M3 13h18',
  scan: 'M4 8V4h4M16 4h4v4M20 16v4h-4M8 20H4v-4M4 12h16',
  plus: 'M12 5v14M5 12h14',
};
export type IconName = keyof typeof paths;

export function Icon({ name }: { name: IconName }) {
  return (
    <svg className="icon" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.8"
      strokeLinecap="round" strokeLinejoin="round" aria-hidden="true" focusable="false">
      <path d={paths[name]} />
    </svg>
  );
}

/** The app icon: a shield with a tick. */
export function Logo() {
  return (
    <svg className="logo" viewBox="0 0 48 48" aria-hidden="true" focusable="false">
      <rect width="48" height="48" rx="11" fill="#13294b" />
      <path d="M11 11h26v13c0 9-6 14-13 14s-13-5-13-14V11z" fill="#2557d6" />
      <path d="M17 24l5 5 9-10" fill="none" stroke="#fff" strokeWidth="4" strokeLinecap="round" strokeLinejoin="round" />
    </svg>
  );
}
