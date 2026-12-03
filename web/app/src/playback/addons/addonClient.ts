import { getBridge } from '@/extension/bridge';
import { buildViolenceAuthHeaders } from './addonAuth';
import { isValidAddonUrl, normalizeAddonBase } from './addonStore';
import type {
  AddonAutoEqResponse,
  AddonConfig,
  AddonLyricsResponse,
  AddonManifest,
  AddonStream,
  AddonTrack,
  QualityTier,
} from './types';

export class AddonPermissionNeededError extends Error {
  readonly origin: string;
  constructor(origin: string, message?: string) {
    super(message ?? `Allow Violence extension to reach ${new URL(origin).host}`);
    this.origin = origin;
  }
}

class HttpStatusError extends Error {
  readonly status: number;
  constructor(status: number) {
    super(`HTTP ${status}`);
    this.status = status;
  }
}

async function fetchJson<T>(url: string, timeoutMs = 15_000): Promise<T> {
  const authHeaders = await buildViolenceAuthHeaders(url);
  const headers = { Accept: 'application/json', ...authHeaders };

  // 1. Direct browser fetch (succeeds immediately for HLOK2U and CORS-enabled addons)
  try {
    const res = await fetch(url, {
      headers,
      signal: AbortSignal.timeout(timeoutMs),
    });
    if (!res.ok) throw new HttpStatusError(res.status);
    return (await res.json()) as T;
  } catch (directError) {
    // If the server already responded with an HTTP status (e.g. 401/403/404), do not
    // mask it with an extension fallback.
    if (directError instanceof HttpStatusError) throw directError;

    // 2. Fallback via browser extension for third-party addons without CORS
    const bridge = getBridge();
    if (!bridge) throw directError;
    try {
      const resp = await bridge.call('addon.fetch', {
        url,
        method: 'GET',
        headers,
      });
      if (resp.status < 200 || resp.status >= 300) {
        throw new HttpStatusError(resp.status);
      }
      return JSON.parse(resp.body) as T;
    } catch (bridgeErr) {
      const code = (bridgeErr as { code?: string }).code;
      if (code === 'permission') {
        throw new AddonPermissionNeededError(new URL(url).origin, (bridgeErr as Error).message);
      }
      const msg = bridgeErr instanceof Error ? bridgeErr.message : '';
      if (msg.includes('isn\'t available in this version')) {
        throw new Error(
          'Could not reach this addon directly (CORS or network error). If it does not enable CORS, update the Violence extension.',
        );
      }
      throw bridgeErr;
    }
  }
}

export async function requestAddonPermission(urlOrOrigin: string): Promise<boolean> {
  const bridge = getBridge();
  if (!bridge) return false;
  const origin = new URL(urlOrOrigin).origin;
  const { granted } = await bridge.call('addon.permissions', { origins: [origin] });
  if (granted.includes(origin)) return true;
  await bridge.call('addon.requestPermissions', { origins: [origin] });
  return false;
}

export async function identifyAddon(rawUrl: string): Promise<{ baseUrl: string; manifest: AddonManifest }> {
  const trimmed = rawUrl.trim();
  if (!isValidAddonUrl(trimmed)) {
    throw new Error('Enter a valid https:// addon URL (or http://localhost / LAN IP).');
  }
  const baseUrl = normalizeAddonBase(trimmed);
  const manifestUrl = `${baseUrl}/manifest.json`;

  try {
    const manifest = await fetchJson<AddonManifest>(manifestUrl);
    if (!manifest || !manifest.id) {
      throw new Error('That URL answered, but not with an addon manifest.');
    }
    const resources = manifest.resources ?? [];
    if (resources.length > 0 && !resources.some((r) => r.toLowerCase() === 'search')) {
      throw new Error(`This addon declares ${resources.join(', ')} — Violence needs search.`);
    }
    return { baseUrl, manifest };
  } catch (err) {
    if (err instanceof AddonPermissionNeededError) throw err;
    // Behavioural probe fallback: addon with no manifest.json whose /search answers
    try {
      const probe = await fetchJson<{ tracks?: AddonTrack[] }>(`${baseUrl}/search?q=music`);
      if (Array.isArray(probe.tracks)) {
        return {
          baseUrl,
          manifest: {
            id: baseUrl,
            name: new URL(baseUrl).host,
            resources: ['search', 'stream'],
          },
        };
      }
    } catch {
      // fall through to original error
    }
    throw err;
  }
}

export function buildAddonParams(addon: AddonConfig, tier: QualityTier): URLSearchParams {
  const params = new URLSearchParams();
  for (const s of addon.manifest?.settings ?? []) {
    if (s.key && s.default !== undefined && s.default !== null) {
      params.set(s.key, String(s.default));
    }
  }
  for (const [k, v] of Object.entries(addon.userSettings ?? {})) {
    if (k && v) params.set(k, v);
  }
  const qualitySetting = addon.manifest?.settings?.find((s) => s.key === 'quality');
  const opts = (qualitySetting?.options ?? [])
    .map((o) => (o.value !== undefined && o.value !== null ? String(o.value) : ''))
    .filter(Boolean);
  if (opts.length > 0) {
    const exact = opts.find((o) => o.toUpperCase() === tier);
    params.set('quality', exact ?? opts[0]!);
  } else {
    params.set('quality', tier);
  }
  return params;
}

export async function searchAddon(
  addon: AddonConfig,
  query: string,
  tier: QualityTier = 'LOSSLESS',
): Promise<AddonTrack[]> {
  const q = query.trim();
  if (!q) return [];
  const params = buildAddonParams(addon, tier);
  params.set('q', q);
  const res = await fetchJson<{ tracks?: AddonTrack[] }>(`${addon.baseUrl}/search?${params.toString()}`);
  return (res.tracks ?? []).filter((t) => Boolean(t.id && t.title));
}

export async function resolveAddonStream(
  addon: AddonConfig,
  trackId: string,
  tier: QualityTier = 'LOSSLESS',
): Promise<AddonStream | null> {
  const params = buildAddonParams(addon, tier);
  const encodedId = encodeURIComponent(trackId);
  const stream = await fetchJson<AddonStream>(`${addon.baseUrl}/stream/${encodedId}?${params.toString()}`);
  if (!stream.url) return null;
  if (stream.encrypted && String(stream.encrypted).toLowerCase() !== 'false' && String(stream.encrypted).toLowerCase() !== 'none') {
    return null;
  }
  return stream;
}

export async function fetchAddonLyrics(
  addon: AddonConfig,
  title: string,
  artist: string,
  album?: string | null,
  durationSec?: number,
): Promise<AddonLyricsResponse | null> {
  const resources = addon.manifest?.resources ?? [];
  if (!resources.some((r) => r.toLowerCase() === 'lyrics')) return null;
  const params = new URLSearchParams({ title, artist });
  if (album) params.set('album', album);
  if (durationSec && durationSec > 0) params.set('duration', String(Math.round(durationSec)));
  try {
    return await fetchJson<AddonLyricsResponse>(`${addon.baseUrl}/lyrics?${params.toString()}`, 5000);
  } catch {
    return null;
  }
}

export async function fetchAddonAutoEq(addon: AddonConfig, query = ''): Promise<AddonAutoEqResponse | null> {
  const resources = addon.manifest?.resources ?? [];
  if (!resources.some((r) => r.toLowerCase() === 'autoeq')) return null;
  try {
    return await fetchJson<AddonAutoEqResponse>(
      `${addon.baseUrl}/autoeq?q=${encodeURIComponent(query)}`,
      6000,
    );
  } catch {
    return null;
  }
}
