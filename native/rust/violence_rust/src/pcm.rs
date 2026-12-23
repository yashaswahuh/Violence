//! Zero-allocation PCM boundary conversions (`PcmBoundary`) and bit-perfect
//! integer/float representation conversions (`BitPerfectPcm`).

pub const ENC_PCM_16_LE: i32 = 0;
pub const ENC_PCM_24_LE: i32 = 1;
pub const ENC_PCM_32_LE: i32 = 2;
pub const ENC_PCM_FLOAT_LE: i32 = 3;

// Extended encoding ids shared with BitPerfectPcm and DacFormatConverter.
pub const BP_PCM_16_LE: i32 = 0;
pub const BP_PCM_16_BE: i32 = 1;
pub const BP_PCM_24_LE: i32 = 2;
pub const BP_PCM_24_BE: i32 = 3;
pub const BP_PCM_32_LE: i32 = 4;
pub const BP_PCM_32_BE: i32 = 5;
pub const BP_PCM_FLOAT_LE: i32 = 6;

const MEDIA3_FLOAT_FACTOR: f64 = 1.0 / 2_147_483_647.0; // 1.0 / 0x7FFFFFFF

#[inline(always)]
pub fn sanitize_float(f: f32) -> f32 {
    if f.is_nan() {
        0.0
    } else if f == f32::INFINITY {
        1.0
    } else if f == f32::NEG_INFINITY {
        -1.0
    } else {
        f
    }
}

/// Matches Java `Math.round(scaled)` (round half toward +infinity) with NaN/clamping.
#[inline(always)]
pub fn clamp16_from_float(f: f32) -> i16 {
    if f.is_nan() {
        return 0;
    }
    let scaled = f * 32768.0f32;
    if scaled <= -32768.0f32 {
        return i16::MIN;
    }
    if scaled >= 32767.0f32 {
        return i16::MAX;
    }
    (scaled + 0.5f32).floor() as i16
}

#[inline(always)]
pub fn clamp24_from_float(f: f32) -> i32 {
    if f.is_nan() {
        return 0;
    }
    let scaled = f * 8_388_608.0f32;
    if scaled <= -8_388_608.0f32 {
        return -8_388_608;
    }
    if scaled >= 8_388_607.0f32 {
        return 8_388_607;
    }
    (scaled + 0.5f32).floor() as i32
}

#[inline(always)]
pub fn clamp32_from_float(f: f32) -> i32 {
    if f.is_nan() {
        return 0;
    }
    let scaled = (f as f64) * 2_147_483_648.0f64;
    if scaled <= -2_147_483_648.0f64 {
        return i32::MIN;
    }
    if scaled >= 2_147_483_647.0f64 {
        return i32::MAX;
    }
    (scaled + 0.5f64).floor() as i32
}

