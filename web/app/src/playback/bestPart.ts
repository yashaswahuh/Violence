import { useEffect, useMemo, useState } from 'react';
import { isGap, type LyricLine } from '@/lyrics/model';
import { useLyrics } from '@/lyrics/useLyrics';
import { usePlayer } from '@/state/player';

export type BestPartSource = 'sponsorblock' | 'heatmap' | 'lyrics_chorus' | 'energy';

export interface BestPart {
  startMs: number;
  endMs: number;
  peakFraction: number;
  source: BestPartSource;
}

export interface SponsorBlockSignals {
  highlightMs: number | null;
  offTopicRanges: [number, number][];
}

interface HeatMarker {
  startMs: number;
  durationMs: number;
  score: number;
}

const INTRO_GUARD_MS = 12_000;
const INTRO_FRACTION = 0.12;
const OUTRO_FRACTION = 0.90;
const MIN_PEAK_SCORE = 0.45;
const ONSET_THRESHOLD_RATIO = 0.62;
const MAX_LEAD_IN_MS = 12_000;
const MAX_SPAN_MS = 28_000;
const DEFAULT_SPAN_MS = 18_000;
const CHORUS_TAG_REGEX = /^\[?\s*(?:chorus|hook|refrain)\b.*\]?$/i;

function normalizeLyric(text: string): string {
  return text
    .toLowerCase()
    .replace(/[^\p{L}\p{N}\s]/gu, ' ')
    .replace(/\s+/g, ' ')
    .trim();
}

function snapToLyricLine(targetMs: number, lyrics: readonly LyricLine[], maxDeltaMs: number): number {
  if (!lyrics.length) return targetMs;
  let bestTime = targetMs;
  let bestPenalty = Infinity;
  for (const line of lyrics) {
    const absDelta = Math.abs(line.timeMs - targetMs);
    if (absDelta > maxDeltaMs) continue;
    const diff = line.timeMs - targetMs;
    const penalty = diff <= 0 ? absDelta : (diff * 3) / 2;
    if (penalty < bestPenalty) {
      bestPenalty = penalty;
      bestTime = line.timeMs;
    }
  }
  return bestTime;
}

export function parseSponsorBlock(payload: unknown, videoId: string): SponsorBlockSignals {
  if (!Array.isArray(payload)) return { highlightMs: null, offTopicRanges: [] };
  let highlightMs: number | null = null;
  const offTopicRanges: [number, number][] = [];

  for (const entry of payload) {
    if (!entry || typeof entry !== 'object') continue;
    const obj = entry as { videoID?: unknown; segments?: unknown };
    if (obj.videoID !== videoId || !Array.isArray(obj.segments)) continue;
    for (const segEl of obj.segments) {
      if (!segEl || typeof segEl !== 'object') continue;
      const seg = segEl as { category?: unknown; segment?: unknown };
      const category = typeof seg.category === 'string' ? seg.category : null;
      if (!category || !Array.isArray(seg.segment) || seg.segment.length < 2) continue;
      const startSec = Number(seg.segment[0]);
      const endSec = Number(seg.segment[1]);
      if (!Number.isFinite(startSec) || !Number.isFinite(endSec)) continue;
      const startMs = Math.max(0, Math.trunc(startSec * 1000));
      const endMs = Math.max(startMs, Math.trunc(endSec * 1000));
      if (category === 'poi_highlight' && highlightMs === null) {
        highlightMs = startMs;
      } else if (category === 'music_offtopic' && endMs > startMs) {
        offTopicRanges.push([startMs, endMs]);
      }
    }
  }

  return { highlightMs, offTopicRanges };
}

function collectMarkers(node: unknown, out: HeatMarker[]): void {
  if (Array.isArray(node)) {
    for (const item of node) collectMarkers(item, out);
    return;
  }
  if (!node || typeof node !== 'object') return;
  const obj = node as Record<string, unknown>;
  const renderer = (obj.heatMarkerRenderer && typeof obj.heatMarkerRenderer === 'object'
    ? obj.heatMarkerRenderer
    : obj) as Record<string, unknown>;

  const rawStart = renderer.timeRangeStartMillis ?? renderer.startMillis;
  const rawDur = renderer.markerDurationMillis ?? renderer.durationMillis;
  const rawScore = renderer.heatMarkerIntensityScoreNormalized ?? renderer.intensityScoreNormalized;
  const startMs = typeof rawStart === 'number' || typeof rawStart === 'string' ? Number(rawStart) : NaN;
  const durationMs = typeof rawDur === 'number' || typeof rawDur === 'string' ? Number(rawDur) : NaN;
  const score = typeof rawScore === 'number' || typeof rawScore === 'string' ? Number(rawScore) : NaN;

  if (Number.isFinite(startMs) && Number.isFinite(durationMs) && Number.isFinite(score) && durationMs > 0) {
    out.push({ startMs, durationMs, score });
    return;
  }

  for (const val of Object.values(obj)) {
    collectMarkers(val, out);
  }
}

