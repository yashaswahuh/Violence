export const VIOLENCE_CLIENT_HEADER = 'X-Violence-Client';
export const VIOLENCE_PROOF_HEADER = 'X-Violence-App-Proof';
const DEFAULT_LOCK_SECRET = 'violence-addon-lock-v1-8f2a9c4d7e1b6a305d8e2c9f4b1a7d63';

const encoder = new TextEncoder();

function randomNonce(): string {
  const bytes = new Uint8Array(8);
  crypto.getRandomValues(bytes);
  return Array.from(bytes)
    .map((b) => b.toString(16).padStart(2, '0'))
    .join('');
}

export async function buildViolenceAuthHeaders(
  requestUrl: string,
  {
    method = 'GET',
    appVersion = '0.9.5',
    secret = DEFAULT_LOCK_SECRET,
    timestampSec = Math.floor(Date.now() / 1000),
    nonce = randomNonce(),
  }: {
    method?: string;
    appVersion?: string;
    secret?: string;
    timestampSec?: number;
    nonce?: string;
  } = {},
): Promise<Record<string, string>> {
  const parsed = new URL(requestUrl);
  const tsStr = String(timestampSec);
  const payload = `${method.toUpperCase()}\n${parsed.pathname}${parsed.search}\n${parsed.host.toLowerCase()}\n${tsStr}\n${nonce}`;
  const key = await crypto.subtle.importKey(
    'raw',
    encoder.encode(secret),
    { name: 'HMAC', hash: 'SHA-256' },
    false,
    ['sign'],
  );
  const sig = await crypto.subtle.sign('HMAC', key, encoder.encode(payload));
  const sigHex = Array.from(new Uint8Array(sig))
    .map((b) => b.toString(16).padStart(2, '0'))
    .join('');

  return {
    [VIOLENCE_CLIENT_HEADER]: `violence/web/${appVersion}`,
    [VIOLENCE_PROOF_HEADER]: `${tsStr}.${nonce}.${sigHex}`,
  };
}
