/**
 * Violence Style (Experimental) — Core Color Math, Tokens and Style State
 *
 * Direct TypeScript port of AccentMath.kt, AccentEngine.kt, and StyleModel.kt
 * from :shared to guarantee mathematical parity between Desktop and Web.
 */

export type StyleBackground = 'AURORA' | 'CORNER_GLOW' | 'HAZE' | 'OFF';
export type StyleMotion = 'OFF' | 'SUBTLE' | 'NORMAL';
export type StyleIntensity = 'LOW' | 'MEDIUM' | 'HIGH';
export type StyleAccentSource = 'FROM_SONG' | 'FROM_DEVICE' | 'CUSTOM';
export type StyleHeadingFont = 'BODONI_MODA' | 'CORMORANT_GARAMOND' | 'ANTON';

export interface StyleState {
  enabled: boolean;
  background: StyleBackground;
  motion: StyleMotion;
  intensity: StyleIntensity;
  accentSource: StyleAccentSource;
  customColor: string; // hex (e.g. #3F7BFF)
  headingFont: StyleHeadingFont;
  reduceTransparency: boolean;
  detailGlow: boolean;
  pixelfall: boolean;
  pixelfallTrueColors: boolean;
}

export const DEFAULT_STYLE_STATE: StyleState = {
  enabled: false,
  background: 'AURORA',
  motion: 'NORMAL',
  intensity: 'MEDIUM',
  accentSource: 'FROM_SONG',
  customColor: '#3F7BFF',
  headingFont: 'BODONI_MODA',
  reduceTransparency: false,
  detailGlow: true,
  pixelfall: true,
  pixelfallTrueColors: true,
};

export const ACCENT_PRESETS = [
  { id: 'BLUE', name: 'Blue', hex: '#3F7BFF' },
  { id: 'RED', name: 'Red', hex: '#E5384F' },
  { id: 'PINK', name: 'Pink', hex: '#E04A9B' },
  { id: 'GREEN', name: 'Green', hex: '#2FBF71' },
  { id: 'ORANGE', name: 'Orange', hex: '#F28C28' },
  { id: 'YELLOW', name: 'Yellow', hex: '#F2C230' },
  { id: 'CYAN', name: 'Cyan', hex: '#26C6DA' },
  { id: 'PURPLE', name: 'Purple', hex: '#8B5CF6' },
  { id: 'WHITE', name: 'White', hex: '#E8E8F0' },
] as const;

export const INTENSITY_PEAKS: Record<StyleIntensity, number> = {
  LOW: 0.38,
  MEDIUM: 0.62,
  HIGH: 0.85,
};

export type RGB = [number, number, number];

export interface HSL {
  h: number;
  s: number;
  l: number;
}

export interface Oklch {
  l: number;
  c: number;
  h: number;
}

export interface AccentTokens {
  accent: string;
  accentSoft: string;
  glowColor: string;
  onAccent: '#ffffff' | '#000000';
  textAccent: string;
  textAccentOnLight: string;
  neutral: boolean;
}

const DARK_BACKGROUND: RGB = [0, 0, 0];
const LIGHT_BACKGROUND: RGB = [244, 244, 248];
const WHITE: RGB = [255, 255, 255];
const BLACK: RGB = [0, 0, 0];

const MIN_OKLCH_CHROMA = 0.11;
const MAX_OKLCH_CHROMA = 0.23;
const MIN_OKLCH_LIGHTNESS = 0.58;
const MAX_OKLCH_LIGHTNESS = 0.78;

const MIN_SATURATION = 0.55;
const MAX_SATURATION = 0.90;
const MIN_LIGHTNESS = 0.45;
const MAX_LIGHTNESS = 0.65;
const GLOW_LIGHTNESS_FACTOR = 0.8;
const NEUTRAL_SATURATION = 0.08;
const NEUTRAL_CHROMA = 0.08;
const NEUTRAL_OKLCH_CHROMA = 0.03;
const DULL_OKLCH_CHROMA = 0.035;
const NEGLIGIBLE_DELTA_E = 0.025;
const MUTED_CHROMA_LIFT = 0.65;
const SMALL_TEXT_CONTRAST = 4.5;

