import { useMemo } from 'react';
import { create } from 'zustand';
import type { Track } from '@/data/music/types';
import { getAudio, onTrackEnded, usePlayer } from '@/state/player';

export const SMART_ON_REPEAT = 'smart:on_repeat';
export const SMART_FORGOTTEN = 'smart:forgotten';
export const SMART_DEEP_CUTS = 'smart:deep_cuts';

export type SmartPlaylistId = typeof SMART_ON_REPEAT | typeof SMART_FORGOTTEN | typeof SMART_DEEP_CUTS;

export interface LocalPlayEntry {
  track: Track;
  plays: number;
  totalMs: number;
  lastPlayedAt: number;
  monthKey: string;
  monthPlays: number;
}

export interface SmartPlaylist {
  id: SmartPlaylistId;
  title: string;
  subtitle: string;
  tracks: Track[];
}

const STORAGE_KEY = 'violence:play-history';
const MAX_ENTRIES = 500;
const LIMIT = 25;
const PLAY_COUNT_MIN_SEC = 5;
const SAMPLE_MS = 5_000;

export function isSmartPlaylistId(id: string): id is SmartPlaylistId {
  return id === SMART_ON_REPEAT || id === SMART_FORGOTTEN || id === SMART_DEEP_CUTS;
}

export function currentMonthKey(date: Date = new Date()): string {
  const y = date.getFullYear();
  const m = String(date.getMonth() + 1).padStart(2, '0');
  return `${y}-${m}`;
}

function loadHistory(): Record<string, LocalPlayEntry> {
  try {
    const raw = localStorage.getItem(STORAGE_KEY);
    if (!raw) return {};
    const parsed = JSON.parse(raw) as Record<string, LocalPlayEntry>;
    return parsed && typeof parsed === 'object' ? parsed : {};
  } catch {
    return {};
  }
}

function saveHistory(entries: Record<string, LocalPlayEntry>): void {
  try {
    const all = Object.values(entries);
    if (all.length > MAX_ENTRIES) {
      all.sort((a, b) => b.lastPlayedAt - a.lastPlayedAt || b.plays - a.plays);
      const trimmed: Record<string, LocalPlayEntry> = {};
      for (const item of all.slice(0, MAX_ENTRIES)) {
        trimmed[item.track.videoId] = item;
      }
      localStorage.setItem(STORAGE_KEY, JSON.stringify(trimmed));
      return;
    }
    localStorage.setItem(STORAGE_KEY, JSON.stringify(entries));
  } catch {
    // Storage quota or private browsing
  }
}

interface PlayHistoryStore {
  entries: Record<string, LocalPlayEntry>;
  recordPlay: (track: Track, deltaMs: number, countPlay: boolean, now?: Date) => void;
}

export const useLocalPlayHistory = create<PlayHistoryStore>()((set, get) => ({
  entries: loadHistory(),
  recordPlay(track, deltaMs, countPlay, now = new Date()) {
    if (!track.videoId) return;
    const month = currentMonthKey(now);
    const current = get().entries;
    const prev = current[track.videoId];
    const sameMonth = prev?.monthKey === month;
    const nextEntry: LocalPlayEntry = {
      track: {
        videoId: track.videoId,
        title: track.title || prev?.track.title || '',
        artists: track.artists.length ? track.artists : (prev?.track.artists ?? []),
        album: track.album ?? prev?.track.album ?? null,
        durationSec: track.durationSec ?? prev?.track.durationSec ?? null,
        explicit: track.explicit ?? prev?.track.explicit ?? false,
        thumbnail: track.thumbnail ?? prev?.track.thumbnail ?? null,
        index: null,
        plays: null,
      },
      plays: (prev?.plays ?? 0) + (countPlay ? 1 : 0),
      totalMs: (prev?.totalMs ?? 0) + Math.max(0, Math.round(deltaMs)),
      lastPlayedAt: now.getTime(),
      monthKey: month,
      monthPlays: (sameMonth ? (prev?.monthPlays ?? 0) : 0) + (countPlay ? 1 : 0),
    };
    const next = { ...current, [track.videoId]: nextEntry };
    saveHistory(next);
    set({ entries: next });
  },
}));

