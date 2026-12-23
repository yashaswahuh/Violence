import {
  AccentMath,
  type RGB,
  type StyleAccentSource,
  type StyleIntensity,
  type StyleMotion,
} from './violenceStyle';

export type PixelfallLayout = 'page' | 'player';

export interface PixelfallPalette {
  highlight: string;
  soft: string;
  vivid: string;
  deepGlow: string;
  floor: string;
}

export const PAUSED_ACTIVITY = 0.28;
export const PAUSED_SPEED_FACTOR = 0.24;

export const PAGE_STOPS: readonly [number, number, number, number, number] = [0.0, 0.14, 0.26, 0.39, 0.56];
export const PLAYER_STOPS: readonly [number, number, number, number, number] = [0.0, 0.11, 0.22, 0.33, 0.46];

export const NEUTRAL_PALETTE: PixelfallPalette = {
  highlight: '#ECEEF4',
  soft: '#C5CBD6',
  vivid: '#838C9E',
  deepGlow: '#39435E',
  floor: '#0C0E14',
};

const DEFAULT_DEEP_TARGET_HUE = 255;
const DEFAULT_DEEP_MAX_SHIFT = 72;
const WARM_HIGHLIGHT_HUE = 285;
const HIGHLIGHT_MAX_SHIFT = 28;
const SECOND_HUE_DISTANCE = 25;

const PAGE_HIGHLIGHT_CEILING = 0.275;
const PAGE_SOFT_CEILING = 0.215;
const PAGE_VIVID_CEILING = 0.175;
const PAGE_DEEP_CEILING = 0.12;
const PAGE_FLOOR_CEILING = 0.016;

const PLAYER_HIGHLIGHT_CEILING = 0.275;
const PLAYER_SOFT_CEILING = 0.215;
const PLAYER_VIVID_CEILING = 0.175;
const PLAYER_DEEP_CEILING = 0.125;
const PLAYER_FLOOR_CEILING = 0.015;

function clamp(v: number, lo: number, hi: number): number {
  return Math.max(lo, Math.min(hi, v));
}

function mixRgb(a: RGB, b: RGB, t: number): RGB {
  return [
    Math.round(clamp(a[0] + (b[0] - a[0]) * t + 0.5, 0, 255)),
    Math.round(clamp(a[1] + (b[1] - a[1]) * t + 0.5, 0, 255)),
    Math.round(clamp(a[2] + (b[2] - a[2]) * t + 0.5, 0, 255)),
  ];
}

function linearChannel(channel: number): number {
  const c = channel / 255;
  return c <= 0.04045 ? c / 12.92 : Math.pow((c + 0.055) / 1.055, 2.4);
}

function encodeChannel(linear: number, rounding: number): number {
  const c = clamp(linear, 0, 1);
  const e = c <= 0.0031308 ? c * 12.92 : 1.055 * Math.pow(c, 1 / 2.4) - 0.055;
  return Math.max(0, Math.min(255, Math.trunc(e * 255 + rounding)));
}

/** Soft-knee luminance toning in linear RGB with saturation preservation, matching Pixelfall.kt. */
function dimmed(hex: string, vividHex: string, ceiling: number, pullStrength = 0.7): string {
  const colour = AccentMath.hexToRgb(hex);
  const vivid = AccentMath.hexToRgb(vividHex);
  const need = clamp(ceiling / Math.max(AccentMath.relativeLuminance(colour), 1e-6), 0, 1);
  const pulled = mixRgb(colour, vivid, (1 - need) * pullStrength);
  const lum = AccentMath.relativeLuminance(pulled);
  const knee = ceiling * 0.62;
  if (lum <= knee) return AccentMath.rgbToHex(pulled);
  const target = knee + (ceiling - knee) * (1 - Math.exp(-(lum - knee) / (ceiling - knee)));
  const k = target / lum;
  let r = linearChannel(pulled[0]) * k;
  let g = linearChannel(pulled[1]) * k;
  let b = linearChannel(pulled[2]) * k;
  const grey = 0.2126 * r + 0.7152 * g + 0.0722 * b;
  const boost = 1 + 0.3 * clamp(1 - k, 0, 1);
  r = clamp(grey + (r - grey) * boost, 0, 1);
  g = clamp(grey + (g - grey) * boost, 0, 1);
  b = clamp(grey + (b - grey) * boost, 0, 1);
  const after = 0.2126 * r + 0.7152 * g + 0.0722 * b;
  if (after > ceiling) {
    const s = ceiling / after;
    r *= s;
    g *= s;
    b *= s;
  }
  return AccentMath.rgbToHex([encodeChannel(r, 0.25), encodeChannel(g, 0.25), encodeChannel(b, 0.25)]);
}