export function parseHeatMarkers(
  root: unknown,
  durationMs: number,
  offTopicRanges: readonly [number, number][] = [],
  lyrics: readonly LyricLine[] = [],
  chorusHint: BestPart | null = null,
): BestPart | null {
  const raw: HeatMarker[] = [];
  collectMarkers(root, raw);
  if (raw.length < 4) return null;

  const markers = raw.sort((a, b) => a.startMs - b.startMs);
  const lastEnd = markers.reduce((m, x) => Math.max(m, x.startMs + x.durationMs), 0);
  const totalMs = durationMs > 0 ? durationMs : Math.max(lastEnd, 1);

  // 3-point Gaussian smoothing [0.25, 0.5, 0.25] removes single-bucket scrub noise.
  const smoothed = markers.map((_, i) => {
    const prev = markers[Math.max(0, i - 1)]!.score;
    const cur = markers[i]!.score;
    const next = markers[Math.min(markers.length - 1, i + 1)]!.score;
    return prev * 0.25 + cur * 0.5 + next * 0.25;
  });

  const introEnd = Math.min(INTRO_GUARD_MS, Math.trunc(totalMs * INTRO_FRACTION));
  const outroStart = Math.trunc(totalMs * OUTRO_FRACTION);

  let bestIdx = -1;
  let bestCombined = -1;
  for (let i = 0; i < markers.length; i++) {
    const m = markers[i]!;
    if (m.startMs < introEnd || m.startMs > outroStart) continue;
    if (offTopicRanges.some(([lo, hi]) => m.startMs >= lo && m.startMs <= hi)) continue;
    const s = smoothed[i]!;
    if (s < MIN_PEAK_SCORE) continue;

    const lo = Math.max(0, i - 5);
    const hi = Math.min(markers.length - 1, i + 5);
    let localMin = s;
    for (let k = lo; k <= hi; k++) {
      if (smoothed[k]! < localMin) localMin = smoothed[k]!;
    }
    const prominence = Math.max(0, s - localMin);
    const chorusBonus =
      chorusHint && m.startMs >= chorusHint.startMs - 5_000 && m.startMs <= chorusHint.endMs + 5_000 ? 0.2 : 0;
    const combined = s * 0.65 + prominence * 0.65 + chorusBonus;
    if (combined > bestCombined) {
      bestCombined = combined;
      bestIdx = i;
    }
  }
  if (bestIdx < 0) return null;

  const peakScore = smoothed[bestIdx]!;
  const onsetThreshold = peakScore * ONSET_THRESHOLD_RATIO;
  let left = bestIdx;
  while (left > 0 && smoothed[left - 1]! >= onsetThreshold) {
    const leadInMs = markers[bestIdx]!.startMs - markers[left - 1]!.startMs;
    if (leadInMs > MAX_LEAD_IN_MS) break;
    if (markers[left - 1]!.startMs < introEnd) break;
    left--;
  }

  let right = bestIdx;
  while (right + 1 < markers.length && smoothed[right + 1]! >= onsetThreshold) {
    const nextEnd = markers[right + 1]!.startMs + markers[right + 1]!.durationMs;
    if (nextEnd - markers[left]!.startMs > MAX_SPAN_MS) break;
    right++;
  }

  const rawStartMs = Math.max(0, markers[left]!.startMs);
  const snappedStartMs = snapToLyricLine(rawStartMs, lyrics, 4_500);
  const rawEndMs = markers[right]!.startMs + markers[right]!.durationMs;
  const endMs = Math.min(totalMs, Math.max(snappedStartMs + 1_000, Math.max(rawEndMs, snappedStartMs + 12_000)));
  const peakFraction = Math.min(0.95, Math.max(0.05, snappedStartMs / totalMs));
  return { startMs: snappedStartMs, endMs, peakFraction, source: 'heatmap' };
}

/**
 * Detects the main chorus from synced lyrics using either explicit `[Chorus]`/`[Hook]` markers
 * or repeated multi-line stanza self-similarity.
 */
