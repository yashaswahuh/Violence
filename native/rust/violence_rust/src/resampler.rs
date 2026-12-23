//! Polyphase Kaiser-windowed sinc resampler and TPDF dither converter
//! for `DacFormatConverter`. Moves the up-to-8MB filter table and double-precision
//! convolution loop off the JVM heap into Rust native memory.

use std::f64::consts::PI;

use crate::pcm::{bp_bytes_per_sample, bp_put_sample, bp_read_normalized};

const ZERO_CROSSINGS: f64 = 64.0;
const CUTOFF: f64 = 0.96;
const KAISER_BETA: f64 = 10.06;
const HEADROOM: f64 = 0.891;

fn gcd(mut a: usize, mut b: usize) -> usize {
    while b != 0 {
        let t = a % b;
        a = b;
        b = t;
    }
    a
}

#[inline]
fn sinc(x: f64) -> f64 {
    if x == 0.0 {
        1.0
    } else {
        let px = PI * x;
        px.sin() / px
    }
}

fn bessel_i0(x: f64) -> f64 {
    let mut sum = 1.0f64;
    let mut term = 1.0f64;
    let mut k = 1usize;
    while term > sum * 1e-12 {
        let r = x / (2 * k) as f64;
        term *= r * r;
        sum += term;
        k += 1;
    }
    sum
}

struct PolyphaseResampler {
    channels: usize,
    up_factor: usize,
    down_factor: usize,
    half_taps: usize,
    taps: usize,
    table: Vec<f64>,
    history: Vec<f64>,
    filled: usize,
    start: usize,
    phase: usize,
    pushed: u64,
    pulled: u64,
}

impl PolyphaseResampler {
    fn new(input_rate: usize, output_rate: usize, channels: usize) -> Self {
        let divisor = gcd(input_rate, output_rate);
        let up_factor = output_rate / divisor;
        let down_factor = input_rate / divisor;
        let half_taps = (ZERO_CROSSINGS * (down_factor as f64 / up_factor as f64).max(1.0)).ceil() as usize;
        let taps = half_taps * 2;
        let table = Self::build_table(up_factor, down_factor, half_taps, taps);
        let history = vec![0.0f64; taps * 2 * channels];
        let mut r = Self {
            channels,
            up_factor,
            down_factor,
            half_taps,
            taps,
            table,
            history,
            filled: 0,
            start: 0,
            phase: 0,
            pushed: 0,
            pulled: 0,
        };
        r.reset();
        r
    }

    fn build_table(up_factor: usize, down_factor: usize, half_taps: usize, taps: usize) -> Vec<f64> {
        let mut result = vec![0.0f64; up_factor * taps];
        let cutoff = 0.5 * CUTOFF * (up_factor as f64 / down_factor as f64).min(1.0);
        let window_divisor = bessel_i0(KAISER_BETA);
        let half_taps_f = half_taps as f64;
        for row in 0..up_factor {
            let offset = row as f64 / up_factor as f64;
            let base = row * taps;
            let mut sum = 0.0f64;
            for tap in 0..taps {
                let distance = offset - (tap as isize - (half_taps as isize - 1)) as f64;
                let position = distance / half_taps_f;
                let arg = (1.0 - position * position).max(0.0).sqrt();
                let window = bessel_i0(KAISER_BETA * arg) / window_divisor;
                let value = sinc(2.0 * cutoff * distance) * window;
                result[base + tap] = value;
                sum += value;
            }
            let inv_sum = 1.0 / sum;
            for tap in 0..taps {
                result[base + tap] *= inv_sum;
            }
        }
        result
    }

    #[inline]
    fn ready(&self) -> bool {
        self.start + self.taps <= self.filled
    }

    #[inline]
    fn drained(&self) -> bool {
        let expected =
            (self.pushed * self.up_factor as u64 + self.down_factor as u64 - 1) / self.down_factor as u64;
        self.pulled >= expected
    }

    #[inline]
    fn make_room(&mut self) {
        if (self.filled + 1) * self.channels <= self.history.len() {
            return;
        }
        let src_start = self.start * self.channels;
        let src_end = self.filled * self.channels;
        self.history.copy_within(src_start..src_end, 0);
        self.filled -= self.start;
        self.start = 0;
    }

