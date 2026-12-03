import type { AutoEqBand, AutoEqProfile } from './webAutoEq';

export interface RawAutoEqFilter {
  t: string;
  f: number;
  g: number;
  q: number;
}

export interface RawAutoEqEntry {
  m: string;
  s: string;
  c: string;
  p: number;
  f: RawAutoEqFilter[];
}

export interface BuiltInAutoEqProfile extends AutoEqProfile {
  category: string;
}

function mapRawFilterType(raw: string): BiquadFilterType {
  switch (raw.toUpperCase()) {
    case 'LSC':
    case 'LS':
      return 'lowshelf';
    case 'HSC':
    case 'HS':
      return 'highshelf';
    default:
      return 'peaking';
  }
}

export function rawEntryToProfile(raw: RawAutoEqEntry): BuiltInAutoEqProfile {
  const bands: AutoEqBand[] = (raw.f ?? []).map((b) => ({
    type: mapRawFilterType(b.t ?? 'PK'),
    frequencyHz: Math.max(10, Math.min(22_000, b.f)),
    gainDb: Math.max(-24, Math.min(24, b.g)),
    q: Math.max(0.1, Math.min(15, b.q || 0.707)),
  }));
  return {
    model: raw.m,
    source: raw.s,
    category: raw.c,
    preampDb: Math.max(-30, Math.min(12, raw.p ?? 0)),
    bands,
    rawText: '',
  };
}

let cachedPromise: Promise<BuiltInAutoEqProfile[]> | null = null;

async function fetchBuiltInDatabase(): Promise<BuiltInAutoEqProfile[]> {
  const base = import.meta.env.BASE_URL ?? '/';
  const url = `${base.endsWith('/') ? base : `${base}/`}autoeq_database.json.gz`;
  const res = await fetch(url);
  if (!res.ok || !res.body) throw new Error(`AutoEQ DB HTTP ${res.status}`);

  let text: string;
  if (typeof DecompressionStream !== 'undefined') {
    const decompressed = res.body.pipeThrough(new DecompressionStream('gzip'));
    text = await new Response(decompressed).text();
  } else {
    text = await res.text();
  }
  const rawList = JSON.parse(text) as RawAutoEqEntry[];
  return rawList.map(rawEntryToProfile);
}

export function loadBuiltInAutoEqDatabase(): Promise<BuiltInAutoEqProfile[]> {
  cachedPromise ??= fetchBuiltInDatabase().catch((err) => {
    cachedPromise = null;
    throw err;
  });
  return cachedPromise;
}

export function searchAutoEqList(
  list: BuiltInAutoEqProfile[],
  query: string,
  limit = 25,
): BuiltInAutoEqProfile[] {
  const tokens = query
    .trim()
    .toLowerCase()
    .split(/\s+/)
    .filter(Boolean);
  if (!tokens.length) return list.slice(0, limit);

  const exact: BuiltInAutoEqProfile[] = [];
  const partial: BuiltInAutoEqProfile[] = [];
  const fullQuery = tokens.join(' ');

  for (const item of list) {
    const haystack = `${item.model} ${item.source} ${item.category}`.toLowerCase();
    if (!tokens.every((tok) => haystack.includes(tok))) continue;
    if (item.model.toLowerCase().startsWith(fullQuery)) {
      exact.push(item);
    } else {
      partial.push(item);
    }
    if (exact.length >= limit) break;
  }

  return [...exact, ...partial].slice(0, limit);
}

export async function searchBuiltInAutoEq(query: string, limit = 25): Promise<BuiltInAutoEqProfile[]> {
  const list = await loadBuiltInAutoEqDatabase();
  return searchAutoEqList(list, query, limit);
}