/// Decodes little-endian PCM bytes into interleaved normalized `f32` samples.
/// Returns the number of whole frames decoded.
pub fn decode_pcm(
    src: &[u8],
    encoding: i32,
    dst: &mut [f32],
    channels: usize,
    max_frames: usize,
) -> usize {
    if channels == 0 || max_frames == 0 {
        return 0;
    }
    let bps: usize = match encoding {
        ENC_PCM_16_LE => 2,
        ENC_PCM_24_LE => 3,
        ENC_PCM_32_LE | ENC_PCM_FLOAT_LE => 4,
        _ => return 0,
    };
    let bpf = bps * channels;
    let avail_frames = src.len() / bpf;
    let dst_frames = dst.len() / channels;
    let frames = avail_frames.min(max_frames).min(dst_frames);
    if frames == 0 {
        return 0;
    }
    let total_samples = frames * channels;
    match encoding {
        ENC_PCM_16_LE => {
            const INV: f32 = 1.0 / 32768.0;
            for (i, chunk) in src[..total_samples * 2].chunks_exact(2).enumerate() {
                let s = i16::from_le_bytes([chunk[0], chunk[1]]);
                dst[i] = (s as f32) * INV;
            }
        }
        ENC_PCM_24_LE => {
            const INV: f32 = 1.0 / 8_388_608.0;
            for (i, chunk) in src[..total_samples * 3].chunks_exact(3).enumerate() {
                let b0 = chunk[0] as i32;
                let b1 = (chunk[1] as i32) << 8;
                let b2 = ((chunk[2] as i8) as i32) << 16;
                dst[i] = ((b2 | b1 | b0) as f32) * INV;
            }
        }
        ENC_PCM_32_LE => {
            const INV: f64 = 1.0 / 2_147_483_648.0;
            for (i, chunk) in src[..total_samples * 4].chunks_exact(4).enumerate() {
                let s = i32::from_le_bytes([chunk[0], chunk[1], chunk[2], chunk[3]]);
                dst[i] = ((s as f64) * INV) as f32;
            }
        }
        ENC_PCM_FLOAT_LE => {
            for (i, chunk) in src[..total_samples * 4].chunks_exact(4).enumerate() {
                let f = f32::from_le_bytes([chunk[0], chunk[1], chunk[2], chunk[3]]);
                dst[i] = sanitize_float(f);
            }
        }
        _ => unreachable!(),
    }
    frames
}

/// Encodes interleaved normalized `f32` samples into little-endian PCM bytes.
/// Returns the number of whole frames written.
pub fn encode_pcm(
    src: &[f32],
    start_frame: usize,
    encoding: i32,
    dst: &mut [u8],
    channels: usize,
    frames_to_encode: usize,
) -> usize {
    if channels == 0 || frames_to_encode == 0 {
        return 0;
    }
    let bps: usize = match encoding {
        ENC_PCM_16_LE => 2,
        ENC_PCM_24_LE => 3,
        ENC_PCM_32_LE | ENC_PCM_FLOAT_LE => 4,
        _ => return 0,
    };
    let total_src_frames = src.len() / channels;
    if start_frame > total_src_frames {
        return 0;
    }
    let avail_src = total_src_frames - start_frame;
    let avail_dst = dst.len() / (bps * channels);
    let frames = frames_to_encode.min(avail_src).min(avail_dst);
    if frames == 0 {
        return 0;
    }
    let start_sample = start_frame * channels;
    let total_samples = frames * channels;
    let samples = &src[start_sample..start_sample + total_samples];
    match encoding {
        ENC_PCM_16_LE => {
            for (&s, out) in samples.iter().zip(dst[..total_samples * 2].chunks_exact_mut(2)) {
                let bytes = clamp16_from_float(s).to_le_bytes();
                out[0] = bytes[0];
                out[1] = bytes[1];
            }
        }
        ENC_PCM_24_LE => {
            for (&s, out) in samples.iter().zip(dst[..total_samples * 3].chunks_exact_mut(3)) {
                let v = clamp24_from_float(s);
                out[0] = (v & 0xFF) as u8;
                out[1] = ((v >> 8) & 0xFF) as u8;
                out[2] = ((v >> 16) & 0xFF) as u8;
            }
        }
        ENC_PCM_32_LE => {
            for (&s, out) in samples.iter().zip(dst[..total_samples * 4].chunks_exact_mut(4)) {
                let bytes = clamp32_from_float(s).to_le_bytes();
                out.copy_from_slice(&bytes);
            }
        }
        ENC_PCM_FLOAT_LE => {
            for (&s, out) in samples.iter().zip(dst[..total_samples * 4].chunks_exact_mut(4)) {
                let bytes = sanitize_float(s).to_le_bytes();
                out.copy_from_slice(&bytes);
            }
        }
        _ => unreachable!(),
    }
    frames
}