    #[inline]
    fn push(&mut self, frame: &[f64]) {
        self.pushed += 1;
        self.make_room();
        let dst_start = self.filled * self.channels;
        self.history[dst_start..dst_start + self.channels].copy_from_slice(&frame[..self.channels]);
        self.filled += 1;
    }

    #[inline]
    fn push_silence(&mut self) {
        self.make_room();
        let dst_start = self.filled * self.channels;
        for v in &mut self.history[dst_start..dst_start + self.channels] {
            *v = 0.0;
        }
        self.filled += 1;
    }

    #[inline]
    fn pull(&mut self, into: &mut [f64]) {
        let row = self.phase * self.taps;
        let coeffs = &self.table[row..row + self.taps];
        let ch = self.channels;
        let base_hist = self.start * ch;
        if ch == 2 {
            let mut sum0 = 0.0f64;
            let mut sum1 = 0.0f64;
            let hist = &self.history[base_hist..base_hist + self.taps * 2];
            for (t, &c) in coeffs.iter().enumerate() {
                sum0 += c * hist[t * 2];
                sum1 += c * hist[t * 2 + 1];
            }
            into[0] = sum0 * HEADROOM;
            into[1] = sum1 * HEADROOM;
        } else {
            for c_idx in 0..ch {
                let mut sum = 0.0f64;
                let mut at = base_hist + c_idx;
                for &c in coeffs {
                    sum += c * self.history[at];
                    at += ch;
                }
                into[c_idx] = sum * HEADROOM;
            }
        }
        self.phase += self.down_factor;
        self.start += self.phase / self.up_factor;
        self.phase %= self.up_factor;
        self.pulled += 1;
    }

    fn reset(&mut self) {
        self.history.fill(0.0);
        self.filled = self.half_taps - 1;
        self.start = 0;
        self.phase = 0;
        self.pushed = 0;
        self.pulled = 0;
    }
}

pub struct DacConverterState {
    encoding: i32,
    channels: usize,
    in_bps: usize,
    in_frame_bytes: usize,
    out_bps: usize,
    out_frame_bytes: usize,
    container_bits: i32,
    scale: f64,
    left_shift: u32,
    resampler: Option<PolyphaseResampler>,
    frame: Vec<f64>,
    rng_state: u64,
}

impl DacConverterState {
    pub fn new(
        encoding: i32,
        channels: usize,
        input_rate: usize,
        output_rate: usize,
        valid_bits: i32,
        container_bits: i32,
    ) -> Option<Self> {
        let in_bps = bp_bytes_per_sample(encoding);
        let out_bps = (container_bits / 8) as usize;
        if in_bps == 0 || out_bps == 0 || channels == 0 || input_rate == 0 || output_rate == 0 {
            return None;
        }
        let resampler = if input_rate != output_rate {
            Some(PolyphaseResampler::new(input_rate, output_rate, channels))
        } else {
            None
        };
        let scale = (1i64 << (valid_bits - 1).clamp(1, 31)) as f64;
        let left_shift = (32 - valid_bits).clamp(0, 31) as u32;
        Some(Self {
            encoding,
            channels,
            in_bps,
            in_frame_bytes: in_bps * channels,
            out_bps,
            out_frame_bytes: out_bps * channels,
            container_bits,
            scale,
            left_shift,
            resampler,
            frame: vec![0.0f64; channels],
            rng_state: 0x9E37_79B9_7F4A_7C15,
        })
    }

    #[inline(always)]
    fn next_unit_f64(&mut self) -> f64 {
        // SplitMix64: deterministic, fast, uniform 53-bit mantissa in [0.0, 1.0).
        self.rng_state = self.rng_state.wrapping_add(0x9E37_79B9_7F4A_7C15);
        let mut z = self.rng_state;
        z = (z ^ (z >> 30)).wrapping_mul(0xBF58_476D_1CE4_E5B9);
        z = (z ^ (z >> 27)).wrapping_mul(0x94D0_49BB_1331_11EB);
        z ^= z >> 31;
        ((z >> 11) as f64) * (1.0 / ((1u64 << 53) as f64))
    }