/** Lift muted/dull-ish OKLCH chroma before building stops so dusty swatches remain vivid without hue drift. */
function liftChromaForStop(rgb: RGB, targetL: number, minC: number, maxC: number): RGB {
  const ok = AccentMath.toOklch(rgb);
  const c = ok.c >= minC ? Math.min(ok.c, maxC) : ok.c + (minC - ok.c) * AccentMath.MUTED_CHROMA_LIFT;
  return AccentMath.fromOklch(targetL, c, ok.h);
}

export const PixelfallPalettes = {
  NEUTRAL: NEUTRAL_PALETTE,

  from(vividHex: string, others: string[] = []): PixelfallPalette {
    const vRgb = AccentMath.hexToRgb(vividHex);
    if (AccentMath.isDull(vRgb)) return NEUTRAL_PALETTE;
    const vClamped = AccentMath.clampAccent(vRgb);
    const vOk = AccentMath.toOklch(vClamped);
    const v = AccentMath.toHsl(vClamped);
    const second = others.find((hex) => {
      const rgb = AccentMath.hexToRgb(hex);
      if (AccentMath.isDull(rgb)) return false;
      const ok = AccentMath.toOklch(rgb);
      return ok.l >= 0.18 && ok.l <= 0.92 && AccentMath.hueDistance(ok.h, vOk.h) >= SECOND_HUE_DISTANCE;
    });
    const deepHue = second
      ? AccentMath.toHsl(AccentMath.clampAccent(AccentMath.hexToRgb(second))).h
      : AccentMath.leanHue(v.h, DEFAULT_DEEP_TARGET_HUE, DEFAULT_DEEP_MAX_SHIFT);
    const highlightHue = AccentMath.leanHue(v.h, WARM_HIGHLIGHT_HUE, HIGHLIGHT_MAX_SHIFT);
    const softHue = AccentMath.leanHue(v.h, 350, 12);

    return {
      highlight: AccentMath.rgbToHex(AccentMath.fromHsl(highlightHue, 0.78, 0.92)),
      soft: AccentMath.rgbToHex(AccentMath.fromHsl(softHue, 0.9, 0.84)),
      vivid: AccentMath.rgbToHex(vClamped),
      deepGlow: AccentMath.rgbToHex(AccentMath.fromHsl(deepHue, 0.78, 0.43)),
      floor: AccentMath.rgbToHex(AccentMath.fromHsl(deepHue, 0.48, 0.07)),
    };
  },

  fromTrueArtwork(vividHex: string, others: string[] = []): PixelfallPalette {
    const all = [vividHex, ...others].filter((hex) => !AccentMath.isDull(AccentMath.hexToRgb(hex)));
    if (all.length === 0) return NEUTRAL_PALETTE;

    const primaryRgb = AccentMath.clampAccent(AccentMath.hexToRgb(all[0]!));
    const pOk = AccentMath.toOklch(primaryRgb);
    const pHsl = AccentMath.toHsl(primaryRgb);

    const distinct: { hex: string; rgb: RGB; ok: ReturnType<typeof AccentMath.toOklch> }[] = [];
    for (const c of all.slice(1)) {
      const rgb = AccentMath.hexToRgb(c);
      const ok = AccentMath.toOklch(rgb);
      const overlaps = distinct.some(
        (existing) => AccentMath.hueDistance(ok.h, existing.ok.h) < 18 && Math.abs(ok.l - existing.ok.l) < 0.14,
      );
      if (!overlaps) distinct.push({ hex: c, rgb, ok });
    }

    const deepSwatch = distinct
      .filter((c) => AccentMath.hueDistance(c.ok.h, pOk.h) >= 22)
      .sort((a, b) => a.ok.l - b.ok.l)[0];
    const deepRgb = deepSwatch ? liftChromaForStop(deepSwatch.rgb, 0.52, 0.11, 0.21) : null;
    const deepHsl = deepRgb ? AccentMath.toHsl(deepRgb) : null;
    const deepHue = deepHsl?.h ?? ((pHsl.h - 22 + 360) % 360);
    const deepSat = deepHsl?.s ?? pHsl.s;

    const remaining = distinct.filter(
      (c) => c !== deepSwatch && AccentMath.hueDistance(c.ok.h, pOk.h) >= 18,
    );
    const softSwatch = remaining[0];
    const softRgb = softSwatch ? liftChromaForStop(softSwatch.rgb, 0.80, 0.10, 0.20) : null;
    const softHsl = softRgb ? AccentMath.toHsl(softRgb) : null;
    const softHue = softHsl?.h ?? ((pHsl.h + 10) % 360);
    const softSat = softHsl?.s ?? pHsl.s;

    const highlightPool =
      remaining.length > 1
        ? remaining.slice(1)
        : distinct.filter((c) => c !== deepSwatch && c !== softSwatch);
    const highlightSwatch = highlightPool.sort((a, b) => b.ok.l - a.ok.l)[0];
    const highlightHsl = highlightSwatch ? AccentMath.toHsl(highlightSwatch.rgb) : null;
    const highlightHue = highlightHsl?.h ?? ((softHue + 12) % 360);
    const highlightSat = highlightHsl?.s ?? pHsl.s * 0.85;

    return {
      highlight: AccentMath.rgbToHex(AccentMath.fromHsl(highlightHue, clamp(highlightSat, 0.45, 0.85), 0.91)),
      soft: AccentMath.rgbToHex(AccentMath.fromHsl(softHue, clamp(softSat, 0.55, 0.92), 0.82)),
      vivid: AccentMath.rgbToHex(primaryRgb),
      deepGlow: AccentMath.rgbToHex(AccentMath.fromHsl(deepHue, clamp(deepSat, 0.58, 0.9), 0.42)),
      floor: AccentMath.rgbToHex(AccentMath.fromHsl(deepHue, clamp(deepSat, 0.32, 0.55), 0.065)),
    };
  },

  resolve(
    source: StyleAccentSource,
    song: PixelfallPalette | null,
    customHex: string,
    trueColors = true,
  ): PixelfallPalette {
    const build = (hex: string) => (trueColors ? PixelfallPalettes.fromTrueArtwork(hex) : PixelfallPalettes.from(hex));
    if (source === 'FROM_SONG') {
      return song ?? build(customHex || '#3F7BFF');
    }
    return build(customHex || '#3F7BFF');
  },
};

