export type LoomColorMode = 'monochrome' | 'category';

const STORAGE_KEY = 'workhorse.loom.color-mode';

export function readLoomColorMode(): LoomColorMode {
  if (typeof window === 'undefined') return 'monochrome';
  try {
    return window.localStorage.getItem(STORAGE_KEY) === 'category' ? 'category' : 'monochrome';
  } catch {
    return 'monochrome';
  }
}

export function writeLoomColorMode(mode: LoomColorMode): void {
  if (typeof window === 'undefined') return;
  try {
    window.localStorage.setItem(STORAGE_KEY, mode);
  } catch {
    // Private browsing or a locked-down storage context: keep the in-memory preference.
  }
}