    #[inline(always)]
    fn read_frame(&mut self, src: &[u8]) {
        for c in 0..self.channels {
            let off = c * self.in_bps;
            self.frame[c] = bp_read_normalized(&src[off..off + self.in_bps], self.encoding);
        }
    }

    #[inline(always)]
    fn write_frame(&mut self, dst: &mut [u8]) {
        let scale = self.scale;
        let max_val = scale - 1.0;
        let shift = self.left_shift;
        let container_bits = self.container_bits;
        let out_bps = self.out_bps;
        for c in 0..self.channels {
            let sample = self.frame[c];
            let scaled = if sample == 0.0 {
                0.0
            } else {
                sample * scale + self.next_unit_f64() - self.next_unit_f64()
            };
            let rounded = (scaled + 0.5).floor().clamp(-scale, max_val) as i64;
            let shifted = (rounded << shift) as i32;
            let off = c * out_bps;
            bp_put_sample(&mut dst[off..off + out_bps], shifted, container_bits);
        }
    }

    /// Converts whole frames from `src` into `dst`.
    /// Returns `(in_bytes_consumed, out_bytes_written)`.
    pub fn process(&mut self, src: &[u8], dst: &mut [u8]) -> (usize, usize) {
        let mut in_pos = 0usize;
        let mut out_pos = 0usize;
        let in_fb = self.in_frame_bytes;
        let out_fb = self.out_frame_bytes;

        if self.resampler.is_none() {
            while src.len() - in_pos >= in_fb && dst.len() - out_pos >= out_fb {
                self.read_frame(&src[in_pos..in_pos + in_fb]);
                self.write_frame(&mut dst[out_pos..out_pos + out_fb]);
                in_pos += in_fb;
                out_pos += out_fb;
            }
            return (in_pos, out_pos);
        }

        loop {
            while self.resampler.as_ref().unwrap().ready() {
                if dst.len() - out_pos < out_fb {
                    return (in_pos, out_pos);
                }
                let r = self.resampler.as_mut().unwrap();
                r.pull(&mut self.frame);
                self.write_frame(&mut dst[out_pos..out_pos + out_fb]);
                out_pos += out_fb;
            }
            if src.len() - in_pos < in_fb {
                return (in_pos, out_pos);
            }
            self.read_frame(&src[in_pos..in_pos + in_fb]);
            in_pos += in_fb;
            self.resampler.as_mut().unwrap().push(&self.frame);
        }
    }

    /// Drains remaining resampler frames into `dst`.
    /// Returns `(drained, out_bytes_written)`.
    pub fn drain(&mut self, dst: &mut [u8]) -> (bool, usize) {
        if self.resampler.is_none() {
            return (true, 0);
        }
        let mut out_pos = 0usize;
        let out_fb = self.out_frame_bytes;
        while !self.resampler.as_ref().unwrap().drained() {
            while !self.resampler.as_ref().unwrap().ready() {
                self.resampler.as_mut().unwrap().push_silence();
            }
            if dst.len() - out_pos < out_fb {
                return (false, out_pos);
            }
            self.resampler.as_mut().unwrap().pull(&mut self.frame);
            self.write_frame(&mut dst[out_pos..out_pos + out_fb]);
            out_pos += out_fb;
        }
        (true, out_pos)
    }

    pub fn reset(&mut self) {
        if let Some(r) = self.resampler.as_mut() {
            r.reset();
        }
    }
}

// ---------------------------------------------------------------------------
// SincRateConverter (DesktopRateConverter windowed-sinc Float32 resampler)
// ---------------------------------------------------------------------------

/// Blackman-windowed sinc resampler for interleaved Float32 audio.
/// Matches `DesktopRateConverter` (24 zero-crossings, 512 table steps/frame, 0.95 cutoff margin).
pub struct SincRateConverter {
    channels: usize,
    step: f64,
    reach_frames: usize,
    table: Vec<f32>,
    held: Vec<f32>,
    held_frames: usize,
    position: f64,
}

