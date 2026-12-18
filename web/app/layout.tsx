import { Localised } from '@/lib/i18n';
import './globals.css';
import type { Metadata, Viewport } from 'next';

export const metadata: Metadata = { title: 'AssetCare', description: 'Your assets. Their complete history.' };
export const viewport: Viewport = { width: 'device-width', initialScale: 1 };

export default function Root({ children }: { children: React.ReactNode }) {
  return (
    <html lang="en">
      <body><Localised>{children}</Localised></body>
    </html>
  );
}
