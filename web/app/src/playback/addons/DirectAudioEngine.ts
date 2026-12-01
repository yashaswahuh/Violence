import shaka from 'shaka-player/dist/shaka-player.compiled';
import type { Track } from '@/data/music/types';
import type { LoadedTrack } from '@/playback/youtube/engine';
import type { AddonConfig, AddonStream } from './types';

function inferTransport(stream: AddonStream, url: string): 'hls' | 'dash' | 'direct' {
  const stated = (stream.manifest || stream.mediaType || stream.format || '').toLowerCase();
  if (stated === 'hls' || stated === 'm3u8' || url.toLowerCase().includes('.m3u8')) return 'hls';
  if (stated === 'dash' || stated === 'mpd' || url.toLowerCase().includes('.mpd')) return 'dash';
  return 'direct';
}

function normalizeCodec(stream: AddonStream, url: string): string | null {
  const raw = (stream.codec || stream.fileCodec || stream.container || stream.format || '').toLowerCase();
  if (raw.includes('flac')) return 'FLAC';
  if (raw.includes('alac')) return 'ALAC';
  if (raw.includes('wav')) return 'WAV';
  if (raw.includes('aac') || raw.includes('mp4') || raw.includes('m4a')) return 'AAC';
  if (raw.includes('opus')) return 'Opus';
  if (raw.includes('mp3')) return 'MP3';
  const ext = url.split('?')[0]?.split('.').pop()?.toLowerCase();
  return ext ? ext.toUpperCase() : null;
}

export class DirectAudioEngine {
  readonly audio: HTMLAudioElement;
  private shakaPlayer: shaka.Player | null = null;
  private generation = 0;

  constructor(audio: HTMLAudioElement) {
    this.audio = audio;
  }

  async load(
    track: Track,
    addon: AddonConfig,
    stream: AddonStream,
    { startSec = 0, autoplay = true } = {},
  ): Promise<LoadedTrack> {
    const generation = ++this.generation;
    const url = stream.url!;
    await this.stop();
    if (generation !== this.generation) throw new Error('Superseded');

    const transport = inferTransport(stream, url);
    if (transport === 'hls' || transport === 'dash') {
      shaka.polyfill.installAll();
      const player = new shaka.Player();
      await player.attach(this.audio);
      this.shakaPlayer = player;
      await player.load(url, startSec);
    } else {
      this.audio.src = url;
      if (startSec > 0) this.audio.currentTime = startSec;
      this.audio.load();
    }

    if (autoplay) {
      await this.audio.play().catch((err: unknown) => {
        if (!(err instanceof DOMException && err.name === 'NotAllowedError')) throw err;
      });
    }

    const codec = normalizeCodec(stream, url);
    const kbps = stream.bitrate ? (stream.bitrate > 3000 ? Math.round(stream.bitrate / 1000) : Math.round(stream.bitrate)) : null;
    const sampleRateHz = stream.sampleRate ? (stream.sampleRate < 1000 ? Math.round(stream.sampleRate * 1000) : Math.round(stream.sampleRate)) : null;
    const bitDepthLabel = stream.bitDepth ? `${Math.round(stream.bitDepth)}-bit` : null;
    const formatSummary = [codec, bitDepthLabel, sampleRateHz ? `${+(sampleRateHz / 1000).toFixed(1)} kHz` : null, kbps ? `${kbps} kbps` : null]
      .filter(Boolean)
      .join(' · ');

    return {
      videoId: track.videoId,
      title: track.title,
      author: track.artists.map((a) => a.name).join(', '),
      durationSec: track.durationSec ?? (Number.isFinite(this.audio.duration) ? Math.round(this.audio.duration) : 0),
      thumbnails: track.thumbnail ? [{ url: track.thumbnail, width: 600, height: 600 }] : [],
      client: 'VISIONOS',
      format: `${formatSummary || 'Addon stream'} (${addon.label})`,
      stream: {
        codec: codec ? `${codec}${bitDepthLabel ? ` ${bitDepthLabel}` : ''}` : addon.label,
        itag: null,
        bitrateKbps: kbps,
        sampleRateHz,
        channels: 2,
        mode: 'direct',
      },
      loudnessDb: null,
    };
  }

  async stop(): Promise<void> {
    this.generation++;
    if (this.shakaPlayer) {
      await this.shakaPlayer.unload().catch(() => {});
      await this.shakaPlayer.destroy().catch(() => {});
      this.shakaPlayer = null;
    }
    if (this.audio.getAttribute('src')) {
      this.audio.pause();
      this.audio.removeAttribute('src');
      this.audio.load();
    }
  }
}
