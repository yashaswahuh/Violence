import { useEffect, useRef, useState } from 'react';
import { audioPulse } from '@/playback/audioPulse';
import {
  PAUSED_ACTIVITY,
  PAUSED_SPEED_FACTOR,
  PixelfallColors,
  type PixelfallLayout,
  type PixelfallPalette,
} from '@/styles/pixelfall';
import { AccentMath, type RGB, type StyleIntensity, type StyleMotion } from '@/styles/violenceStyle';

const VERTEX_SHADER = `attribute vec2 p; void main() { gl_Position = vec4(p, 0.0, 1.0); }`;

const FRAGMENT_SHADER = `
precision highp float;
uniform vec2 uSize;
uniform float uCellPx;
uniform float uTime;
uniform float uActivity;
uniform float uAmp;
uniform float uEnergy;
uniform float uBeat;
uniform float uWinStart;
uniform float uWinPeak;
uniform float uWinFadeStart;
uniform float uWinFadeEnd;
uniform float uGrainDark;
uniform float uStop0;
uniform float uStop1;
uniform float uStop2;
uniform float uStop3;
uniform float uStop4;
uniform vec3 uHighlight;
uniform vec3 uSoft;
uniform vec3 uVivid;
uniform vec3 uDeepGlow;
uniform vec3 uFloor;

float hash21(vec2 p) {
  vec3 p3 = fract(vec3(p.x, p.y, p.x) * 0.1031);
  p3 += dot(p3, p3.yzx + 33.33);
  return fract((p3.x + p3.y) * p3.z);
}

float valueNoise(vec2 p) {
  vec2 i = floor(p);
  vec2 f = fract(p);
  f = f * f * (3.0 - 2.0 * f);
  float a = hash21(i);
  float b = hash21(i + vec2(1.0, 0.0));
  float c = hash21(i + vec2(0.0, 1.0));
  float d = hash21(i + vec2(1.0, 1.0));
  return mix(mix(a, b, f.x), mix(c, d, f.x), f.y);
}

float ridge(float n) {
  return 1.0 - abs(2.0 * n - 1.0);
}

float vizCol(float colIndex, float t, float baseSpeed, float seed) {
  float freq = baseSpeed * (0.72 + 0.68 * hash21(vec2(colIndex, seed + 1.0)));
  float phase = hash21(vec2(colIndex, seed + 2.0)) * 6.2831853;
  float wave = 0.5 + 0.5 * sin(t * freq + phase);
  return pow(wave, 1.35);
}

float vizBand(float x, float t, float baseSpeed, float seed) {
  float ix = floor(x);
  float fx = x - ix;
  fx = fx * fx * (3.0 - 2.0 * fx);
  return mix(vizCol(ix, t, baseSpeed, seed), vizCol(ix + 1.0, t, baseSpeed, seed), fx);
}

vec3 sampleRamp(float pos) {
  if (pos <= uStop0) return uHighlight;
  if (pos <= uStop1) return mix(uHighlight, uSoft, smoothstep(uStop0, uStop1, pos));
  if (pos <= uStop2) return mix(uSoft, uVivid, smoothstep(uStop1, uStop2, pos));
  if (pos <= uStop3) return mix(uVivid, uDeepGlow, smoothstep(uStop2, uStop3, pos));
  if (pos <= uStop4) return mix(uDeepGlow, uFloor, smoothstep(uStop3, uStop4, pos));
  return uFloor;
}

void main() {
  vec2 coord = vec2(gl_FragCoord.x, uSize.y - gl_FragCoord.y);
  float u = coord.x / max(uSize.x, 1.0);
  float v = coord.y / max(uSize.y, 1.0);

  float bendPulse = uActivity * (0.022 + 0.016 * uBeat) * sin(uTime * 1.45) + uBeat * 0.014;
  float bend = 0.062 + bendPulse;
  float sway = uActivity * 0.012 * sin(uTime * 0.72 + 1.1);
  float xWave = 0.014 * sin(u * 4.5 + uTime * 0.35);
  float arc = bend * (1.0 - pow(2.0 * u - 1.0, 2.0));

  float s = u + v * 0.36;
  float b1 = vizBand(s * 5.2, uTime, 1.65, 11.0);
  float b2 = vizBand(s * 11.8 + 3.1, uTime, 2.35, 37.0);
  float b3 = vizBand(s * 23.0 + 7.9, uTime, 3.15, 73.0);
  float micro = ridge(valueNoise(vec2(s * 18.0 + 4.3, v * 1.6)));
  float vizSurge = ((b1 - 0.45) * 0.24 + (b2 - 0.45) * 0.15 + (b3 - 0.45) * 0.07) * (0.45 + 0.55 * uActivity) +
    (micro - 0.45) * 0.06;

  float window = smoothstep(uWinStart, uWinPeak, v) * (1.0 - smoothstep(uWinFadeStart, uWinFadeEnd, v));

  vec2 cell = floor(coord / max(uCellPx, 1.0));
  float scatter = (hash21(cell + vec2(11.3, 47.9)) + hash21(cell + vec2(91.7, 17.1)) - 1.0) * 0.068;

  float pulseBoost = 1.0 + uEnergy * 0.45 + uBeat * 0.55;
  float pos = (v - arc - sway - xWave) - (vizSurge * pulseBoost + uEnergy * 0.025 + uBeat * 0.038) * window * uAmp + scatter * window * uAmp;
  vec3 col = sampleRamp(pos);

  float grainNoise = hash21(cell + vec2(211.1, 67.3)) + hash21(cell + vec2(5.7, 173.9)) - 1.0;
  float luma = dot(col, vec3(0.2126, 0.7152, 0.0722));
  float grainStrength = mix(uGrainDark, 0.011, smoothstep(0.02, 0.35, luma));
  col = clamp(col + grainNoise * grainStrength, 0.0, 1.0);

  gl_FragColor = vec4(col, 1.0);
}
`;