export function bestPartFromLyrics(lyrics: readonly LyricLine[], durationMs: number): BestPart | null {
  const singing = lyrics.filter((l) => !isGap(l) && l.timeMs > 0);
  if (singing.length < 6) return null;
  const totalMs = durationMs > 0 ? durationMs : singing[singing.length - 1]!.timeMs + 10_000;
  const introEnd = Math.min(INTRO_GUARD_MS, Math.trunc(totalMs * 0.1));
  const outroStart = Math.trunc(totalMs * 0.88);

  for (let i = 0; i < singing.length; i++) {
    const trimmed = singing[i]!.text.trim();
    if (CHORUS_TAG_REGEX.test(trimmed) && i + 1 < singing.length) {
      const target = singing[i + 1]!;
      if (target.timeMs >= introEnd && target.timeMs <= outroStart) {
        return {
          startMs: target.timeMs,
          endMs: Math.min(totalMs, target.timeMs + DEFAULT_SPAN_MS),
          peakFraction: Math.min(0.95, Math.max(0.05, target.timeMs / totalMs)),
          source: 'lyrics_chorus',
        };
      }
    }
  }

  const normalized = singing.map((l) => normalizeLyric(l.text));
  const counts = new Map<string, number>();
  for (const line of normalized) {
    if (line.length >= 4) counts.set(line, (counts.get(line) ?? 0) + 1);
  }
  if (![...counts.values()].some((c) => c >= 2)) return null;

  let bestStartIdx = -1;
  let bestScore = 0;
  const windowSize = 3;
  for (let i = 0; i <= singing.length - windowSize; i++) {
    const startMs = singing[i]!.timeMs;
    if (startMs < introEnd || startMs > outroStart) continue;
    if ((counts.get(normalized[i]!) ?? 0) < 2) continue;

    let repeatedLines = 0;
    let totalRepeats = 0;
    for (let k = 0; k < windowSize; k++) {
      const c = counts.get(normalized[i + k]!) ?? 0;
      if (c >= 2) {
        repeatedLines++;
        totalRepeats += c;
      }
    }
    if (repeatedLines < 2) continue;

    const frac = startMs / totalMs;
    const positionWeight = frac >= 0.18 && frac <= 0.55 ? 1.25 : frac < 0.18 ? 0.85 : 0.95;
    const score = (repeatedLines * 3 + totalRepeats) * positionWeight;
    if (score > bestScore) {
      bestScore = score;
      bestStartIdx = i;
    }
  }
  if (bestStartIdx < 0) return null;

  const startMs = singing[bestStartIdx]!.timeMs;
  const endIdx = Math.min(singing.length - 1, bestStartIdx + 5);
  const endMs = Math.min(totalMs, Math.max(singing[endIdx]!.timeMs, startMs + 14_000));
  return {
    startMs,
    endMs,
    peakFraction: Math.min(0.95, Math.max(0.05, startMs / totalMs)),
    source: 'lyrics_chorus',
  };
}

export function resolveBestPart({
  durationMs,
  sponsorBlock = null,
  heatmapRoot = null,
  lyrics = null,
}: {
  durationMs: number;
  sponsorBlock?: SponsorBlockSignals | null;
  heatmapRoot?: unknown;
  lyrics?: readonly LyricLine[] | null;
}): BestPart | null {
  const validLyrics = (lyrics ?? []).filter((l) => !isGap(l) && l.timeMs > 0);
  const offTopic = sponsorBlock?.offTopicRanges ?? [];

  if (sponsorBlock?.highlightMs !== null && sponsorBlock?.highlightMs !== undefined) {
    const rawMs = sponsorBlock.highlightMs;
    const totalMs = Math.max(durationMs, rawMs + DEFAULT_SPAN_MS);
    const snapped = snapToLyricLine(rawMs, validLyrics, 2_500);
    const endMs = Math.min(totalMs, snapped + DEFAULT_SPAN_MS);
    return {
      startMs: snapped,
      endMs,
      peakFraction: Math.min(0.95, Math.max(0.05, snapped / totalMs)),
      source: 'sponsorblock',
    };
  }

  const chorusCandidate = bestPartFromLyrics(validLyrics, durationMs);
  if (heatmapRoot) {
    const heat = parseHeatMarkers(heatmapRoot, durationMs, offTopic, validLyrics, chorusCandidate);
    if (heat) return heat;
  }

  return chorusCandidate;
}

// ---- Remote signals (SponsorBlock hash-prefix API) & LRU cache ----

interface RemoteSignals {
  sponsorBlock: SponsorBlockSignals | null;
  heatmapRoot: unknown;
}

