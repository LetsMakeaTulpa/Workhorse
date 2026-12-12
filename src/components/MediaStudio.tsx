import { useEffect, useRef, useState } from 'react';
import { Download, Film, Image, SlidersHorizontal, Upload, X } from 'lucide-react';

declare global {
  interface HTMLVideoElement {
    captureStream?: () => MediaStream;
  }
}

type Asset = { file: File; url: string; kind: 'image' | 'video' };

export function MediaStudio({ onClose }: { onClose: () => void }) {
  const [asset, setAsset] = useState<Asset | null>(null);
  const [brightness, setBrightness] = useState(100);
  const [contrast, setContrast] = useState(100);
  const [saturation, setSaturation] = useState(100);
  const [start, setStart] = useState(0);
  const [end, setEnd] = useState(0);
  const [duration, setDuration] = useState(0);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');
  const [downloadUrl, setDownloadUrl] = useState<string | null>(null);
  const imageRef = useRef<HTMLImageElement>(null);
  const videoRef = useRef<HTMLVideoElement>(null);
  const fileRef = useRef<HTMLInputElement>(null);
  const recorderRef = useRef<MediaRecorder | null>(null);
  const chunksRef = useRef<Blob[]>([]);

  useEffect(() => () => {
    if (asset) URL.revokeObjectURL(asset.url);
  }, [asset?.url]);

  useEffect(() => () => {
    if (downloadUrl) URL.revokeObjectURL(downloadUrl);
  }, [downloadUrl]);

  useEffect(() => () => {
    recorderRef.current?.stream.getTracks().forEach((track) => track.stop());
  }, []);

  const chooseFile = (file?: File) => {
    if (!file) return;
    setError('');
    setDownloadUrl(null);
    setAsset({ file, url: URL.createObjectURL(file), kind: file.type.startsWith('video/') ? 'video' : 'image' });
  };

  const saveImage = () => {
    const image = imageRef.current;
    if (!image) return;
    const canvas = document.createElement('canvas');
    canvas.width = image.naturalWidth;
    canvas.height = image.naturalHeight;
    const context = canvas.getContext('2d');
    if (!context) {
      setError('This browser could not create an image canvas.');
      return;
    }
    context.filter = `brightness(${brightness}%) contrast(${contrast}%) saturate(${saturation}%)`;
    context.drawImage(image, 0, 0);
    canvas.toBlob((blob) => {
      if (!blob) {
        setError('The edited image could not be exported.');
        return;
      }
      setDownloadUrl(URL.createObjectURL(blob));
    }, 'image/png');
  };

  const saveVideoClip = async () => {
    const video = videoRef.current;
    if (!video || typeof video.captureStream !== 'function' || typeof MediaRecorder === 'undefined') {
      setError('Video clip export is not supported by this browser. Try a current desktop Chromium browser.');
      return;
    }
    if (end <= start) {
      setError('Set an end time after the start time.');
      return;
    }
    setBusy(true);
    setError('');
    setDownloadUrl(null);
    try {
      const stream = video.captureStream();
      const mimeType = ['video/webm;codecs=vp9', 'video/webm'].find((type) => MediaRecorder.isTypeSupported(type));
      const recorder = new MediaRecorder(stream, mimeType ? { mimeType } : undefined);
      recorderRef.current = recorder;
      chunksRef.current = [];
      recorder.ondataavailable = (event) => {
        if (event.data.size) chunksRef.current.push(event.data);
      };
      recorder.onerror = () => {
        setError('The browser could not export this video clip.');
        setBusy(false);
      };
      recorder.onstop = () => {
        stream.getTracks().forEach((track) => track.stop());
        const blob = new Blob(chunksRef.current, { type: recorder.mimeType || 'video/webm' });
        if (!blob.size) setError('The selected clip was empty.');
        else setDownloadUrl(URL.createObjectURL(blob));
        setBusy(false);
      };
      video.pause();
      await new Promise<void>((resolve) => {
        video.addEventListener('seeked', () => resolve(), { once: true });
        video.currentTime = start;
        if (Math.abs(video.currentTime - start) < 0.01) resolve();
      });
      recorder.start();
      await video.play();
      const stopAtEnd = () => {
        if (video.currentTime >= end && recorder.state === 'recording') {
          video.pause();
          recorder.stop();
          video.removeEventListener('timeupdate', stopAtEnd);
        }
      };
      video.addEventListener('timeupdate', stopAtEnd);
    } catch (reason) {
      recorderRef.current?.stream.getTracks().forEach((track) => track.stop());
      setBusy(false);
      setError(reason instanceof Error ? reason.message : 'The video clip could not be exported.');
    }
  };

  const filter = `brightness(${brightness}%) contrast(${contrast}%) saturate(${saturation}%)`;
  const clipSupported = typeof MediaRecorder !== 'undefined' && Boolean(videoRef.current?.captureStream);

  return (
    <div className="fixed inset-0 z-[60] flex items-center justify-center bg-black/75 p-3 backdrop-blur-sm sm:p-6">
      <section className="flex max-h-[92vh] w-full max-w-5xl flex-col overflow-hidden rounded-2xl border border-border-strong bg-bg-surface shadow-2xl">
        <header className="flex items-center justify-between border-b border-border-subtle px-5 py-4">
          <div className="flex items-center gap-3">
            <div className="rounded-xl border border-border bg-bg-elevated p-2 text-accent"><SlidersHorizontal size={17} /></div>
            <div>
              <h2 className="text-sm font-semibold text-text-primary">Media studio</h2>
              <p className="text-[11px] text-text-muted">Private, local editing · files stay on this device</p>
            </div>
          </div>
          <button onClick={onClose} aria-label="Close media studio" className="rounded-lg p-2 text-text-muted hover:bg-bg-hover hover:text-text-primary"><X size={16} /></button>
        </header>

        <div className="grid min-h-0 flex-1 overflow-y-auto md:grid-cols-[1fr_280px]">
          <div className="flex min-h-[300px] items-center justify-center bg-bg-deep p-4 sm:min-h-[420px]">
            {!asset ? (
              <button onClick={() => fileRef.current?.click()} className="flex w-full max-w-sm flex-col items-center rounded-2xl border border-dashed border-border-strong bg-bg-surface p-10 text-center transition-colors hover:border-accent/50">
                <Upload size={23} className="mb-3 text-accent" />
                <span className="text-sm font-medium text-text-primary">Open an image or video</span>
                <span className="mt-1 text-xs text-text-muted">JPG, PNG, WebP, MP4, WebM and more</span>
              </button>
            ) : asset.kind === 'image' ? (
              <img ref={imageRef} src={asset.url} alt={asset.file.name} className="max-h-[65vh] max-w-full object-contain" style={{ filter }} />
            ) : (
              <video
                ref={videoRef}
                src={asset.url}
                controls
                className="max-h-[65vh] max-w-full"
                onLoadedMetadata={(event) => {
                  const length = event.currentTarget.duration;
                  setDuration(length);
                  setEnd(length);
                }}
                onTimeUpdate={(event) => {
                  if (event.currentTarget.currentTime >= end && recorderRef.current?.state === 'recording') {
                    event.currentTarget.pause();
                    recorderRef.current.stop();
                  }
                }}
              />
            )}
            <input ref={fileRef} type="file" accept="image/*,video/*" className="hidden" onChange={(event) => { chooseFile(event.target.files?.[0]); event.target.value = ''; }} />
          </div>

          <aside className="space-y-5 border-t border-border-subtle p-4 md:border-l md:border-t-0">
            {asset ? (
              <>
                <div className="flex items-start gap-2">
                  {asset.kind === 'image' ? <Image size={14} className="mt-0.5 text-accent" /> : <Film size={14} className="mt-0.5 text-accent" />}
                  <div className="min-w-0">
                    <p className="truncate text-xs font-medium text-text-primary">{asset.file.name}</p>
                    <p className="text-[10px] text-text-muted">{(asset.file.size / 1024 / 1024).toFixed(1)} MB · {asset.kind}</p>
                  </div>
                </div>
                {asset.kind === 'image' ? (
                  <div className="space-y-4">
                    {([
                      ['Brightness', brightness, setBrightness],
                      ['Contrast', contrast, setContrast],
                      ['Saturation', saturation, setSaturation],
                    ] as const).map(([label, value, setValue]) => (
                      <label key={label} className="block text-xs text-text-secondary">
                        <span className="mb-1.5 flex justify-between"><span>{label}</span><span className="font-mono text-text-muted">{value}%</span></span>
                        <input type="range" min="0" max="200" value={value} onChange={(event) => setValue(Number(event.target.value))} className="w-full accent-slate-300" />
                      </label>
                    ))}
                    <button onClick={saveImage} className="flex w-full items-center justify-center gap-2 rounded-lg bg-accent px-3 py-2 text-xs font-semibold text-bg-deep hover:bg-accent-hover"><Download size={13} /> Export PNG</button>
                  </div>
                ) : (
                  <div className="space-y-4">
                    <label className="block text-xs text-text-secondary">
                      <span className="mb-1.5 flex justify-between"><span>Clip start</span><span className="font-mono text-text-muted">{start.toFixed(1)}s</span></span>
                      <input type="range" min="0" max={duration || 1} step="0.1" value={Math.min(start, duration || 0)} onChange={(event) => setStart(Number(event.target.value))} className="w-full accent-slate-300" />
                    </label>
                    <label className="block text-xs text-text-secondary">
                      <span className="mb-1.5 flex justify-between"><span>Clip end</span><span className="font-mono text-text-muted">{end.toFixed(1)}s</span></span>
                      <input type="range" min="0" max={duration || 1} step="0.1" value={Math.min(end, duration || 0)} onChange={(event) => setEnd(Number(event.target.value))} className="w-full accent-slate-300" />
                    </label>
                    <button onClick={() => void saveVideoClip()} disabled={busy || !clipSupported} className="flex w-full items-center justify-center gap-2 rounded-lg bg-accent px-3 py-2 text-xs font-semibold text-bg-deep hover:bg-accent-hover disabled:opacity-40"><Download size={13} /> {busy ? 'Recording clip…' : 'Export WebM clip'}</button>
                    {!clipSupported && <p className="text-[10px] text-text-muted">Clip export needs a browser with MediaRecorder and video capture support.</p>}
                  </div>
                )}
                <button onClick={() => { setAsset(null); setDownloadUrl(null); setError(''); }} className="w-full rounded-lg border border-border-subtle px-3 py-2 text-xs text-text-secondary hover:bg-bg-hover">Choose another file</button>
              </>
            ) : (
              <p className="text-xs leading-relaxed text-text-muted">Adjust image tone or select a video range and export a clip. Nothing is uploaded or sent to a model.</p>
            )}
            {downloadUrl && (
              <a href={downloadUrl} download={asset?.kind === 'image' ? 'edited-image.png' : 'video-clip.webm'} className="flex items-center justify-center gap-2 rounded-lg border border-accent/30 bg-accent-subtle px-3 py-2 text-xs font-medium text-accent">
                <Download size={13} /> Download edited file
              </a>
            )}
            {error && <p role="alert" className="rounded-lg border border-error/30 bg-error-subtle p-2 text-xs text-error">{error}</p>}
          </aside>
        </div>
      </section>
    </div>
  );
}
