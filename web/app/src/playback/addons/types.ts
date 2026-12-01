export type QualityTier = 'LOSSLESS' | 'HIGH' | 'LOW';

export interface AddonSettingOption {
  value?: string | number | boolean;
  label?: string;
}

export interface AddonSetting {
  key: string;
  type?: string;
  label?: string;
  help?: string;
  default?: string | number | boolean;
  options?: AddonSettingOption[];
}

export interface AddonManifest {
  id: string;
  name?: string;
  version?: string;
  description?: string;
  resources?: string[];
  settings?: AddonSetting[];
  allowDownloads?: number | boolean;
  checkValidLossless?: number | boolean;
}

export interface AddonTrack {
  id: string;
  title: string;
  artist?: string;
  album?: string;
  duration?: number;
  artworkURL?: string;
  albumArtworkURL?: string;
  format?: string;
  audioQuality?: string;
  audioMode?: string;
  audioModes?: string[];
  atmos?: boolean;
  streamURL?: string;
}

export interface AddonStream {
  url?: string;
  format?: string;
  quality?: string;
  streamQuality?: string;
  audioQuality?: string;
  codec?: string;
  fileCodec?: string;
  container?: string;
  containerFormat?: string;
  manifest?: string;
  mediaType?: string;
  mimeType?: string;
  encrypted?: boolean | string;
  sampleRate?: number;
  bitDepth?: number;
  bitrate?: number;
  error?: string;
}

export interface AddonLyricsResponse {
  syncedLyrics?: string;
  plainLyrics?: string;
  source?: string;
}

export interface AddonAutoEqProfile {
  model: string;
  source?: string;
  category?: string;
  parametricText: string;
}

export interface AddonAutoEqResponse {
  profiles?: AddonAutoEqProfile[];
}

export interface AddonConfig {
  id: string;
  baseUrl: string;
  label: string;
  enabled: boolean;
  manifest: AddonManifest | null;
  userSettings: Record<string, string>;
}