export function buildSmartPlaylist(
  id: SmartPlaylistId,
  entries: readonly LocalPlayEntry[],
  monthKey: string = currentMonthKey(),
): SmartPlaylist {
  switch (id) {
    case SMART_ON_REPEAT: {
      const thisMonth = entries
        .filter((e) => e.monthKey === monthKey && e.monthPlays > 0)
        .sort((a, b) => b.monthPlays - a.monthPlays || b.lastPlayedAt - a.lastPlayedAt);
      const source = thisMonth.length > 0
        ? thisMonth
        : [...entries].sort((a, b) => b.plays - a.plays || b.lastPlayedAt - a.lastPlayedAt);
      return {
        id,
        title: 'On Repeat',
        subtitle: 'Your top tracks this month',
        tracks: source.slice(0, LIMIT).map((e) => e.track),
      };
    }
    case SMART_FORGOTTEN: {
      const forgotten = entries
        .filter((e) => e.plays >= 3 && (e.monthKey !== monthKey || e.monthPlays === 0))
        .sort((a, b) => b.plays - a.plays || b.totalMs - a.totalMs);
      return {
        id,
        title: 'Forgotten Favorites',
        subtitle: 'Favorites you haven’t played lately',
        tracks: forgotten.slice(0, LIMIT).map((e) => e.track),
      };
    }
    case SMART_DEEP_CUTS: {
      const deep = [...entries].sort((a, b) => b.totalMs - a.totalMs || b.plays - a.plays);
      return {
        id,
        title: 'Deep Cuts',
        subtitle: 'Most listening time overall',
        tracks: deep.slice(0, LIMIT).map((e) => e.track),
      };
    }
  }
}

export function useSmartPlaylists(): SmartPlaylist[] {
  const entries = useLocalPlayHistory((s) => s.entries);
  return useMemo(() => {
    const list = Object.values(entries);
    const month = currentMonthKey();
    return [
      buildSmartPlaylist(SMART_ON_REPEAT, list, month),
      buildSmartPlaylist(SMART_FORGOTTEN, list, month),
      buildSmartPlaylist(SMART_DEEP_CUTS, list, month),
    ];
  }, [entries]);
}

function activeTrack(): Track | null {
  const { queue, index, nowPlaying } = usePlayer.getState();
  const entry = queue[index]?.track;
  if (entry && (!nowPlaying || entry.videoId === nowPlaying.videoId)) return entry;
  if (!nowPlaying) return null;
  return {
    videoId: nowPlaying.videoId,
    title: nowPlaying.title,
    artists: nowPlaying.artist ? [{ name: nowPlaying.artist, id: null }] : [],
    album: null,
    durationSec: nowPlaying.durationSec || null,
    explicit: false,
    thumbnail: nowPlaying.artworkUrl,
    index: null,
    plays: null,
  };
}

/** Records local listening stats (play counts & listening time) for Smart Playlists. */
export function startLocalPlayTracking(): () => void {
  let activeId: string | null = null;
  let counted = false;
  let heardSec = 0;
  let lastTickAt = 0;

  const flush = (forceCount = false) => {
    const track = activeTrack();
    const { status } = usePlayer.getState();
    const videoId = track?.videoId ?? null;
    if (videoId !== activeId) {
      activeId = videoId;
      counted = false;
      heardSec = 0;
      lastTickAt = performance.now();
    }
    if (!track || status !== 'playing') {
      lastTickAt = performance.now();
      return;
    }

    const now = performance.now();
    const audio = getAudio();
    const dtMs = Math.min(15_000, Math.max(0, now - lastTickAt));
    lastTickAt = now;
    heardSec += dtMs / 1000;

    const shouldCount = !counted && (forceCount || (audio ? audio.currentTime >= PLAY_COUNT_MIN_SEC : heardSec >= PLAY_COUNT_MIN_SEC));
    if (shouldCount) counted = true;
    if (dtMs > 250 || shouldCount) {
      useLocalPlayHistory.getState().recordPlay(track, dtMs, shouldCount);
    }
  };

  const offPlayer = usePlayer.subscribe((state, before) => {
    if (state.nowPlaying?.videoId !== before.nowPlaying?.videoId || state.status !== before.status) {
      flush();
    }
  });
  const offEnded = onTrackEnded(() => {
    const track = activeTrack();
    if (track && !counted) {
      counted = true;
      useLocalPlayHistory.getState().recordPlay(track, 0, true);
    }
    counted = false;
    heardSec = 0;
    lastTickAt = performance.now();
  });
  const timer = setInterval(() => flush(), SAMPLE_MS);

  return () => {
    offPlayer();
    offEnded();
    clearInterval(timer);
  };
}
