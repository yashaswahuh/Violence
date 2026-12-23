import { describe, expect, it } from 'vitest';
import { AccentMath } from './violenceStyle';
import { PixelfallColors, PixelfallPalettes } from './pixelfall';

describe('PixelfallPalettes', () => {
  it('falls back to NEUTRAL for dull or greyscale accents', () => {
    expect(PixelfallPalettes.from('#121212')).toEqual(PixelfallPalettes.NEUTRAL);
    expect(PixelfallPalettes.fromTrueArtwork('#808080')).toEqual(PixelfallPalettes.NEUTRAL);
  });

  it('builds diverse 5-stop palettes directly from multi-swatch artwork', () => {
    const p = PixelfallPalettes.fromTrueArtwork('#E04A9B', ['#1E40AF', '#F59E0B', '#2DD4BF']);
    expect(p.vivid).not.toBe(p.deepGlow);
    expect(p.soft).not.toBe(p.deepGlow);
    expect(p.highlight).not.toBe(p.floor);
  });

  it('tones page and player stops within dark luminance ceilings for legibility', () => {
    const raw = PixelfallPalettes.fromTrueArtwork('#FFFFFF', ['#F43F5E', '#38BDF8', '#A855F7']);
    for (const layout of ['page', 'player'] as const) {
      const toned = PixelfallColors.tone(raw, layout);
      expect(AccentMath.relativeLuminance(AccentMath.hexToRgb(toned.floor))).toBeLessThanOrEqual(0.02);
      expect(AccentMath.relativeLuminance(AccentMath.hexToRgb(toned.highlight))).toBeLessThanOrEqual(0.28);
      expect(AccentMath.contrastRatio([255, 255, 255], AccentMath.hexToRgb(toned.floor))).toBeGreaterThan(15);
    }
  });
});