#[inline(always)]
pub fn bp_bytes_per_sample(encoding: i32) -> usize {
    match encoding {
        BP_PCM_16_LE | BP_PCM_16_BE => 2,
        BP_PCM_24_LE | BP_PCM_24_BE => 3,
        BP_PCM_32_LE | BP_PCM_32_BE | BP_PCM_FLOAT_LE => 4,
        _ => 0,
    }
}

#[inline(always)]
pub fn bp_read_normalized(chunk: &[u8], encoding: i32) -> f64 {
    match encoding {
        BP_PCM_16_LE => (i16::from_le_bytes([chunk[0], chunk[1]]) as f64) / 32_768.0,
        BP_PCM_16_BE => (i16::from_be_bytes([chunk[0], chunk[1]]) as f64) / 32_768.0,
        BP_PCM_24_LE => {
            let v = (((chunk[2] as i8) as i32) << 16) | ((chunk[1] as i32) << 8) | (chunk[0] as i32);
            (v as f64) / 8_388_608.0
        }
        BP_PCM_24_BE => {
            let v = (((chunk[0] as i8) as i32) << 16) | ((chunk[1] as i32) << 8) | (chunk[2] as i32);
            (v as f64) / 8_388_608.0
        }
        BP_PCM_32_LE => {
            (i32::from_le_bytes([chunk[0], chunk[1], chunk[2], chunk[3]]) as f64) / 2_147_483_648.0
        }
        BP_PCM_32_BE => {
            (i32::from_be_bytes([chunk[0], chunk[1], chunk[2], chunk[3]]) as f64) / 2_147_483_648.0
        }
        BP_PCM_FLOAT_LE => {
            let v = f32::from_le_bytes([chunk[0], chunk[1], chunk[2], chunk[3]]) as f64;
            if v.is_nan() { 0.0 } else { v }
        }
        _ => 0.0,
    }
}

#[inline(always)]
pub fn bp_put_sample(out: &mut [u8], sample_left_aligned_32: i32, output_bits: i32) {
    match output_bits {
        16 => {
            let s = (sample_left_aligned_32 >> 16) as i16;
            let b = s.to_le_bytes();
            out[0] = b[0];
            out[1] = b[1];
        }
        24 => {
            out[0] = ((sample_left_aligned_32 >> 8) & 0xFF) as u8;
            out[1] = ((sample_left_aligned_32 >> 16) & 0xFF) as u8;
            out[2] = ((sample_left_aligned_32 >> 24) & 0xFF) as u8;
        }
        _ => {
            let b = sample_left_aligned_32.to_le_bytes();
            out[0] = b[0];
            out[1] = b[1];
            out[2] = b[2];
            out[3] = b[3];
        }
    }
}

#[inline(always)]
fn recover24(value: f32) -> i32 {
    if value.is_nan() {
        return 0;
    }
    let scaled = ((value as f64) * 2_147_483_647.0 / 256.0).round_ties_even();
    scaled.clamp(-8_388_608.0, 8_388_607.0) as i32
}

#[inline(always)]
fn is_exact24(value: f32, sample: i32) -> bool {
    value == (sample as f32) / 8_388_608.0f32
        || value == (MEDIA3_FLOAT_FACTOR * ((sample << 8) as f64)) as f32
}