impl SincRateConverter {
    const ZERO_CROSSINGS: f64 = 24.0;
    const TABLE_RESOLUTION: usize = 512;
    const CUTOFF_MARGIN: f64 = 0.95;

    pub fn new(from_rate: usize, to_rate: usize, channels: usize) -> Option<Self> {
        if from_rate == 0 || to_rate == 0 || channels == 0 {
            return None;
        }
        let step = from_rate as f64 / to_rate as f64;
        let cutoff = (to_rate as f64 / from_rate as f64).min(1.0) * Self::CUTOFF_MARGIN;
        let reach = Self::ZERO_CROSSINGS / cutoff;
        let reach_frames = reach.ceil() as usize;
        let table_len = (reach * Self::TABLE_RESOLUTION as f64) as usize + 2;
        let mut table = Vec::with_capacity(table_len);
        for index in 0..table_len {
            let x = index as f64 / Self::TABLE_RESOLUTION as f64;
            if x >= reach {
                table.push(0.0);
            } else {
                let arg = PI * cutoff * x;
                let s = if x == 0.0 { 1.0 } else { arg.sin() / arg };
                let w = 0.42 + 0.5 * (PI * x / reach).cos() + 0.08 * (2.0 * PI * x / reach).cos();
                table.push((cutoff * s * w) as f32);
            }
        }
        let initial_cap = (4_096usize.max(reach_frames * 2)) * channels;
        let mut held = vec![0.0f32; initial_cap];
        held.truncate(reach_frames * channels);
        Some(Self {
            channels,
            step,
            reach_frames,
            table,
            held,
            held_frames: reach_frames,
            position: reach_frames as f64,
        })
    }

    pub fn max_output_samples(&self, input_samples: usize) -> usize {
        let extra_frames = input_samples / self.channels;
        let total_frames = self.held_frames + extra_frames;
        let avail = (total_frames as f64 - self.position).max(0.0);
        ((avail / self.step) as usize + 2) * self.channels
    }

    /// Appends `input_samples` of `input` into `self.held` and renders resampled frames into `output`.
    /// Returns the number of output samples written.
    #[cfg(test)]
    pub fn process(&mut self, input: &[f32], output: &mut [f32]) -> usize {
        let ch = self.channels;
        let valid_input = (input.len() / ch) * ch;
        self.held.extend_from_slice(&input[..valid_input]);
        self.held_frames += valid_input / ch;
        self.render_available(output)
    }

    /// Reserves space in `self.held` for `input_samples` and returns a mutable slice to fill directly.
    pub fn append_slice_mut(&mut self, input_samples: usize) -> &mut [f32] {
        let ch = self.channels;
        let valid = (input_samples / ch) * ch;
        let old_len = self.held.len();
        self.held.resize(old_len + valid, 0.0);
        self.held_frames += valid / ch;
        &mut self.held[old_len..old_len + valid]
    }

