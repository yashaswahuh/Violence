import type { DetectedExtension } from '@bitchord/shared/bridge';
import { create } from 'zustand';
import type { Track } from '@/data/music/types';
import { extensionQueryKey } from '@/extension/useExtension';
import { queryClient } from '@/lib/queryClient';
import { usePlayer } from '@/state/player';
import { resolveBestPartForTrack } from './bestPart';
import type { DirectAudioEngine } from './addons/DirectAudioEngine';
import type { YouTubeEngine } from './youtube/engine';

const DEFAULT_PREVIEW_START_SEC = 35;
const PREVIEW_TOTAL_MS = 15_000;
const FADE_IN_MS = 1_500;
const FADE_OUT_MS = 2_000;
const TICK_MS = 100;

export interface BestPartPreviewState {
  videoId: string;
  title: string;
  artist: string;
  startSec: number;
  progress: number;
  loading: boolean;
  error: string | null;
}

interface BestPartPreviewStore {
  preview: BestPartPreviewState | null;
}

export const useBestPartPreview = create<BestPartPreviewStore>()(() => ({
  preview: null,
}));

let token = 0;
let timer: ReturnType<typeof setInterval> | null = null;
let previewAudio: HTMLAudioElement | null = null;
let ytEngine: YouTubeEngine | null = null;
let directEngine: DirectAudioEngine | null = null;

function extensionReady(): boolean {
  const detected = queryClient.getQueryData<DetectedExtension | null>(extensionQueryKey);
  return !!detected?.info.capabilities.includes('yt');
}

function cleanupEngines(): void {
  if (timer !== null) {
    clearInterval(timer);
    timer = null;
  }
  void ytEngine?.stop().catch(() => {});
  void directEngine?.stop().catch(() => {});
  if (previewAudio) {
    previewAudio.pause();
    previewAudio.removeAttribute('src');
    previewAudio.load();
  }
}

export function stopBestPartPreview(): void {
  token++;
  cleanupEngines();
  useBestPartPreview.setState({ preview: null });
}

let isPausingMain = false;

usePlayer.subscribe((state, prev) => {
  if (isPausingMain) return;
  if (
    useBestPartPreview.getState().preview &&
    (state.status === 'loading' || (state.status === 'playing' && prev.status !== 'playing'))
  ) {
    stopBestPartPreview();
  }
});

export async function toggleBestPartPreview(track: Track): Promise<void> {
  const current = useBestPartPreview.getState().preview;
  if (current?.videoId === track.videoId) {
    stopBestPartPreview();
    return;
  }

  const runToken = ++token;
  cleanupEngines();

  const artist = track.artists.map((a) => a.name).join(', ');
  const durationSec = track.durationSec ?? 0;
  const fallbackStartSec = durationSec > 0 ? Math.min(DEFAULT_PREVIEW_START_SEC, Math.max(0, durationSec * 0.25)) : DEFAULT_PREVIEW_START_SEC;

  useBestPartPreview.setState({
    preview: {
      videoId: track.videoId,
      title: track.title,
      artist,
      startSec: fallbackStartSec,
      progress: 0,
      loading: true,
      error: null,
    },
  });

  try {
    const [{ YouTubeEngine }, { DirectAudioEngine }, { resolveAddonForTrack, parseAddonTrackKey }] = await Promise.all([
      import('@/playback/youtube/engine'),
      import('@/playback/addons/DirectAudioEngine'),
      import('@/playback/addons/addonResolver'),
    ]);
    if (runToken !== token) return;

    const bestPartPromise = resolveBestPartForTrack(track.videoId, Math.round(durationSec * 1000)).catch(() => null);
    const addonPromise = resolveAddonForTrack(track, 'LOSSLESS').catch(() => null);
    const [bestPart, resolvedAddon] = await Promise.all([bestPartPromise, addonPromise]);
    if (runToken !== token) return;

    const startSec = bestPart ? bestPart.startMs / 1000 : fallbackStartSec;
    const isAddonOwned = parseAddonTrackKey(track.videoId) !== null;
    if (!resolvedAddon && !extensionReady()) {
      useBestPartPreview.setState({
        preview: {
          videoId: track.videoId,
          title: track.title,
          artist,
          startSec,
          progress: 0,
          loading: false,
          error: isAddonOwned ? 'No addon could stream this track.' : 'Needs the Violence extension to preview.',
        },
      });
      setTimeout(() => {
        if (runToken === token) stopBestPartPreview();
      }, 2_500);
      return;
    }

    if (!previewAudio) {
      previewAudio = new Audio();
      previewAudio.preload = 'auto';
      previewAudio.crossOrigin = 'anonymous';
    }
    ytEngine ??= new YouTubeEngine(previewAudio);
    directEngine ??= new DirectAudioEngine(previewAudio);

    // Pause main playback so the preview audition does not overlap.
    const mainPlayer = usePlayer.getState();
    if (mainPlayer.status === 'playing' || mainPlayer.status === 'buffering') {
      isPausingMain = true;
      try {
        mainPlayer.togglePlay();
      } finally {
        isPausingMain = false;
      }
    }

    previewAudio.volume = 0;
    if (resolvedAddon) {
      await ytEngine.stop().catch(() => {});
      await directEngine.load(track, resolvedAddon.addon, resolvedAddon.stream, { startSec, autoplay: true });
    } else {
      await directEngine.stop().catch(() => {});
      await ytEngine.load(track.videoId, { startSec, autoplay: true });
    }
    if (runToken !== token) return;

    const startedAt = performance.now();
    const baseVolume = usePlayer.getState().muted ? 0 : usePlayer.getState().volume;

    const step = () => {
      if (runToken !== token || !previewAudio) return;
      const elapsed = performance.now() - startedAt;
      if (elapsed >= PREVIEW_TOTAL_MS || previewAudio.ended) {
        stopBestPartPreview();
        return;
      }
      const fade =
        elapsed < FADE_IN_MS
          ? elapsed / FADE_IN_MS
          : elapsed >= PREVIEW_TOTAL_MS - FADE_OUT_MS
            ? (PREVIEW_TOTAL_MS - elapsed) / FADE_OUT_MS
            : 1;
      previewAudio.volume = Math.max(0, Math.min(1, fade * baseVolume));
      useBestPartPreview.setState({
        preview: {
          videoId: track.videoId,
          title: track.title,
          artist,
          startSec,
          progress: Math.max(0, Math.min(1, elapsed / PREVIEW_TOTAL_MS)),
          loading: false,
          error: null,
        },
      });
    };

    step();
    timer = setInterval(step, TICK_MS);
  } catch (err) {
    if (runToken !== token) return;
    useBestPartPreview.setState({
      preview: {
        videoId: track.videoId,
        title: track.title,
        artist,
        startSec: fallbackStartSec,
        progress: 0,
        loading: false,
        error: err instanceof Error ? err.message : 'Couldn’t load preview',
      },
    });
    setTimeout(() => {
      if (runToken === token) stopBestPartPreview();
    }, 2_500);
  }
}