/// Lossless bit-perfect PCM representation conversion.
/// Returns `(frames_converted, exact)`.
pub fn bitperfect_convert(
    src: &[u8],
    encoding: i32,
    channels: usize,
    output_bits: i32,
    dst: &mut [u8],
) -> (usize, bool) {
    let in_bps = bp_bytes_per_sample(encoding);
    let out_bps = (output_bits / 8) as usize;
    if in_bps == 0 || out_bps == 0 || channels == 0 {
        return (0, true);
    }
    let in_bpf = in_bps * channels;
    let out_bpf = out_bps * channels;
    let frames = (src.len() / in_bpf).min(dst.len() / out_bpf);
    if frames == 0 {
        return (0, true);
    }
    let total_samples = frames * channels;
    let mut exact = true;
    for i in 0..total_samples {
        let in_off = i * in_bps;
        let out_off = i * out_bps;
        let sample_32: i32 = match encoding {
            BP_PCM_16_LE => (i16::from_le_bytes([src[in_off], src[in_off + 1]]) as i32) << 16,
            BP_PCM_16_BE => (i16::from_be_bytes([src[in_off], src[in_off + 1]]) as i32) << 16,
            BP_PCM_24_LE => {
                let s = (((src[in_off + 2] as i8) as i32) << 16)
                    | ((src[in_off + 1] as i32) << 8)
                    | (src[in_off] as i32);
                s << 8
            }
            BP_PCM_24_BE => {
                let s = (((src[in_off] as i8) as i32) << 16)
                    | ((src[in_off + 1] as i32) << 8)
                    | (src[in_off + 2] as i32);
                s << 8
            }
            BP_PCM_32_LE => i32::from_le_bytes([
                src[in_off],
                src[in_off + 1],
                src[in_off + 2],
                src[in_off + 3],
            ]),
            BP_PCM_32_BE => i32::from_be_bytes([
                src[in_off],
                src[in_off + 1],
                src[in_off + 2],
                src[in_off + 3],
            ]),
            BP_PCM_FLOAT_LE => {
                let value = f32::from_le_bytes([
                    src[in_off],
                    src[in_off + 1],
                    src[in_off + 2],
                    src[in_off + 3],
                ]);
                let recovered = recover24(value);
                if exact && !is_exact24(value, recovered) {
                    exact = false;
                }
                recovered << 8
            }
            _ => 0,
        };
        bp_put_sample(&mut dst[out_off..out_off + out_bps], sample_32, output_bits);
    }
    (frames, exact)
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn pcm_16_and_24_roundtrip_bit_exact() {
        let orig_i16: [i16; 4] = [-32768, -1234, 0, 32767];
        let mut raw = Vec::new();
        for s in orig_i16 {
            raw.extend_from_slice(&s.to_le_bytes());
        }
        let mut floats = [0.0f32; 4];
        assert_eq!(decode_pcm(&raw, ENC_PCM_16_LE, &mut floats, 2, 2), 2);
        let mut out = [0u8; 8];
        assert_eq!(encode_pcm(&floats, 0, ENC_PCM_16_LE, &mut out, 2, 2), 2);
        assert_eq!(&raw[..], &out[..]);

        let orig_i24: [i32; 4] = [-8_388_608, -123456, 0, 8_388_607];
        let mut raw24 = Vec::new();
        for s in orig_i24 {
            raw24.push((s & 0xFF) as u8);
            raw24.push(((s >> 8) & 0xFF) as u8);
            raw24.push(((s >> 16) & 0xFF) as u8);
        }
        assert_eq!(decode_pcm(&raw24, ENC_PCM_24_LE, &mut floats, 2, 2), 2);
        let mut out24 = [0u8; 12];
        assert_eq!(encode_pcm(&floats, 0, ENC_PCM_24_LE, &mut out24, 2, 2), 2);
        assert_eq!(&raw24[..], &out24[..]);
    }

    #[test]
    fn bitperfect_recovers_exact_24bit_float() {
        let sample: i32 = 1_234_567;
        let f: f32 = (sample as f32) / 8_388_608.0f32;
        let mut src = Vec::new();
        src.extend_from_slice(&f.to_le_bytes());
        src.extend_from_slice(&f.to_le_bytes());
        let mut dst = [0u8; 6];
        let (frames, exact) = bitperfect_convert(&src, BP_PCM_FLOAT_LE, 2, 24, &mut dst);
        assert_eq!(frames, 1);
        assert!(exact);
        assert_eq!(dst[0], (sample & 0xFF) as u8);
        assert_eq!(dst[1], ((sample >> 8) & 0xFF) as u8);
        assert_eq!(dst[2], ((sample >> 16) & 0xFF) as u8);
    }
}