function hueDistance(a: number, b: number): number {
  const d = Math.abs(a - b) % 360;
  return d > 180 ? 360 - d : d;
}

function leanHue(hue: number, target: number, limit: number): number {
  let d = (target - hue) % 360;
  if (d > 180) d -= 360;
  if (d < -180) d += 360;
  const clamped = Math.max(-limit, Math.min(limit, d));
  return (((hue + clamped) % 360) + 360) % 360;
}

function hexToRgb(hex: string): RGB {
  const clean = hex.replace('#', '').trim();
  if (clean.length === 3) {
    const c0 = clean.charAt(0);
    const c1 = clean.charAt(1);
    const c2 = clean.charAt(2);
    const r = parseInt(c0 + c0, 16);
    const g = parseInt(c1 + c1, 16);
    const b = parseInt(c2 + c2, 16);
    return [r, g, b];
  }
  const num = parseInt(clean.slice(0, 6), 16);
  if (Number.isNaN(num)) return [63, 123, 255];
  return [(num >> 16) & 0xff, (num >> 8) & 0xff, num & 0xff];
}

function rgbToHex([r, g, b]: RGB): string {
  const toHex = (c: number) => Math.max(0, Math.min(255, Math.round(c))).toString(16).padStart(2, '0');
  return `#${toHex(r)}${toHex(g)}${toHex(b)}`;
}

function relativeLuminance([r, g, b]: RGB): number {
  const channel = (v: number) => {
    const c = v / 255;
    return c <= 0.03928 ? c / 12.92 : Math.pow((c + 0.055) / 1.055, 2.4);
  };
  return 0.2126 * channel(r) + 0.7152 * channel(g) + 0.0722 * channel(b);
}

function contrastRatio(a: RGB, b: RGB): number {
  const la = relativeLuminance(a);
  const lb = relativeLuminance(b);
  return (Math.max(la, lb) + 0.05) / (Math.min(la, lb) + 0.05);
}

function chroma([r, g, b]: RGB): number {
  return (Math.max(r, g, b) - Math.min(r, g, b)) / 255;
}

function toHsl([r, g, b]: RGB): HSL {
  const rf = r / 255;
  const gf = g / 255;
  const bf = b / 255;
  const max = Math.max(rf, gf, bf);
  const min = Math.min(rf, gf, bf);
  const l = (max + min) / 2;
  const d = max - min;
  if (d === 0) return { h: 0, s: 0, l };

  const s = d / (1 - Math.abs(2 * l - 1));
  let h: number;
  if (max === rf) {
    h = 60 * (((gf - bf) / d) % 6);
  } else if (max === gf) {
    h = 60 * ((bf - rf) / d + 2);
  } else {
    h = 60 * ((rf - gf) / d + 4);
  }
  return { h: h < 0 ? h + 360 : h, s: Math.max(0, Math.min(1, s)), l };
}

function fromHsl(h: number, s: number, l: number): RGB {
  const hh = ((h % 360) + 360) % 360;
  const ss = Math.max(0, Math.min(1, s));
  const ll = Math.max(0, Math.min(1, l));
  const c = (1 - Math.abs(2 * ll - 1)) * ss;
  const x = c * (1 - Math.abs(((hh / 60) % 2) - 1));
  const m = ll - c / 2;

  let r1 = 0;
  let g1 = 0;
  let b1 = 0;
  if (hh < 60) {
    r1 = c; g1 = x; b1 = 0;
  } else if (hh < 120) {
    r1 = x; g1 = c; b1 = 0;
  } else if (hh < 180) {
    r1 = 0; g1 = c; b1 = x;
  } else if (hh < 240) {
    r1 = 0; g1 = x; b1 = c;
  } else if (hh < 300) {
    r1 = x; g1 = 0; b1 = c;
  } else {
    r1 = c; g1 = 0; b1 = x;
  }

  return [
    Math.max(0, Math.min(255, Math.round((r1 + m) * 255))),
    Math.max(0, Math.min(255, Math.round((g1 + m) * 255))),
    Math.max(0, Math.min(255, Math.round((b1 + m) * 255))),
  ];
}