type PaletteRgb = [RGB, RGB, RGB, RGB, RGB];

function toPaletteRgb(p: PixelfallPalette): PaletteRgb {
  return [
    AccentMath.hexToRgb(p.highlight),
    AccentMath.hexToRgb(p.soft),
    AccentMath.hexToRgb(p.vivid),
    AccentMath.hexToRgb(p.deepGlow),
    AccentMath.hexToRgb(p.floor),
  ];
}

function mixPalettes(a: PaletteRgb, b: PaletteRgb, k: number): PaletteRgb {
  return a.map((ca, i) => [
    ca[0] + (b[i]![0] - ca[0]) * k,
    ca[1] + (b[i]![1] - ca[1]) * k,
    ca[2] + (b[i]![2] - ca[2]) * k,
  ] as RGB) as PaletteRgb;
}

interface DrawParams {
  pal: PaletteRgb;
  layout: PixelfallLayout;
  time: number;
  activity: number;
  amp: number;
  energy: number;
  beat: number;
}

interface Renderer {
  draw: (params: DrawParams) => void;
  dispose: () => void;
}

function webglPixelfall(canvas: HTMLCanvasElement): Renderer | null {
  const gl = canvas.getContext('webgl', { alpha: false, antialias: false, depth: false, stencil: false });
  if (!gl) return null;

  const compile = (type: number, src: string) => {
    const shader = gl.createShader(type);
    if (!shader) return null;
    gl.shaderSource(shader, src);
    gl.compileShader(shader);
    if (!gl.getShaderParameter(shader, gl.COMPILE_STATUS)) {
      gl.deleteShader(shader);
      return null;
    }
    return shader;
  };

  const vs = compile(gl.VERTEX_SHADER, VERTEX_SHADER);
  const fs = compile(gl.FRAGMENT_SHADER, FRAGMENT_SHADER);
  const prog = gl.createProgram();
  if (!vs || !fs || !prog) return null;
  gl.attachShader(prog, vs);
  gl.attachShader(prog, fs);
  gl.linkProgram(prog);
  if (!gl.getProgramParameter(prog, gl.LINK_STATUS)) return null;

  const buf = gl.createBuffer();
  gl.bindBuffer(gl.ARRAY_BUFFER, buf);
  gl.bufferData(gl.ARRAY_BUFFER, new Float32Array([-1, -1, 1, -1, -1, 1, 1, 1]), gl.STATIC_DRAW);
  const posLoc = gl.getAttribLocation(prog, 'p');
  gl.enableVertexAttribArray(posLoc);
  gl.vertexAttribPointer(posLoc, 2, gl.FLOAT, false, 0, 0);

  const uni = {
    uSize: gl.getUniformLocation(prog, 'uSize'),
    uCellPx: gl.getUniformLocation(prog, 'uCellPx'),
    uTime: gl.getUniformLocation(prog, 'uTime'),
    uActivity: gl.getUniformLocation(prog, 'uActivity'),
    uAmp: gl.getUniformLocation(prog, 'uAmp'),
    uEnergy: gl.getUniformLocation(prog, 'uEnergy'),
    uBeat: gl.getUniformLocation(prog, 'uBeat'),
    uWinStart: gl.getUniformLocation(prog, 'uWinStart'),
    uWinPeak: gl.getUniformLocation(prog, 'uWinPeak'),
    uWinFadeStart: gl.getUniformLocation(prog, 'uWinFadeStart'),
    uWinFadeEnd: gl.getUniformLocation(prog, 'uWinFadeEnd'),
    uGrainDark: gl.getUniformLocation(prog, 'uGrainDark'),
    uStop0: gl.getUniformLocation(prog, 'uStop0'),
    uStop1: gl.getUniformLocation(prog, 'uStop1'),
    uStop2: gl.getUniformLocation(prog, 'uStop2'),
    uStop3: gl.getUniformLocation(prog, 'uStop3'),
    uStop4: gl.getUniformLocation(prog, 'uStop4'),
    uHighlight: gl.getUniformLocation(prog, 'uHighlight'),
    uSoft: gl.getUniformLocation(prog, 'uSoft'),
    uVivid: gl.getUniformLocation(prog, 'uVivid'),
    uDeepGlow: gl.getUniformLocation(prog, 'uDeepGlow'),
    uFloor: gl.getUniformLocation(prog, 'uFloor'),
  };

  return {
    draw({ pal, layout, time, activity, amp, energy, beat }) {
      const dpr = Math.min(window.devicePixelRatio || 1, 2);
      const w = Math.max(1, Math.round(canvas.clientWidth * dpr));
      const h = Math.max(1, Math.round(canvas.clientHeight * dpr));
      if (canvas.width !== w || canvas.height !== h) {
        canvas.width = w;
        canvas.height = h;
      }
      const isPlayer = layout === 'player';
      const stops = PixelfallColors.stops(layout);

      gl.viewport(0, 0, w, h);
      gl.useProgram(prog);
      gl.uniform2f(uni.uSize, w, h);
      gl.uniform1f(uni.uCellPx, Math.max(1, 1.4 * dpr));
      gl.uniform1f(uni.uTime, time);
      gl.uniform1f(uni.uActivity, activity);
      gl.uniform1f(uni.uAmp, amp);
      gl.uniform1f(uni.uEnergy, energy);
      gl.uniform1f(uni.uBeat, beat);
      gl.uniform1f(uni.uWinStart, isPlayer ? 0.03 : 0.05);
      gl.uniform1f(uni.uWinPeak, isPlayer ? 0.15 : 0.22);
      gl.uniform1f(uni.uWinFadeStart, isPlayer ? 0.36 : 0.56);
      gl.uniform1f(uni.uWinFadeEnd, isPlayer ? 0.52 : 0.84);
      gl.uniform1f(uni.uGrainDark, isPlayer ? 0.016 : 0.028);
      gl.uniform1f(uni.uStop0, stops[0]);
      gl.uniform1f(uni.uStop1, stops[1]);
      gl.uniform1f(uni.uStop2, stops[2]);
      gl.uniform1f(uni.uStop3, stops[3]);
      gl.uniform1f(uni.uStop4, stops[4]);
      gl.uniform3f(uni.uHighlight, pal[0][0] / 255, pal[0][1] / 255, pal[0][2] / 255);
      gl.uniform3f(uni.uSoft, pal[1][0] / 255, pal[1][1] / 255, pal[1][2] / 255);
      gl.uniform3f(uni.uVivid, pal[2][0] / 255, pal[2][1] / 255, pal[2][2] / 255);
      gl.uniform3f(uni.uDeepGlow, pal[3][0] / 255, pal[3][1] / 255, pal[3][2] / 255);
      gl.uniform3f(uni.uFloor, pal[4][0] / 255, pal[4][1] / 255, pal[4][2] / 255);
      gl.drawArrays(gl.TRIANGLE_STRIP, 0, 4);
    },
    dispose() {
      gl.deleteBuffer(buf);
      gl.deleteProgram(prog);
      gl.deleteShader(vs);
      gl.deleteShader(fs);
    },
  };
}

