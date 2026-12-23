// @vitest-environment happy-dom
import { describe, expect, it, vi } from 'vitest';
import type { Track } from '@/data/music/types';
import { line } from '@/lyrics/model';
import { bestPartFromLyrics, parseSponsorBlock, resolveBestPart } from './bestPart';
import { useSingMode } from './singMode';
import {
  buildSmartPlaylist,
  SMART_DEEP_CUTS,
  SMART_FORGOTTEN,
  SMART_ON_REPEAT,
  type LocalPlayEntry,
} from './smartPlaylists';

function makeTrack(id: string, title = id): Track {
  return {
    videoId: id,
    title,
    artists: [{ name: 'Artist', id: null }],
    album: null,
    durationSec: 200,
    explicit: false,
    thumbnail: null,
    index: null,
    plays: null,
  };
}

describe('v0.9.9 web parity features', () => {
  it('parses SponsorBlock poi_highlight and music_offtopic and prioritizes highlight over lyrics', () => {
    const payload = [
      {
        videoID: 'abc12345678',
        segments: [
          { category: 'music_offtopic', segment: [0, 14.5] },
          { category: 'poi_highlight', segment: [62.2, 62.2] },
        ],
      },
    ];
    const sb = parseSponsorBlock(payload, 'abc12345678');
    expect(sb.highlightMs).toBe(62200);
    expect(sb.offTopicRanges).toEqual([[0, 14500]]);

    const lyrics = [
      line(15_000, 'Verse one line'),
      line(61_000, 'Chorus begins right here'),
      line(66_000, 'Chorus continues on'),
      line(71_000, 'Chorus third line'),
      line(110_000, 'Chorus begins right here'),
      line(115_000, 'Chorus continues on'),
    ];
    const resolved = resolveBestPart({ durationMs: 200_000, sponsorBlock: sb, lyrics });
    expect(resolved?.source).toBe('sponsorblock');
    expect(resolved?.startMs).toBe(61_000);
  });

  it('detects chorus from synced lyrics via [Chorus] marker or repeated stanza', () => {
    const tagged = [
      line(12_000, 'Intro verse line'),
      line(30_000, '[Chorus]'),
      line(32_000, 'Sing this chorus loud'),
      line(37_000, 'Second chorus line'),
      line(42_000, 'Third chorus line'),
      line(90_000, 'Outro'),
    ];
    const fromTag = bestPartFromLyrics(tagged, 180_000);
    expect(fromTag?.source).toBe('lyrics_chorus');
    expect(fromTag?.startMs).toBe(32_000);

    const repeated = [
      line(12_000, 'Verse opening words'),
      line(20_000, 'Another verse line here'),
      line(45_000, 'We dance under neon lights'),
      line(50_000, 'Spinning through the night'),
      line(55_000, 'Never gonna stop tonight'),
      line(95_000, 'Second verse words'),
      line(115_000, 'We dance under neon lights'),
      line(120_000, 'Spinning through the night'),
      line(125_000, 'Never gonna stop tonight'),
    ];
    const fromRepeat = bestPartFromLyrics(repeated, 200_000);
    expect(fromRepeat?.source).toBe('lyrics_chorus');
    expect(fromRepeat?.startMs).toBe(45_000);
  });

  it('keeps Sing Mode strictly opt-in off by default', () => {
    expect(useSingMode.getState().enabled).toBe(false);
    useSingMode.getState().toggle();
    expect(useSingMode.getState().enabled).toBe(true);
    useSingMode.getState().setVocalLevel(0.15);
    expect(useSingMode.getState().vocalLevel).toBe(0.15);
    useSingMode.getState().setEnabled(false);
    expect(useSingMode.getState().enabled).toBe(false);
  });

  it('builds On Repeat, Forgotten Favorites, and Deep Cuts from local play history', () => {
    const entries: LocalPlayEntry[] = [
      {
        track: makeTrack('t1', 'Recent Hit'),
        plays: 6,
        totalMs: 420_000,
        lastPlayedAt: 1000,
        monthKey: '2026-12',
        monthPlays: 6,
      },
      {
        track: makeTrack('t2', 'Old Favorite'),
        plays: 10,
        totalMs: 600_000,
        lastPlayedAt: 500,
        monthKey: '2026-10',
        monthPlays: 10,
      },
      {
        track: makeTrack('t3', 'Long Marathon'),
        plays: 2,
        totalMs: 1_500_000,
        lastPlayedAt: 900,
        monthKey: '2026-12',
        monthPlays: 2,
      },
    ];

    const onRepeat = buildSmartPlaylist(SMART_ON_REPEAT, entries, '2026-12');
    expect(onRepeat.tracks.map((t) => t.videoId)).toEqual(['t1', 't3']);

    const forgotten = buildSmartPlaylist(SMART_FORGOTTEN, entries, '2026-12');
    expect(forgotten.tracks.map((t) => t.videoId)).toEqual(['t2']);

    const deepCuts = buildSmartPlaylist(SMART_DEEP_CUTS, entries, '2026-12');
    expect(deepCuts.tracks.map((t) => t.videoId)).toEqual(['t3', 't2', 't1']);
  });

  it('migrates existing users to Pixelfall default once in violenceStyle store', async () => {
    const store = new Map<string, string>();
    store.set('bitchord:violence-style', JSON.stringify({ enabled: false, pixelfall: false, pixelfallTrueColors: false }));
    const mockStorage = {
      getItem: (k: string) => store.get(k) ?? null,
      setItem: (k: string, v: string) => store.set(k, v),
      removeItem: (k: string) => store.delete(k),
    };
    vi.stubGlobal('localStorage', mockStorage);
    vi.resetModules();
    try {
      const mod = await import('@/state/violenceStyle');
      expect(mod.useViolenceStyle.getState().style.pixelfall).toBe(true);
      expect(mod.useViolenceStyle.getState().style.pixelfallTrueColors).toBe(true);
      expect(store.get('bitchord:pixelfall-v099-migrated')).toBe('1');

      // User can subsequently disable Pixelfall and it stays disabled across reloads
      mod.useViolenceStyle.getState().setPixelfall(false);
      vi.resetModules();
      const mod2 = await import('@/state/violenceStyle');
      expect(mod2.useViolenceStyle.getState().style.pixelfall).toBe(false);
    } finally {
      vi.unstubAllGlobals();
      vi.resetModules();
    }
  });
});
