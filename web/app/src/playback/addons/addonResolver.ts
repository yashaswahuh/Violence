import { queries, ranked, type MatchCandidate, type MatchTarget } from '@/data/match/trackMatcher';
import type { MusicItem, Track } from '@/data/music/types';
import { resolveAddonStream, searchAddon } from './addonClient';
import { useAddonStore } from './addonStore';
import type { AddonConfig, AddonStream, AddonTrack, QualityTier } from './types';

const SRC_PREFIX = 'src:';
const SEPARATOR = '::';

export function toAddonTrackKey(addonId: string, trackId: string): string {
  return `${SRC_PREFIX}${addonId}${SEPARATOR}${trackId}`;
}

export function parseAddonTrackKey(videoId: string): { addonId: string; trackId: string } | null {
  if (!videoId.startsWith(SRC_PREFIX)) return null;
  const body = videoId.slice(SRC_PREFIX.length);
  const cut = body.indexOf(SEPARATOR);
  if (cut <= 0) return null;
  return {
    addonId: body.slice(0, cut),
    trackId: body.slice(cut + SEPARATOR.length),
  };
}

export function addonTrackToMusicItem(addon: AddonConfig, row: AddonTrack): MusicItem {
  const qBadge = [row.audioQuality, row.format?.toUpperCase()].filter(Boolean).join(' · ') || addon.label;
  return {
    kind: 'song',
    id: toAddonTrackKey(addon.id, row.id),
    title: row.title,
    subtitle: `${addon.label} · ${qBadge}`,
    artists: row.artist ? [{ name: row.artist, id: null }] : [],
    album: row.album ? { name: row.album, id: null } : null,
    thumbnail: row.artworkURL || row.albumArtworkURL || null,
    wide: false,
    durationSec: row.duration && row.duration > 0 ? Math.round(row.duration) : null,
    explicit: false,
  };
}

export async function searchAllAddons(query: string, limitPerAddon = 8): Promise<MusicItem[]> {
  const addons = useAddonStore.getState().addons.filter((a) => a.enabled);
  if (!addons.length || !query.trim()) return [];
  const results = await Promise.all(
    addons.map(async (addon) => {
      try {
        const rows = await searchAddon(addon, query, 'LOSSLESS');
        return rows.slice(0, limitPerAddon).map((r) => addonTrackToMusicItem(addon, r));
      } catch {
        return [];
      }
    }),
  );
  return results.flat();
}

export interface ResolvedAddonPlayback {
  addon: AddonConfig;
  trackId: string;
  stream: AddonStream;
}

function toCandidate(row: AddonTrack): MatchCandidate & { row: AddonTrack } {
  return {
    title: row.title,
    artist: row.artist ?? '',
    durationSec: row.duration && row.duration > 0 ? Math.round(row.duration) : null,
    album: row.album ?? null,
    row,
  };
}

export async function resolveAddonForTrack(
  track: Track,
  tier: QualityTier = 'LOSSLESS',
): Promise<ResolvedAddonPlayback | null> {
  const addons = useAddonStore.getState().addons.filter((a) => a.enabled);
  if (!addons.length) return null;

  const owned = parseAddonTrackKey(track.videoId);
  if (owned) {
    const addon = addons.find((a) => a.id === owned.addonId) ?? useAddonStore.getState().addons.find((a) => a.id === owned.addonId);
    if (!addon) return null;
    try {
      const stream = await resolveAddonStream(addon, owned.trackId, tier);
      return stream?.url ? { addon, trackId: owned.trackId, stream } : null;
    } catch {
      return null;
    }
  }

  const target: MatchTarget = {
    title: track.title,
    artist: track.artists.map((a) => a.name).join(', '),
    durationSec: track.durationSec,
    album: track.album?.name ?? null,
    isExplicit: track.explicit,
  };
  const searchQueries = queries(target);
  if (!searchQueries.length) return null;

  for (const addon of addons) {
    for (const q of searchQueries) {
      try {
        const rows = await searchAddon(addon, q, tier);
        const matches = ranked(rows.map(toCandidate), target);
        for (const match of matches.slice(0, 3)) {
          const stream = await resolveAddonStream(addon, match.row.id, tier).catch(() => null);
          if (stream?.url) {
            return { addon, trackId: match.row.id, stream };
          }
          if (match.row.streamURL) {
            return {
              addon,
              trackId: match.row.id,
              stream: { url: match.row.streamURL, format: match.row.format, manifest: 'none', encrypted: false },
            };
          }
        }
      } catch {
        // try next query / addon
      }
    }
  }

  return null;
}