function canvas2dPixelfall(canvas: HTMLCanvasElement): Renderer | null {
  const ctx = canvas.getContext('2d');
  if (!ctx) return null;
  const W = 96;
  const H = 64;
  canvas.width = W;
  canvas.height = H;
  const img = ctx.createImageData(W, H);

  return {
    draw({ pal, layout, time, activity, amp, energy, beat }) {
      const stops = PixelfallColors.stops(layout);
      const data = img.data;
      const sway = activity * 0.014 * Math.sin(time * 0.72 + 1.1);
      const pulseBoost = 1 + energy * 0.45 + beat * 0.55;
      for (let y = 0; y < H; y++) {
        const v = y / H;
        for (let x = 0; x < W; x++) {
          const u = x / W;
          const arc = (0.062 + activity * (0.022 + 0.016 * beat) * Math.sin(time * 1.45) + beat * 0.014) * (1 - (2 * u - 1) ** 2);
          const s = u + v * 0.36;
          const b = 0.5 + 0.5 * Math.sin(s * 14 + time * 1.65);
          const dither = (((x * 374761393 + y * 668265263) ^ 0x5bd1e995) & 0xffff) / 65535 - 0.5;
          const pos = v - arc - sway - ((b - 0.5) * 0.1 * (0.45 + 0.55 * activity) * pulseBoost + beat * 0.03) * amp + dither * 0.04;

          let c: RGB = pal[4];
          if (pos <= stops[0]) c = pal[0];
          else if (pos <= stops[4]) {
            for (let k = 0; k < 4; k++) {
              if (pos <= stops[k + 1]!) {
                const t = Math.max(0, Math.min(1, (pos - stops[k]!) / (stops[k + 1]! - stops[k]!)));
                c = [
                  pal[k]![0] + (pal[k + 1]![0] - pal[k]![0]) * t,
                  pal[k]![1] + (pal[k + 1]![1] - pal[k]![1]) * t,
                  pal[k]![2] + (pal[k + 1]![2] - pal[k]![2]) * t,
                ];
                break;
              }
            }
          }
          const idx = (y * W + x) * 4;
          data[idx] = c[0];
          data[idx + 1] = c[1];
          data[idx + 2] = c[2];
          data[idx + 3] = 255;
        }
      }
      ctx.putImageData(img, 0, 0);
    },
    dispose() {},
  };
}