    pub fn render_available(&mut self, output: &mut [f32]) -> usize {
        let ch = self.channels;
        let reach = self.reach_frames as isize;
        let table = &self.table;
        let table_max = table.len().saturating_sub(1);
        let res = Self::TABLE_RESOLUTION as f64;
        let mut produced = 0usize;

        while (self.position.floor() as usize) + self.reach_frames < self.held_frames
            && produced + ch <= output.len()
        {
            let centre = self.position.floor() as isize;
            let fraction = self.position - centre as f64;
            for c in 0..ch {
                output[produced + c] = 0.0;
            }
            let mut k = centre - reach + 1;
            let last = centre + reach;
            if ch == 2 {
                let mut acc0 = 0.0f32;
                let mut acc1 = 0.0f32;
                while k <= last {
                    let distance = (fraction - (k - centre) as f64).abs();
                    let scaled = distance * res;
                    let index = scaled as usize;
                    if index < table_max {
                        let blend = (scaled - index as f64) as f32;
                        let t0 = table[index];
                        let weight = t0 + (table[index + 1] - t0) * blend;
                        let base = (k as usize) * 2;
                        acc0 += self.held[base] * weight;
                        acc1 += self.held[base + 1] * weight;
                    }
                    k += 1;
                }
                output[produced] = acc0;
                output[produced + 1] = acc1;
            } else {
                while k <= last {
                    let distance = (fraction - (k - centre) as f64).abs();
                    let scaled = distance * res;
                    let index = scaled as usize;
                    if index < table_max {
                        let blend = (scaled - index as f64) as f32;
                        let t0 = table[index];
                        let weight = t0 + (table[index + 1] - t0) * blend;
                        let base = (k as usize) * ch;
                        for c in 0..ch {
                            output[produced + c] += self.held[base + c] * weight;
                        }
                    }
                    k += 1;
                }
            }
            produced += ch;
            self.position += self.step;
        }

        let pos_floor = self.position.floor() as usize;
        if pos_floor > self.reach_frames {
            let keep_from = pos_floor - self.reach_frames;
            let remain_frames = self.held_frames - keep_from;
            self.held.copy_within(keep_from * ch..self.held_frames * ch, 0);
            self.held.truncate(remain_frames * ch);
            self.held_frames = remain_frames;
            self.position -= keep_from as f64;
        }
        produced
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::pcm::BP_PCM_32_LE;

    #[test]
    fn resamples_96k_to_48k_exact_length_and_phase() {
        let in_rate = 96_000usize;
        let out_rate = 48_000usize;
        let frames = in_rate / 2;
        let mut src = Vec::with_capacity(frames * 8);
        for f in 0..frames {
            let v = (0.5 * (2.0 * PI * 1000.0 * f as f64 / in_rate as f64).sin() * i32::MAX as f64) as i32;
            src.extend_from_slice(&v.to_le_bytes());
            src.extend_from_slice(&v.to_le_bytes());
        }
        let mut conv = DacConverterState::new(BP_PCM_32_LE, 2, in_rate, out_rate, 24, 24).unwrap();
        let mut out_buf = vec![0u8; 4096 * 6];
        let mut left = Vec::new();
        let mut src_pos = 0usize;
        while src.len() - src_pos >= 8 {
            let (used, written) = conv.process(&src[src_pos..], &mut out_buf);
            src_pos += used;
            for chunk in out_buf[..written].chunks_exact(6) {
                let s = (((chunk[2] as i8) as i32) << 16) | ((chunk[1] as i32) << 8) | (chunk[0] as i32);
                left.push(s as f64 / 8_388_608.0);
            }
        }
        loop {
            let (done, written) = conv.drain(&mut out_buf);
            for chunk in out_buf[..written].chunks_exact(6) {
                let s = (((chunk[2] as i8) as i32) << 16) | ((chunk[1] as i32) << 8) | (chunk[0] as i32);
                left.push(s as f64 / 8_388_608.0);
            }
            if done {
                break;
            }
        }
        assert_eq!(left.len(), 24_000);
        for i in 6_000..18_000 {
            let expected = 0.5 * HEADROOM * (2.0 * PI * 1000.0 * i as f64 / out_rate as f64).sin();
            assert!((left[i] - expected).abs() < 0.001, "mismatch at {i}: {} vs {expected}", left[i]);
        }
    }

    #[test]
    fn sinc_rate_converter_48k_to_44k1_preserves_sine() {
        let mut conv = SincRateConverter::new(48_000, 44_100, 2).unwrap();
        let in_frames = 4_800usize;
        let mut input = vec![0.0f32; in_frames * 2];
        for f in 0..in_frames {
            let s = (2.0 * PI * 1000.0 * f as f64 / 48_000.0).sin() as f32;
            input[f * 2] = s;
            input[f * 2 + 1] = -s;
        }
        let cap = conv.max_output_samples(input.len());
        let mut out = vec![0.0f32; cap];
        let written = conv.process(&input, &mut out);
        assert!(written > 4_000 * 2);
        // Steady-state middle sample should match 1 kHz sine at 44.1 kHz.
        let mid_frame = 2_000usize;
        let expected = (2.0 * PI * 1000.0 * mid_frame as f64 / 44_100.0).sin() as f32;
        assert!((out[mid_frame * 2] - expected).abs() < 0.005);
        assert!((out[mid_frame * 2 + 1] + expected).abs() < 0.005);
    }
}