export const PixelfallColors = {
  tone(palette: PixelfallPalette, layout: PixelfallLayout): PixelfallPalette {
    const isPlayer = layout === 'player';
    const top =
      AccentMath.chroma(AccentMath.hexToRgb(palette.highlight)) < 0.1
        ? AccentMath.rgbToHex(
            mixRgb(AccentMath.hexToRgb(palette.highlight), AccentMath.hexToRgb(palette.vivid), 0.45),
          )
        : palette.highlight;

    return {
      highlight: dimmed(top, top, isPlayer ? PLAYER_HIGHLIGHT_CEILING : PAGE_HIGHLIGHT_CEILING, 0.25),
      soft: dimmed(palette.soft, palette.vivid, isPlayer ? PLAYER_SOFT_CEILING : PAGE_SOFT_CEILING, 0.45),
      vivid: dimmed(palette.vivid, palette.vivid, isPlayer ? PLAYER_VIVID_CEILING : PAGE_VIVID_CEILING),
      deepGlow: dimmed(palette.deepGlow, palette.deepGlow, isPlayer ? PLAYER_DEEP_CEILING : PAGE_DEEP_CEILING),
      floor: dimmed(palette.floor, palette.deepGlow, isPlayer ? PLAYER_FLOOR_CEILING : PAGE_FLOOR_CEILING),
    };
  },

  stops(layout: PixelfallLayout) {
    return layout === 'player' ? PLAYER_STOPS : PAGE_STOPS;
  },

  motionSpeed(motion: StyleMotion): number {
    if (motion === 'OFF') return 0;
    return motion === 'SUBTLE' ? 0.8 : 1.65;
  },

  intensityScale(intensity: StyleIntensity): number {
    if (intensity === 'LOW') return 0.75;
    if (intensity === 'HIGH') return 1.25;
    return 1.0;
  },
};
