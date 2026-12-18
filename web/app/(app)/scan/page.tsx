'use client';

import { t } from '@/lib/i18n';
import { useRouter } from 'next/navigation';
import { useEffect, useRef, useState } from 'react';
import { api } from '@/lib/api';
import { Card, Form } from '@/lib/ui';
import { useWorkspace } from '../layout';

export default function Scan() {
  const router = useRouter();
  const { base } = useWorkspace();
  const video = useRef<HTMLVideoElement>(null);
  const [note, setNote] = useState('');

  useEffect(() => {
    const Detector = (window as any).BarcodeDetector;
    if (!Detector) {
      setNote('This browser cannot scan with the camera. Use your phone camera on the label, or type the code below.');
      return;
    }
    let stream: MediaStream | undefined;
    let timer: ReturnType<typeof setInterval>;
    let stopped = false;
    navigator.mediaDevices.getUserMedia({ video: { facingMode: 'environment' } }).then(s => {
      if (stopped) return s.getTracks().forEach(t => t.stop());
      stream = s;
      video.current!.srcObject = s;
      const detector = new Detector();
      timer = setInterval(async () => {
        const [code] = await detector.detect(video.current).catch(() => []);
        const token = code && /\/p\/([^/?#]+)/.exec(code.rawValue)?.[1];
        if (token) router.push(`/p/${token}`);
      }, 400);
    }, () => setNote('Camera access was not allowed. Type the code below instead.'));
    return () => {
      stopped = true;
      clearInterval(timer);
      stream?.getTracks().forEach(t => t.stop());
    };
  }, [router]);

  return (
    <>
      <h1>{t("Scan a label")}</h1>
      <Card title="Camera">
        {note ? <p>{note}</p> : <video ref={video} autoPlay muted playsInline style={{ maxWidth: '100%' }} />}
      </Card>
      <Card title="Or find by code">
        <Form submit="Find" fields={[{ name: 'q', label: 'AssetCare code, barcode or serial number', required: true }]} onSubmit={async v => {
          const found = await api('GET', `${base}/assets?q=${encodeURIComponent(v.q)}`);
          if (!found.items.length) throw new Error('Nothing matches in this workspace.');
          router.push(found.items.length === 1 ? `/assets/${found.items[0].id}` : '/assets');
        }} />
      </Card>
    </>
  );
}
