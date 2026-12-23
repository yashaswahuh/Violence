import { useEffect, useState } from 'react';
import { AccentMath, type RGB } from '@/styles/violenceStyle';
import { artworkAtPixels } from './artwork';

export interface ArtworkColor {
  /** The background colour behind the page ("joe colour", report §3). */
  background: string;
  /** Whether text on it should be light (a dark colour) or dark. */
  dark: boolean;
  /** The vibrant accent colour extracted from the artwork (hex #RRGGBB). */
  accentHex?: string;
  /** Up to 8 prominent distinct swatches extracted from the artwork (hex #RRGGBB). */
  swatchesHex?: string[];
}

const cache = new Map<string, ArtworkColor>();

const toHex = (c: number) => c.toString(16).padStart(2, '0');

/**
 * The artwork's colours, drawn from a copy on canvas.
 * Extracts both the classic background tint and the vibrant accent swatch
 * matching AndroidX Palette behaviour.
 */
async function measure(url: string): Promise<ArtworkColor> {
  const image = new Image();
  image.crossOrigin = 'anonymous';
  image.referrerPolicy = 'no-referrer';
  image.decoding = 'async';
  // 60px: a size YouTube's pages request, so the CDN has it cached (lib/artwork.ts).
  image.src = artworkAtPixels(url, 60);
  await image.decode();

  const canvas = document.createElement('canvas');
  canvas.width = canvas.height = 32;
  const context = canvas.getContext('2d', { willReadFrequently: true })!;
  context.drawImage(image, 0, 0, 32, 32);
  const { data } = context.getImageData(0, 0, 32, 32);

  let bgR = 0;
  let bgG = 0;
  let bgB = 0;
  const buckets = new Map<number, { r: number; g: number; b: number; count: number }>();

  for (let i = 0; i < data.length; i += 4) {
    const a = data[i + 3]!;
    if (a < 128) continue;
    const r = data[i]!;
    const g = data[i + 1]!;
    const b = data[i + 2]!;

    bgR += r;
    bgG += g;
    bgB += b;

    // 5-bit channel quantization (32x32x32 = 32768 colors)
    const key = ((r >> 3) << 10) | ((g >> 3) << 5) | (b >> 3);
    const existing = buckets.get(key);
    if (existing) {
      existing.r += r;
      existing.g += g;
      existing.b += b;
      existing.count++;
    } else {
      buckets.set(key, { r, g, b, count: 1 });
    }
  }

  const n = (data.length / 4) || 1;
  const avgR = bgR / n;
  const avgG = bgG / n;
  const avgB = bgB / n;

  // Apple darkens the colour behind its dark layout; keep text legible.
  const luminance = (0.2126 * avgR + 0.7152 * avgG + 0.0722 * avgB) / 255;
  const dark = luminance < 0.6;
  const k = dark ? Math.min(1, 0.55 / Math.max(luminance, 0.05)) * 0.6 : 1;
  const scale = (v: number) => Math.round(dark ? Math.min(v * k, 90) : v);
  const background = `rgb(${scale(avgR)}, ${scale(avgG)}, ${scale(avgB)})`;

  // Swatch candidate extraction
  const swatches: Array<{ r: number; g: number; b: number; count: number }> = [];
  for (const b of buckets.values()) {
    swatches.push({
      r: Math.round(b.r / b.count),
      g: Math.round(b.g / b.count),
      b: Math.round(b.b / b.count),
      count: b.count,
    });
  }

  const totalCount = swatches.reduce((sum, s) => sum + s.count, 0) || 1;

  // Filter swatches in perceptual OKLCH: reject shadows/near-black, near-white, dull/achromatic greys,
  // and trace artifacts. Purple/magenta requires >= 5% presence and real chroma so accidental
  // fringing or compression noise doesn't hijack the accent.
  const scoredCandidates = swatches
    .map((s) => {
      const rgb: RGB = [s.r, s.g, s.b];
      const ok = AccentMath.toOklch(rgb);
      const popRatio = s.count / totalCount;
      return { s, rgb, ok, popRatio };
    })
    .filter(({ rgb, ok, popRatio }) => {
      if (AccentMath.isDull(rgb)) return false;
      if (ok.l < 0.22 || ok.l > 0.94) return false;
      if (ok.c < 0.055) return false;

      const isPurpleOrMagenta = ok.h >= 290 && ok.h <= 345;
      if (isPurpleOrMagenta) {
        return popRatio >= 0.05 && ok.c >= 0.09;
      }
      return popRatio >= 0.015;
    })
    .map((entry) => ({
      ...entry,
      score: entry.ok.c * Math.pow(entry.popRatio, 0.65),
    }))
    .sort((a, b) => b.score - a.score);

  const dominant = swatches.length > 0
    ? swatches.reduce((max, s) => (s.count > max.count ? s : max), swatches[0]!)
    : undefined;

  const bestSwatch = scoredCandidates[0]?.s ?? dominant;

  const accentHex = bestSwatch
    ? `#${toHex(bestSwatch.r)}${toHex(bestSwatch.g)}${toHex(bestSwatch.b)}`
    : undefined;

  const pool = scoredCandidates.length > 0
    ? scoredCandidates.map((c) => c.s)
    : [...swatches].sort((a, b) => b.count - a.count);

  const distinctSwatches: RGB[] = [];
  for (const item of pool) {
    const rgb: RGB = [item.r, item.g, item.b];
    if (distinctSwatches.some((existing) => AccentMath.isNegligibleChange(existing, rgb))) continue;
    distinctSwatches.push(rgb);
    if (distinctSwatches.length >= 8) break;
  }

  const distinctHex = distinctSwatches.map(([r, g, b]) => `#${toHex(r)}${toHex(g)}${toHex(b)}`);
  const swatchesHex = accentHex
    ? [accentHex, ...distinctHex.filter((h) => h !== accentHex)].slice(0, 8)
    : distinctHex;

  return { background, dark, accentHex, swatchesHex };
}

export function useArtworkColor(url: string | null | undefined): ArtworkColor | null {
  const [state, setState] = useState<{ url: string | null | undefined; color: ArtworkColor | null }>({
    url,
    color: url ? cache.get(url) ?? null : null,
  });

  // Always evaluate color against the current url. If url changed and is not yet in state,
  // return the cached color if ready, or null while loading. Never return another url's color!
  const color = state.url === url ? state.color : (url ? cache.get(url) ?? null : null);

  useEffect(() => {
    if (!url) {
      setState({ url: null, color: null });
      return;
    }
    const known = cache.get(url);
    if (known) {
      setState({ url, color: known });
      return;
    }
    let live = true;
    measure(url)
      .then((measured) => {
        cache.set(url, measured);
        if (live) setState({ url, color: measured });
      })
      .catch(() => {
        // An unreadable or failed image clears the color rather than keeping a stale one
        if (live) setState({ url, color: null });
      });
    return () => {
      live = false;
    };
  }, [url]);

  return color;
}
