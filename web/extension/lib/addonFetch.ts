import type { HttpRequest, HttpResponse } from '@bitchord/shared/bridge';

export class AddonPermissionError extends Error {
  readonly code = 'permission';
}

function isAllowedAddonOrigin(origin: string): boolean {
  try {
    const u = new URL(origin);
    if (u.protocol === 'https:') return true;
    if (u.protocol === 'http:') {
      return u.hostname === 'localhost' || u.hostname === '127.0.0.1' || u.hostname.endsWith('.local');
    }
    return false;
  } catch {
    return false;
  }
}

function toBase64(bytes: Uint8Array): string {
  let binary = '';
  for (let i = 0; i < bytes.length; i += 0x8000) binary += String.fromCharCode(...bytes.subarray(i, i + 0x8000));
  return btoa(binary);
}

export async function grantedAddonOrigins(origins: string[]): Promise<string[]> {
  const valid = origins.filter(isAllowedAddonOrigin);
  const answers = await Promise.all(valid.map((o) => browser.permissions.contains({ origins: [`${o}/*`] })));
  return valid.filter((_, i) => answers[i]);
}

export async function requestAddonOrigins(origins: string[]): Promise<void> {
  const valid = origins.filter(isAllowedAddonOrigin);
  if (!valid.length) return;
  const url = browser.runtime.getURL(`/grant.html?origins=${encodeURIComponent(valid.join(','))}`);
  await browser.tabs.create({ url });
}

export async function addonFetch(request: HttpRequest): Promise<HttpResponse> {
  const url = new URL(request.url);
  if (!isAllowedAddonOrigin(url.origin)) {
    throw Object.assign(new Error(`addon.fetch refused origin ${url.origin}`), { code: 'forbidden' });
  }
  if (!(await browser.permissions.contains({ origins: [`${url.origin}/*`] }))) {
    throw new AddonPermissionError(`Violence needs permission to reach ${url.host}.`);
  }
  const response = await fetch(url, {
    method: request.method ?? 'GET',
    headers: request.headers ?? {},
    ...(request.body !== undefined && { body: request.body }),
    credentials: 'omit',
    signal: AbortSignal.timeout(25_000),
  });
  const headers: Record<string, string> = {};
  response.headers.forEach((value, key) => (headers[key] = value));
  const type = response.headers.get('content-type') ?? '';
  const textual = /json|text|javascript|xml|html/.test(type) || !type;
  return {
    status: response.status,
    headers,
    url: response.url,
    bodyEncoding: textual ? 'text' : 'base64',
    body: textual ? await response.text() : toBase64(new Uint8Array(await response.arrayBuffer())),
  };
}
