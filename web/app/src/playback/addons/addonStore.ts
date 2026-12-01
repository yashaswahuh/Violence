import { create } from 'zustand';
import type { AddonConfig, AddonManifest } from './types';

const STORAGE_KEY = 'violence:addons';

export function normalizeAddonBase(raw: string): string {
  const trimmed = raw.trim().replace(/\/+$/, '');
  const lastSegment = trimmed.split('/').pop() ?? '';
  if (lastSegment.toLowerCase().endsWith('.json') && trimmed.includes('://')) {
    return trimmed.slice(0, trimmed.length - lastSegment.length).replace(/\/+$/, '');
  }
  return trimmed;
}

export function canonicalAddonUrl(raw: string): string {
  const base = normalizeAddonBase(raw);
  try {
    const u = new URL(base);
    const port =
      !u.port || (u.protocol === 'https:' && u.port === '443') || (u.protocol === 'http:' && u.port === '80')
        ? ''
        : `:${u.port}`;
    return `${u.protocol}//${u.hostname.toLowerCase()}${port}${u.pathname.replace(/\/+$/, '')}${u.search}`;
  } catch {
    return base;
  }
}

export function isValidAddonUrl(raw: string): boolean {
  try {
    const u = new URL(raw.trim());
    if (u.protocol === 'https:') return Boolean(u.hostname);
    if (u.protocol === 'http:') {
      const h = u.hostname.toLowerCase();
      return (
        h === 'localhost' ||
        h === '127.0.0.1' ||
        h.endsWith('.local') ||
        /^10\./.test(h) ||
        /^192\.168\./.test(h) ||
        /^172\.(1[6-9]|2\d|3[01])\./.test(h)
      );
    }
    return false;
  } catch {
    return false;
  }
}

function loadStored(): AddonConfig[] {
  try {
    const raw = localStorage.getItem(STORAGE_KEY);
    if (!raw) return [];
    const parsed = JSON.parse(raw);
    if (!Array.isArray(parsed)) return [];
    return parsed.filter(
      (x): x is AddonConfig =>
        x && typeof x.id === 'string' && typeof x.baseUrl === 'string' && typeof x.enabled === 'boolean',
    );
  } catch {
    return [];
  }
}

function persist(addons: AddonConfig[]): void {
  try {
    localStorage.setItem(STORAGE_KEY, JSON.stringify(addons));
  } catch {
    // Ignore private mode / quota errors
  }
}

interface AddonState {
  addons: AddonConfig[];
  addAddon: (input: { baseUrl: string; label?: string; manifest?: AddonManifest | null }) => AddonConfig;
  removeAddon: (id: string) => void;
  toggleAddon: (id: string, enabled?: boolean) => void;
  moveAddon: (id: string, delta: -1 | 1) => void;
  updateManifest: (id: string, manifest: AddonManifest) => void;
  updateSettings: (id: string, userSettings: Record<string, string>) => void;
  duplicateOf: (url: string, exceptId?: string) => AddonConfig | undefined;
}

export const useAddonStore = create<AddonState>((set, get) => ({
  addons: loadStored(),

  addAddon({ baseUrl, label, manifest = null }) {
    const normalized = normalizeAddonBase(baseUrl);
    const existing = get().duplicateOf(normalized);
    if (existing) {
      const updated = get().addons.map((a) =>
        a.id === existing.id
          ? {
              ...a,
              baseUrl: normalized,
              label: label?.trim() || manifest?.name || a.label,
              manifest: manifest ?? a.manifest,
              enabled: true,
            }
          : a,
      );
      persist(updated);
      set({ addons: updated });
      return updated.find((a) => a.id === existing.id)!;
    }

    let host = normalized;
    try {
      host = new URL(normalized).host;
    } catch {
      // keep normalized
    }
    const created: AddonConfig = {
      id: crypto.randomUUID(),
      baseUrl: normalized,
      label: label?.trim() || manifest?.name?.trim() || host,
      enabled: true,
      manifest,
      userSettings: {},
    };
    const next = [...get().addons, created];
    persist(next);
    set({ addons: next });
    return created;
  },

  removeAddon(id) {
    const next = get().addons.filter((a) => a.id !== id);
    persist(next);
    set({ addons: next });
  },

  toggleAddon(id, enabled) {
    const next = get().addons.map((a) => (a.id === id ? { ...a, enabled: enabled ?? !a.enabled } : a));
    persist(next);
    set({ addons: next });
  },

  moveAddon(id, delta) {
    const list = [...get().addons];
    const idx = list.findIndex((a) => a.id === id);
    const target = idx + delta;
    if (idx < 0 || target < 0 || target >= list.length) return;
    const [moved] = list.splice(idx, 1);
    list.splice(target, 0, moved!);
    persist(list);
    set({ addons: list });
  },

  updateManifest(id, manifest) {
    const next = get().addons.map((a) =>
      a.id === id ? { ...a, manifest, label: a.label || manifest.name || a.label } : a,
    );
    persist(next);
    set({ addons: next });
  },

  updateSettings(id, userSettings) {
    const next = get().addons.map((a) => (a.id === id ? { ...a, userSettings } : a));
    persist(next);
    set({ addons: next });
  },

  duplicateOf(url, exceptId) {
    const wanted = canonicalAddonUrl(url);
    return get().addons.find((a) => a.id !== exceptId && canonicalAddonUrl(a.baseUrl) === wanted);
  },
}));