function srgbToLinear(v: number): number {
  const c = v / 255;
  return c <= 0.04045 ? c / 12.92 : Math.pow((c + 0.055) / 1.055, 2.4);
}

function linearToSrgb(c: number): number {
  const v = c <= 0.0031308 ? 12.92 * c : 1.055 * Math.pow(Math.max(0, c), 1 / 2.4) - 0.055;
  return Math.max(0, Math.min(255, Math.round(v * 255)));
}

function cbrtSigned(x: number): number {
  return Math.sign(x) * Math.pow(Math.abs(x), 1 / 3);
}

function toOklch([r, g, b]: RGB): Oklch {
  const lr = srgbToLinear(r);
  const lg = srgbToLinear(g);
  const lb = srgbToLinear(b);
  const l = cbrtSigned(0.4122214708 * lr + 0.5363325363 * lg + 0.0514459929 * lb);
  const m = cbrtSigned(0.2119034982 * lr + 0.6806995451 * lg + 0.1073969566 * lb);
  const s = cbrtSigned(0.0883024619 * lr + 0.2817188376 * lg + 0.6299787005 * lb);
  const bigL = 0.2104542553 * l + 0.7936177850 * m - 0.0040720468 * s;
  const a = 1.9779984951 * l - 2.4285922050 * m + 0.4505937099 * s;
  const bb = 0.0259040371 * l + 0.7827717662 * m - 0.8086757660 * s;
  const c = Math.hypot(a, bb);
  const h = c < 1e-6 ? 0 : (((Math.atan2(bb, a) * 180) / Math.PI) % 360 + 360) % 360;
  return { l: bigL, c, h };
}

function oklchToLinearRgb(l: number, c: number, hDeg: number): [number, number, number] {
  const rad = (hDeg * Math.PI) / 180;
  const a = c * Math.cos(rad);
  const b = c * Math.sin(rad);
  const l_ = l + 0.3963377774 * a + 0.2158037573 * b;
  const m_ = l - 0.1055613458 * a - 0.0638541728 * b;
  const s_ = l - 0.0894841775 * a - 1.2914855480 * b;
  const ll = l_ * l_ * l_;
  const mm = m_ * m_ * m_;
  const ss = s_ * s_ * s_;
  return [
    +4.0767416621 * ll - 3.3077115913 * mm + 0.2309699292 * ss,
    -1.2684380046 * ll + 2.6097574011 * mm - 0.3413193965 * ss,
    -0.0041960863 * ll - 0.7034186147 * mm + 1.7076147010 * ss,
  ];
}

function inSrgbGamut(r: number, g: number, b: number): boolean {
  return r >= -0.0005 && r <= 1.0005 && g >= -0.0005 && g <= 1.0005 && b >= -0.0005 && b <= 1.0005;
}

/** Converts OKLCH to RGB, preserving exact perceptual hue and lightness via chroma gamut-mapping. */
function fromOklch(l: number, c: number, h: number): RGB {
  const ll = Math.max(0, Math.min(1, l));
  if (ll <= 0.0001) return [0, 0, 0];
  if (ll >= 0.9999) return [255, 255, 255];
  const hh = ((h % 360) + 360) % 360;
  const cc = Math.max(0, c);
  let rgb = oklchToLinearRgb(ll, cc, hh);
  if (!inSrgbGamut(rgb[0], rgb[1], rgb[2])) {
    let lo = 0;
    let hi = cc;
    for (let i = 0; i < 14; i++) {
      const mid = (lo + hi) * 0.5;
      const cand = oklchToLinearRgb(ll, mid, hh);
      if (inSrgbGamut(cand[0], cand[1], cand[2])) lo = mid;
      else hi = mid;
    }
    rgb = oklchToLinearRgb(ll, lo, hh);
  }
  return [
    linearToSrgb(Math.max(0, Math.min(1, rgb[0]))),
    linearToSrgb(Math.max(0, Math.min(1, rgb[1]))),
    linearToSrgb(Math.max(0, Math.min(1, rgb[2]))),
  ];
}