interface PixelfallCanvasProps {
  palette: PixelfallPalette;
  layout: PixelfallLayout;
  motion: StyleMotion;
  intensity: StyleIntensity;
  playing: boolean;
  running?: boolean;
  className?: string;
}

const FRAME_MS = 1000 / 30;
const PALETTE_FADE_MS = 800;

export function PixelfallCanvas({
  palette,
  layout,
  motion,
  intensity,
  playing,
  running = true,
  className = 'absolute inset-0 size-full',
}: PixelfallCanvasProps) {
  const canvasRef = useRef<HTMLCanvasElement>(null);
  const [fallback, setFallback] = useState(false);
  const [gen, setGen] = useState(0);

  const toned = PixelfallColors.tone(palette, layout);
  const stateRef = useRef({
    from: toPaletteRgb(toned),
    to: toPaletteRgb(toned),
    fadeStart: -Infinity,
    seconds: 0,
    activity: playing ? 1 : PAUSED_ACTIVITY,
    speed: playing ? 1 : PAUSED_SPEED_FACTOR,
    motion,
    intensity,
    layout,
    playing,
    running,
    wake: () => {},
  });

  useEffect(() => {
    const s = stateRef.current;
    const nextRgb = toPaletteRgb(PixelfallColors.tone(palette, layout));
    const now = performance.now();
    s.from =
      s.fadeStart === -Infinity
        ? nextRgb
        : mixPalettes(s.from, s.to, Math.min(1, (now - s.fadeStart) / PALETTE_FADE_MS));
    s.to = nextRgb;
    s.fadeStart = now;
    s.layout = layout;
    s.motion = motion;
    s.intensity = intensity;
    s.playing = playing;
    s.running = running;
    s.wake();
  }, [palette, layout, motion, intensity, playing, running]);

  useEffect(() => {
    const el = canvasRef.current;
    if (!el) return;
    const renderer = fallback ? canvas2dPixelfall(el) : webglPixelfall(el);
    if (!renderer) {
      if (!fallback) setFallback(true);
      return;
    }

    const s = stateRef.current;
    let frame = 0;
    let last = performance.now();
    let drawn = -Infinity;

    const tick = (now: number) => {
      frame = 0;
      const dt = Math.min(now - last, 100) / 1000;
      last = now;

      const animate = s.running && s.motion !== 'OFF';
      const targetActivity = s.motion === 'OFF' ? 0 : s.playing ? 1 : PAUSED_ACTIVITY;
      const targetSpeed = s.motion === 'OFF' ? 0 : s.playing ? 1 : PAUSED_SPEED_FACTOR;
      const easeRate = Math.min(1, dt * 3.5);
      s.activity += (targetActivity - s.activity) * easeRate;
      s.speed += (targetSpeed - s.speed) * easeRate;

      const pulse = audioPulse.sample(s.playing && s.motion !== 'OFF', now);
      if (animate) {
        s.seconds += dt * s.speed * PixelfallColors.motionSpeed(s.motion) * (1 + pulse.energy * 0.35 + pulse.beat * 0.45);
      }

      const fade = Math.min(1, (now - s.fadeStart) / PALETTE_FADE_MS);
      if (now - drawn >= FRAME_MS - 1) {
        drawn = now;
        const pal = fade < 1 ? mixPalettes(s.from, s.to, 1 - (1 - fade) ** 3) : s.to;
        renderer.draw({
          pal,
          layout: s.layout,
          time: s.seconds,
          activity: s.activity,
          amp: PixelfallColors.intensityScale(s.intensity),
          energy: pulse.energy,
          beat: pulse.beat,
        });
      }
      if (animate || fade < 1 || Math.abs(targetActivity - s.activity) > 0.005 || pulse.energy > 0.005 || pulse.beat > 0.005) {
        frame = requestAnimationFrame(tick);
      }
    };

    s.wake = () => {
      if (!frame) {
        last = performance.now();
        frame = requestAnimationFrame(tick);
      }
    };

    const resized = new ResizeObserver(() => s.wake());
    resized.observe(el);
    const lost = (e: Event) => {
      e.preventDefault();
      setGen((g) => g + 1);
    };
    el.addEventListener('webglcontextlost', lost);
    s.wake();

    return () => {
      cancelAnimationFrame(frame);
      resized.disconnect();
      el.removeEventListener('webglcontextlost', lost);
      renderer.dispose();
      s.wake = () => {};
    };
  }, [fallback, gen]);

  return <canvas key={`${gen}-${fallback}`} ref={canvasRef} className={className} />;
}
