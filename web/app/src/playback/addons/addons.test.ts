import { describe, expect, it } from 'vitest';
import { buildAddonParams } from './addonClient';
import { parseAddonTrackKey, toAddonTrackKey } from './addonResolver';
import { canonicalAddonUrl, isValidAddonUrl, normalizeAddonBase } from './addonStore';
import type { AddonConfig } from './types';

describe('web addon store & protocol helpers', () => {
  it('normalizes root and manifest URLs identically', () => {
    expect(normalizeAddonBase('https://vi.example.com/manifest.json')).toBe('https://vi.example.com');
    expect(normalizeAddonBase('https://vi.example.com/c/tok123/manifest.json')).toBe('https://vi.example.com/c/tok123');
    expect(canonicalAddonUrl('HTTPS://VI.EXAMPLE.COM/')).toBe('https://vi.example.com');
  });

  it('validates addon URL schemes', () => {
    expect(isValidAddonUrl('https://addon.example.com')).toBe(true);
    expect(isValidAddonUrl('http://localhost:8787')).toBe(true);
    expect(isValidAddonUrl('http://192.168.1.25:8787')).toBe(true);
    expect(isValidAddonUrl('http://public.example.com')).toBe(false);
    expect(isValidAddonUrl('javascript:alert(1)')).toBe(false);
  });

  it('merges manifest defaults and user settings into query params', () => {
    const addon: AddonConfig = {
      id: 'a1',
      baseUrl: 'https://addon.example.com',
      label: 'Vi-Addon',
      enabled: true,
      manifest: {
        id: 'vi',
        settings: [
          { key: 'sources', default: 'all' },
          { key: 'quality', default: 'high', options: [{ value: 'lossless' }, { value: 'high' }] },
        ],
      },
      userSettings: { sources: 'archive' },
    };
    const params = buildAddonParams(addon, 'LOSSLESS');
    expect(params.get('sources')).toBe('archive');
    expect(params.get('quality')).toBe('lossless');
  });

  it('round-trips source track keys', () => {
    const key = toAddonTrackKey('a1', 'ia:gd77/01.flac');
    expect(parseAddonTrackKey(key)).toEqual({ addonId: 'a1', trackId: 'ia:gd77/01.flac' });
    expect(parseAddonTrackKey('dQw4w9WgXcQ')).toBeNull();
  });
});