function deltaEOk(a: RGB, b: RGB): number {
  const x = toOklch(a);
  const y = toOklch(b);
  const ax = x.c * Math.cos((x.h * Math.PI) / 180);
  const bx = x.c * Math.sin((x.h * Math.PI) / 180);
  const ay = y.c * Math.cos((y.h * Math.PI) / 180);
  const by = y.c * Math.sin((y.h * Math.PI) / 180);
  const dl = x.l - y.l;
  return Math.hypot(dl, ax - ay, bx - by);
}

function isNeutral(rgb: RGB): boolean {
  return toOklch(rgb).c < NEUTRAL_OKLCH_CHROMA;
}

function isDull(rgb: RGB): boolean {
  const ok = toOklch(rgb);
  return ok.c < DULL_OKLCH_CHROMA || (ok.l < 0.14 && ok.c < 0.07) || ok.l > 0.97;
}

function clampAccent(rgb: RGB): RGB {
  if (isNeutral(rgb)) {
    const hsl = toHsl(rgb);
    return fromHsl(hsl.h, Math.min(hsl.s, NEUTRAL_SATURATION), Math.max(0.80, Math.min(0.95, hsl.l)));
  }
  const ok = toOklch(rgb);
  // Warm yellows/golds (~75..115 deg) naturally peak at higher lightness; lifting their floor
  // prevents them from turning muddy olive.
  const dWarm = hueDistance(ok.h, 95) / 28;
  const warmBell = Math.exp(-(dWarm * dWarm));
  const minL = MIN_OKLCH_LIGHTNESS + warmBell * 0.15;
  const maxL = MAX_OKLCH_LIGHTNESS + warmBell * 0.08;
  const targetL = Math.max(minL, Math.min(maxL, ok.l));
  const targetC =
    ok.c >= MIN_OKLCH_CHROMA
      ? Math.min(ok.c, MAX_OKLCH_CHROMA)
      : ok.c + (MIN_OKLCH_CHROMA - ok.c) * MUTED_CHROMA_LIFT;
  return fromOklch(targetL, targetC, ok.h);
}

function liftToContrast(rgb: RGB, background: RGB = DARK_BACKGROUND, minContrast = SMALL_TEXT_CONTRAST): RGB {
  if (contrastRatio(rgb, background) >= minContrast) return rgb;
  const ok = toOklch(rgb);
  let l = ok.l;
  while (l < 1) {
    l = Math.min(1, l + 0.02);
    const candidate = fromOklch(l, ok.c, ok.h);
    if (contrastRatio(candidate, background) >= minContrast) return candidate;
  }
  return WHITE;
}

function dropToContrast(rgb: RGB, background: RGB = LIGHT_BACKGROUND, minContrast = SMALL_TEXT_CONTRAST): RGB {
  if (contrastRatio(rgb, background) >= minContrast) return rgb;
  const ok = toOklch(rgb);
  let l = ok.l;
  while (l > 0) {
    l = Math.max(0, l - 0.02);
    const candidate = fromOklch(l, ok.c, ok.h);
    if (contrastRatio(candidate, background) >= minContrast) return candidate;
  }
  return [0x16, 0x13, 0x1c];
}

function onColor(rgb: RGB): '#ffffff' | '#000000' {
  return contrastRatio(WHITE, rgb) >= contrastRatio(BLACK, rgb) ? '#ffffff' : '#000000';
}