const MAX_CACHE = 128;
const remoteCache = new Map<string, RemoteSignals>();
const inFlight = new Map<string, Promise<RemoteSignals>>();

async function sha256Prefix2Bytes(value: string): Promise<string> {
  const bytes = new Uint8Array(await crypto.subtle.digest('SHA-256', new TextEncoder().encode(value)));
  return Array.from(bytes.slice(0, 2))
    .map((b) => b.toString(16).padStart(2, '0'))
    .join('');
}

async function fetchSponsorBlock(videoId: string): Promise<SponsorBlockSignals | null> {
  try {
    const prefix = await sha256Prefix2Bytes(videoId);
    const url = `https://sponsor.ajay.app/api/skipSegments/${prefix}?categories=${encodeURIComponent('["poi_highlight","music_offtopic"]')}`;
    const response = await fetch(url, { signal: AbortSignal.timeout(4_000) });
    if (!response.ok) return null;
    const data = (await response.json()) as unknown;
    return parseSponsorBlock(data, videoId);
  } catch {
    return null;
  }
}

async function fetchRemoteSignals(videoId: string): Promise<RemoteSignals> {
  const cached = remoteCache.get(videoId);
  if (cached) {
    remoteCache.delete(videoId);
    remoteCache.set(videoId, cached);
    return cached;
  }
  const existing = inFlight.get(videoId);
  if (existing) return existing;

  const task = (async () => {
    const sponsorBlock = await fetchSponsorBlock(videoId);
    const signals: RemoteSignals = { sponsorBlock, heatmapRoot: null };
    remoteCache.set(videoId, signals);
    if (remoteCache.size > MAX_CACHE) {
      remoteCache.delete(remoteCache.keys().next().value!);
    }
    return signals;
  })().finally(() => {
    inFlight.delete(videoId);
  });

  inFlight.set(videoId, task);
  return task;
}

export async function resolveBestPartForTrack(
  videoId: string,
  durationMs: number,
  lyrics: readonly LyricLine[] | null = null,
): Promise<BestPart | null> {
  const isYouTube = !!videoId && !videoId.includes(':');
  const signals = isYouTube ? await fetchRemoteSignals(videoId) : null;
  return resolveBestPart({
    durationMs,
    sponsorBlock: signals?.sponsorBlock ?? null,
    heatmapRoot: signals?.heatmapRoot ?? null,
    lyrics,
  });
}

/**
 * Resolves the Best Part for the currently playing track (combining SponsorBlock
 * and live synced lyrics as they arrive) and provides a one-tap jump helper.
 */
export function useBestPart(): {
  bestPart: BestPart | null;
  startSec: number;
  endSec: number;
  startFrac: number;
  endFrac: number;
  jumpToBestPart: () => void;
} {
  const videoId = usePlayer((s) => s.nowPlaying?.videoId ?? null);
  const durationSec = usePlayer((s) => s.nowPlaying?.durationSec ?? 0);
  const lyrics = useLyrics();
  const lines = lyrics.data?.lines ?? null;
  const [signals, setSignals] = useState<{ videoId: string; remote: RemoteSignals } | null>(null);

  useEffect(() => {
    if (!videoId || videoId.includes(':')) {
      setSignals(null);
      return;
    }
    let live = true;
    void fetchRemoteSignals(videoId).then((remote) => {
      if (live) setSignals({ videoId, remote });
    });
    return () => {
      live = false;
    };
  }, [videoId]);

  const bestPart = useMemo(() => {
    if (!videoId || durationSec <= 0) return null;
    const durationMs = Math.round(durationSec * 1000);
    const remote = signals?.videoId === videoId ? signals.remote : null;
    return resolveBestPart({
      durationMs,
      sponsorBlock: remote?.sponsorBlock ?? null,
      heatmapRoot: remote?.heatmapRoot ?? null,
      lyrics: lines,
    });
  }, [videoId, durationSec, signals, lines]);

  const startSec = bestPart ? bestPart.startMs / 1000 : 0;
  const endSec = bestPart ? bestPart.endMs / 1000 : 0;
  const startFrac = bestPart && durationSec > 0 ? Math.min(0.98, Math.max(0, startSec / durationSec)) : 0;
  const endFrac = bestPart && durationSec > 0 ? Math.min(1, Math.max(startFrac, endSec / durationSec)) : 0;

  const jumpToBestPart = () => {
    if (!bestPart) return;
    usePlayer.getState().seek(bestPart.startMs / 1000);
  };

  return { bestPart, startSec, endSec, startFrac, endFrac, jumpToBestPart };
}