function isNegligibleChange(a: RGB, b: RGB): boolean {
  return deltaEOk(a, b) < NEGLIGIBLE_DELTA_E;
}

function makeUsable(rgb: RGB): RGB | null {
  const hsl = toHsl(rgb);
  if (isNeutral(rgb)) {
    return hsl.l >= 0.70 ? clampAccent(rgb) : null;
  }
  if (hsl.l < 0.08 || hsl.l > 0.97) return null;
  return clampAccent(rgb);
}

export const AccentMath = {
  DARK_BACKGROUND,
  LIGHT_BACKGROUND,
  WHITE,
  BLACK,
  MIN_OKLCH_CHROMA,
  MAX_OKLCH_CHROMA,
  MIN_OKLCH_LIGHTNESS,
  MAX_OKLCH_LIGHTNESS,
  MIN_SATURATION,
  MAX_SATURATION,
  MIN_LIGHTNESS,
  MAX_LIGHTNESS,
  GLOW_LIGHTNESS_FACTOR,
  NEUTRAL_SATURATION,
  NEUTRAL_CHROMA,
  NEUTRAL_OKLCH_CHROMA,
  DULL_OKLCH_CHROMA,
  NEGLIGIBLE_DELTA_E,
  MUTED_CHROMA_LIFT,
  SMALL_TEXT_CONTRAST,
  hueDistance,
  leanHue,
  hexToRgb,
  rgbToHex,
  relativeLuminance,
  contrastRatio,
  chroma,
  toHsl,
  fromHsl,
  toOklch,
  fromOklch,
  deltaEOk,
  isNeutral,
  isDull,
  clampAccent,
  liftToContrast,
  dropToContrast,
  onColor,
  isNegligibleChange,
  makeUsable,
};

export const AccentEngine = {
  tokensFrom(sourceHex: string): AccentTokens {
    const rgb = hexToRgb(sourceHex);
    const clampedRgb = clampAccent(rgb);
    const neutral = isNeutral(rgb);
    let glowRgb: RGB;
    if (neutral) {
      const hsl = toHsl(clampedRgb);
      glowRgb = fromHsl(hsl.h, Math.min(hsl.s, NEUTRAL_SATURATION), hsl.l * GLOW_LIGHTNESS_FACTOR);
    } else {
      const ok = toOklch(clampedRgb);
      const glowL = Math.max(0.36, Math.min(0.58, ok.l * 0.74));
      const glowC = Math.max(0.10, Math.min(0.22, ok.c));
      glowRgb = fromOklch(glowL, glowC, ok.h);
    }
    const textRgb = liftToContrast(clampedRgb);
    const textOnLightRgb = dropToContrast(clampedRgb);

    return {
      accent: rgbToHex(clampedRgb),
      accentSoft: `rgba(${clampedRgb[0]}, ${clampedRgb[1]}, ${clampedRgb[2]}, 0.22)`,
      glowColor: rgbToHex(glowRgb),
      onAccent: onColor(clampedRgb),
      textAccent: rgbToHex(textRgb),
      textAccentOnLight: rgbToHex(textOnLightRgb),
      neutral,
    };
  },

  resolve(
    source: StyleAccentSource,
    songHex: string | null,
    customHex: string,
    previousSongHex: string | null = null,
  ): string {
    const defaultColor = '#3F7BFF';
    switch (source) {
      case 'FROM_SONG': {
        if (songHex) {
          const rgb = hexToRgb(songHex);
          if (isDull(rgb)) return '#E8E8F0'; // White neutral
          return songHex;
        }
        if (previousSongHex) return previousSongHex;
        return customHex || defaultColor;
      }
      case 'FROM_DEVICE':
      case 'CUSTOM':
      default: {
        const rgb = hexToRgb(customHex);
        const usable = makeUsable(rgb);
        return usable ? customHex : defaultColor;
      }
    }
  },
};
