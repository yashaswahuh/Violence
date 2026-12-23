//! JNI entrypoints for `com.music.violence.playback.audio.NativeAudioDsp`.

mod aligner;
mod dsp;
mod jni;
mod pcm;
mod resampler;

use dsp::{
    wsola_best_offset, AutoEqState, CrossfeedState, EqualizerState, LoudnessState, SpatialState,
    TransitionFilterState, AUTOEQ_MAX_FILTERS, EQ_SLOTS,
};
use jni::{
    get_array_length, get_direct_buffer_address, get_direct_buffer_capacity,
    get_float_array_region, get_int_array_region, new_double_array, new_float_array,
    set_double_array_region, set_float_array_region, CriticalFloatSlice, JNIEnv, JNI_FALSE,
    JNI_TRUE, jboolean, jclass, jdouble, jdoubleArray, jfloat, jfloatArray, jint, jintArray,
    jlong, jobject,
};
use resampler::{DacConverterState, SincRateConverter};

#[inline]
unsafe fn direct_slice<'a>(
    env: JNIEnv,
    buf: jobject,
    pos: jint,
    len: jint,
) -> Option<&'a [u8]> {
    if buf.is_null() || pos < 0 || len < 0 {
        return None;
    }
    let ptr = get_direct_buffer_address(env, buf);
    if ptr.is_null() {
        return None;
    }
    let cap = get_direct_buffer_capacity(env, buf);
    let end = (pos as i64).checked_add(len as i64)?;
    if end > cap {
        return None;
    }
    Some(std::slice::from_raw_parts(ptr.add(pos as usize), len as usize))
}

#[inline]
unsafe fn direct_slice_mut<'a>(
    env: JNIEnv,
    buf: jobject,
    pos: jint,
    len: jint,
) -> Option<&'a mut [u8]> {
    if buf.is_null() || pos < 0 || len < 0 {
        return None;
    }
    let ptr = get_direct_buffer_address(env, buf);
    if ptr.is_null() {
        return None;
    }
    let cap = get_direct_buffer_capacity(env, buf);
    let end = (pos as i64).checked_add(len as i64)?;
    if end > cap {
        return None;
    }
    Some(std::slice::from_raw_parts_mut(ptr.add(pos as usize), len as usize))
}

// ===========================================================================
// PcmBoundary + BitPerfectPcm
// ===========================================================================

#[no_mangle]
pub unsafe extern "system" fn Java_com_music_violence_playback_audio_NativeAudioDsp_pcmDecodeDirect(
    env: JNIEnv,
    _cls: jclass,
    input_buf: jobject,
    input_pos: jint,
    input_rem: jint,
    encoding: jint,
    dst_samples: jfloatArray,
    channels: jint,
    max_frames: jint,
) -> jint {
    if channels <= 0 || max_frames <= 0 {
        return 0;
    }
    let Some(src) = direct_slice(env, input_buf, input_pos, input_rem) else {
        return 0;
    };
    let Some(mut dst) = CriticalFloatSlice::new(env, dst_samples, false) else {
        return 0;
    };
    pcm::decode_pcm(
        src,
        encoding,
        dst.as_mut_slice(),
        channels as usize,
        max_frames as usize,
    ) as jint
}

#[no_mangle]
pub unsafe extern "system" fn Java_com_music_violence_playback_audio_NativeAudioDsp_pcmEncodeDirect(
    env: JNIEnv,
    _cls: jclass,
    src_samples: jfloatArray,
    start_frame: jint,
    encoding: jint,
    output_buf: jobject,
    output_pos: jint,
    output_rem: jint,
    channels: jint,
    frames_to_encode: jint,
) -> jint {
    if channels <= 0 || frames_to_encode <= 0 || start_frame < 0 {
        return 0;
    }
    let Some(dst) = direct_slice_mut(env, output_buf, output_pos, output_rem) else {
        return 0;
    };
    let Some(src) = CriticalFloatSlice::new(env, src_samples, true) else {
        return 0;
    };
    pcm::encode_pcm(
        src.as_slice(),
        start_frame as usize,
        encoding,
        dst,
        channels as usize,
        frames_to_encode as usize,
    ) as jint
}

#[no_mangle]
pub unsafe extern "system" fn Java_com_music_violence_playback_audio_NativeAudioDsp_bitPerfectConvertDirect(
    env: JNIEnv,
    _cls: jclass,
    input_buf: jobject,
    input_pos: jint,
    input_rem: jint,
    encoding: jint,
    channels: jint,
    output_bits: jint,
    output_buf: jobject,
    output_pos: jint,
    output_rem: jint,
) -> jlong {
    if channels <= 0 {
        return 1; // 0 frames, exact=true
    }
    let Some(src) = direct_slice(env, input_buf, input_pos, input_rem) else {
        return -1;
    };
    let Some(dst) = direct_slice_mut(env, output_buf, output_pos, output_rem) else {
        return -1;
    };
    let (frames, exact) = pcm::bitperfect_convert(src, encoding, channels as usize, output_bits, dst);
    ((frames as i64) << 1) | if exact { 1 } else { 0 }
}

// ===========================================================================
// EqualizerProcessor
// ===========================================================================

#[no_mangle]
pub unsafe extern "system" fn Java_com_music_violence_playback_audio_NativeAudioDsp_eqCreate(
    _env: JNIEnv,
    _cls: jclass,
) -> jlong {
    Box::into_raw(Box::new(EqualizerState::new())) as jlong
}

#[no_mangle]
pub unsafe extern "system" fn Java_com_music_violence_playback_audio_NativeAudioDsp_eqDestroy(
    _env: JNIEnv,
    _cls: jclass,
    handle: jlong,
) {
    if handle != 0 {
        drop(Box::from_raw(handle as *mut EqualizerState));
    }
}

#[no_mangle]
pub unsafe extern "system" fn Java_com_music_violence_playback_audio_NativeAudioDsp_eqConfigure(
    _env: JNIEnv,
    _cls: jclass,
    handle: jlong,
    sample_rate: jint,
    channels: jint,
) {
    if handle == 0 || channels <= 0 {
        return;
    }
    (&mut *(handle as *mut EqualizerState)).configure(sample_rate, channels as usize);
}

#[no_mangle]
pub unsafe extern "system" fn Java_com_music_violence_playback_audio_NativeAudioDsp_eqSetTarget(
    env: JNIEnv,
    _cls: jclass,
    handle: jlong,
    gains_arr: jfloatArray,
    qs_arr: jfloatArray,
    preamp_db: jfloat,
    balance: jfloat,
) {
    if handle == 0 || gains_arr.is_null() || qs_arr.is_null() {
        return;
    }
    let mut gains = [0.0f32; EQ_SLOTS];
    let mut qs = [0.707f32; EQ_SLOTS];
    let g_len = (get_array_length(env, gains_arr) as usize).min(EQ_SLOTS);
    let q_len = (get_array_length(env, qs_arr) as usize).min(EQ_SLOTS);
    get_float_array_region(env, gains_arr, 0, g_len as jint, gains.as_mut_ptr());
    get_float_array_region(env, qs_arr, 0, q_len as jint, qs.as_mut_ptr());
    (&mut *(handle as *mut EqualizerState)).set_target(&gains, &qs, preamp_db, balance);
}

#[no_mangle]
pub unsafe extern "system" fn Java_com_music_violence_playback_audio_NativeAudioDsp_eqFlush(
    _env: JNIEnv,
    _cls: jclass,
    handle: jlong,
) {
    if handle != 0 {
        (&mut *(handle as *mut EqualizerState)).flush();
    }
}

#[no_mangle]
pub unsafe extern "system" fn Java_com_music_violence_playback_audio_NativeAudioDsp_eqReset(
    _env: JNIEnv,
    _cls: jclass,
    handle: jlong,
) {
    if handle != 0 {
        (&mut *(handle as *mut EqualizerState)).reset();
    }
}

#[no_mangle]
pub unsafe extern "system" fn Java_com_music_violence_playback_audio_NativeAudioDsp_eqProcessF32(
    env: JNIEnv,
    _cls: jclass,
    handle: jlong,
    samples_arr: jfloatArray,
    frame_count: jint,
) -> jboolean {
    if handle == 0 || frame_count <= 0 {
        return JNI_FALSE;
    }
    let Some(mut samples) = CriticalFloatSlice::new(env, samples_arr, false) else {
        return JNI_FALSE;
    };
    let shaping = (&mut *(handle as *mut EqualizerState))
        .process_f32(samples.as_mut_slice(), frame_count as usize);
    if shaping { JNI_TRUE } else { JNI_FALSE }
}

#[no_mangle]
pub unsafe extern "system" fn Java_com_music_violence_playback_audio_NativeAudioDsp_eqProcessF32Limited(
    env: JNIEnv,
    _cls: jclass,
    handle: jlong,
    samples_arr: jfloatArray,
    frame_count: jint,
) -> jboolean {
    if handle == 0 || frame_count <= 0 {
        return JNI_FALSE;
    }
    let Some(mut samples) = CriticalFloatSlice::new(env, samples_arr, false) else {
        return JNI_FALSE;
    };
    let shaping = (&mut *(handle as *mut EqualizerState))
        .process_f32_limited(samples.as_mut_slice(), frame_count as usize);
    if shaping { JNI_TRUE } else { JNI_FALSE }
}

#[no_mangle]
pub unsafe extern "system" fn Java_com_music_violence_playback_audio_NativeAudioDsp_eqProcessI16Direct(
    env: JNIEnv,
    _cls: jclass,
    handle: jlong,
    in_buf: jobject,
    in_pos: jint,
    in_rem: jint,
    out_buf: jobject,
    out_pos: jint,
    out_rem: jint,
    frame_count: jint,
) {
    if handle == 0 || frame_count <= 0 {
        return;
    }
    let Some(src) = direct_slice(env, in_buf, in_pos, in_rem) else {
        return;
    };
    let Some(dst) = direct_slice_mut(env, out_buf, out_pos, out_rem) else {
        return;
    };
    (&mut *(handle as *mut EqualizerState)).process_i16(src, dst, frame_count as usize);
}

// ===========================================================================
// AutoEqProcessor
// ===========================================================================

#[no_mangle]
pub unsafe extern "system" fn Java_com_music_violence_playback_audio_NativeAudioDsp_autoEqCreate(
    _env: JNIEnv,
    _cls: jclass,
) -> jlong {
    Box::into_raw(Box::new(AutoEqState::new())) as jlong
}

#[no_mangle]
pub unsafe extern "system" fn Java_com_music_violence_playback_audio_NativeAudioDsp_autoEqDestroy(
    _env: JNIEnv,
    _cls: jclass,
    handle: jlong,
) {
    if handle != 0 {
        drop(Box::from_raw(handle as *mut AutoEqState));
    }
}

#[no_mangle]
pub unsafe extern "system" fn Java_com_music_violence_playback_audio_NativeAudioDsp_autoEqConfigure(
    _env: JNIEnv,
    _cls: jclass,
    handle: jlong,
    channels: jint,
    sample_rate: jint,
) {
    if handle != 0 && channels > 0 {
        (&mut *(handle as *mut AutoEqState)).configure(channels as usize, sample_rate);
    }
}

#[no_mangle]
pub unsafe extern "system" fn Java_com_music_violence_playback_audio_NativeAudioDsp_autoEqSetTarget(
    env: JNIEnv,
    _cls: jclass,
    handle: jlong,
    enabled: jboolean,
    count: jint,
    kinds_arr: jintArray,
    freqs_arr: jfloatArray,
    gains_arr: jfloatArray,
    qs_arr: jfloatArray,
    preamp_db: jfloat,
) {
    if handle == 0 {
        return;
    }
    let mut kinds = [0i32; AUTOEQ_MAX_FILTERS];
    let mut freqs = [1000.0f32; AUTOEQ_MAX_FILTERS];
    let mut gains = [0.0f32; AUTOEQ_MAX_FILTERS];
    let mut qs = [0.707f32; AUTOEQ_MAX_FILTERS];
    let n = (count.max(0) as usize).min(AUTOEQ_MAX_FILTERS);
    if n > 0 && !kinds_arr.is_null() && !freqs_arr.is_null() && !gains_arr.is_null() && !qs_arr.is_null() {
        get_int_array_region(env, kinds_arr, 0, n as jint, kinds.as_mut_ptr());
        get_float_array_region(env, freqs_arr, 0, n as jint, freqs.as_mut_ptr());
        get_float_array_region(env, gains_arr, 0, n as jint, gains.as_mut_ptr());
        get_float_array_region(env, qs_arr, 0, n as jint, qs.as_mut_ptr());
    }
    (&mut *(handle as *mut AutoEqState)).set_target(
        enabled != 0,
        n,
        &kinds,
        &freqs,
        &gains,
        &qs,
        preamp_db,
    );
}

#[no_mangle]
pub unsafe extern "system" fn Java_com_music_violence_playback_audio_NativeAudioDsp_autoEqReset(
    _env: JNIEnv,
    _cls: jclass,
    handle: jlong,
) {
    if handle != 0 {
        (&mut *(handle as *mut AutoEqState)).reset();
    }
}

#[no_mangle]
pub unsafe extern "system" fn Java_com_music_violence_playback_audio_NativeAudioDsp_autoEqProcessF32(
    env: JNIEnv,
    _cls: jclass,
    handle: jlong,
    samples_arr: jfloatArray,
    sample_count: jint,
) -> jboolean {
    if handle == 0 || sample_count <= 0 {
        return JNI_FALSE;
    }
    let Some(mut samples) = CriticalFloatSlice::new(env, samples_arr, false) else {
        return JNI_FALSE;
    };
    let st = &mut *(handle as *mut AutoEqState);
    st.process_f32(samples.as_mut_slice(), sample_count as usize);
    if st.is_shaping() { JNI_TRUE } else { JNI_FALSE }
}

// ===========================================================================
// CrossfeedProcessor
// ===========================================================================

#[no_mangle]
pub unsafe extern "system" fn Java_com_music_violence_playback_audio_NativeAudioDsp_crossfeedCreate(
    _env: JNIEnv,
    _cls: jclass,
) -> jlong {
    Box::into_raw(Box::new(CrossfeedState::new())) as jlong
}

#[no_mangle]
pub unsafe extern "system" fn Java_com_music_violence_playback_audio_NativeAudioDsp_crossfeedDestroy(
    _env: JNIEnv,
    _cls: jclass,
    handle: jlong,
) {
    if handle != 0 {
        drop(Box::from_raw(handle as *mut CrossfeedState));
    }
}

#[no_mangle]
pub unsafe extern "system" fn Java_com_music_violence_playback_audio_NativeAudioDsp_crossfeedConfigure(
    _env: JNIEnv,
    _cls: jclass,
    handle: jlong,
    channels: jint,
    sample_rate: jint,
) {
    if handle != 0 && channels > 0 {
        (&mut *(handle as *mut CrossfeedState)).configure(channels as usize, sample_rate);
    }
}

#[no_mangle]
pub unsafe extern "system" fn Java_com_music_violence_playback_audio_NativeAudioDsp_crossfeedSetParams(
    _env: JNIEnv,
    _cls: jclass,
    handle: jlong,
    enabled: jboolean,
    cutoff_hz: jfloat,
    level_db: jfloat,
    delay_us: jfloat,
) {
    if handle != 0 {
        (&mut *(handle as *mut CrossfeedState))
            .set_params(enabled != 0, cutoff_hz, level_db, delay_us);
    }
}

#[no_mangle]
pub unsafe extern "system" fn Java_com_music_violence_playback_audio_NativeAudioDsp_crossfeedReset(
    _env: JNIEnv,
    _cls: jclass,
    handle: jlong,
) {
    if handle != 0 {
        (&mut *(handle as *mut CrossfeedState)).reset();
    }
}

#[no_mangle]
pub unsafe extern "system" fn Java_com_music_violence_playback_audio_NativeAudioDsp_crossfeedProcessF32(
    env: JNIEnv,
    _cls: jclass,
    handle: jlong,
    samples_arr: jfloatArray,
    sample_count: jint,
) {
    if handle == 0 || sample_count <= 0 {
        return;
    }
    let Some(mut samples) = CriticalFloatSlice::new(env, samples_arr, false) else {
        return;
    };
    (&mut *(handle as *mut CrossfeedState))
        .process_f32(samples.as_mut_slice(), sample_count as usize);
}

// ===========================================================================
// SpatialAudioProcessor
// ===========================================================================

#[no_mangle]
pub unsafe extern "system" fn Java_com_music_violence_playback_audio_NativeAudioDsp_spatialCreate(
    _env: JNIEnv,
    _cls: jclass,
) -> jlong {
    Box::into_raw(Box::new(SpatialState::new())) as jlong
}

#[no_mangle]
pub unsafe extern "system" fn Java_com_music_violence_playback_audio_NativeAudioDsp_spatialDestroy(
    _env: JNIEnv,
    _cls: jclass,
    handle: jlong,
) {
    if handle != 0 {
        drop(Box::from_raw(handle as *mut SpatialState));
    }
}

#[no_mangle]
pub unsafe extern "system" fn Java_com_music_violence_playback_audio_NativeAudioDsp_spatialConfigure(
    _env: JNIEnv,
    _cls: jclass,
    handle: jlong,
    sample_rate: jint,
    channels: jint,
) {
    if handle != 0 && channels >= 0 {
        (&mut *(handle as *mut SpatialState)).configure(sample_rate, channels as usize);
    }
}

#[no_mangle]
pub unsafe extern "system" fn Java_com_music_violence_playback_audio_NativeAudioDsp_spatialFlush(
    _env: JNIEnv,
    _cls: jclass,
    handle: jlong,
) {
    if handle != 0 {
        (&mut *(handle as *mut SpatialState)).flush();
    }
}

#[no_mangle]
pub unsafe extern "system" fn Java_com_music_violence_playback_audio_NativeAudioDsp_spatialReset(
    _env: JNIEnv,
    _cls: jclass,
    handle: jlong,
) {
    if handle != 0 {
        (&mut *(handle as *mut SpatialState)).reset();
    }
}

#[no_mangle]
pub unsafe extern "system" fn Java_com_music_violence_playback_audio_NativeAudioDsp_spatialProcessF32(
    env: JNIEnv,
    _cls: jclass,
    handle: jlong,
    samples_arr: jfloatArray,
    frame_count: jint,
) {
    if handle == 0 || frame_count <= 0 {
        return;
    }
    let Some(mut samples) = CriticalFloatSlice::new(env, samples_arr, false) else {
        return;
    };
    (&mut *(handle as *mut SpatialState)).process_f32(samples.as_mut_slice(), frame_count as usize);
}

#[no_mangle]
pub unsafe extern "system" fn Java_com_music_violence_playback_audio_NativeAudioDsp_spatialProcessI16Direct(
    env: JNIEnv,
    _cls: jclass,
    handle: jlong,
    in_buf: jobject,
    in_pos: jint,
    in_rem: jint,
    out_buf: jobject,
    out_pos: jint,
    out_rem: jint,
    frame_count: jint,
) {
    if handle == 0 || frame_count <= 0 {
        return;
    }
    let Some(src) = direct_slice(env, in_buf, in_pos, in_rem) else {
        return;
    };
    let Some(dst) = direct_slice_mut(env, out_buf, out_pos, out_rem) else {
        return;
    };
    (&mut *(handle as *mut SpatialState)).process_i16(src, dst, frame_count as usize);
}

// ===========================================================================
// TransitionFilterProcessor
// ===========================================================================

#[no_mangle]
pub unsafe extern "system" fn Java_com_music_violence_playback_audio_NativeAudioDsp_transitionCreate(
    _env: JNIEnv,
    _cls: jclass,
) -> jlong {
    Box::into_raw(Box::new(TransitionFilterState::new())) as jlong
}

#[no_mangle]
pub unsafe extern "system" fn Java_com_music_violence_playback_audio_NativeAudioDsp_transitionDestroy(
    _env: JNIEnv,
    _cls: jclass,
    handle: jlong,
) {
    if handle != 0 {
        drop(Box::from_raw(handle as *mut TransitionFilterState));
    }
}

#[no_mangle]
pub unsafe extern "system" fn Java_com_music_violence_playback_audio_NativeAudioDsp_transitionConfigure(
    _env: JNIEnv,
    _cls: jclass,
    handle: jlong,
    sample_rate: jint,
    channels: jint,
    target_low_hz: jfloat,
    target_high_hz: jfloat,
    echo_gen: jint,
) {
    if handle != 0 && channels > 0 {
        (&mut *(handle as *mut TransitionFilterState)).configure(
            sample_rate,
            channels as usize,
            target_low_hz,
            target_high_hz,
            echo_gen,
        );
    }
}

#[no_mangle]
pub unsafe extern "system" fn Java_com_music_violence_playback_audio_NativeAudioDsp_transitionFlush(
    _env: JNIEnv,
    _cls: jclass,
    handle: jlong,
    target_low_hz: jfloat,
    target_high_hz: jfloat,
    echo_gen: jint,
) {
    if handle != 0 {
        (&mut *(handle as *mut TransitionFilterState))
            .flush(target_low_hz, target_high_hz, echo_gen);
    }
}

#[no_mangle]
pub unsafe extern "system" fn Java_com_music_violence_playback_audio_NativeAudioDsp_transitionReset(
    _env: JNIEnv,
    _cls: jclass,
    handle: jlong,
    echo_gen: jint,
) {
    if handle != 0 {
        (&mut *(handle as *mut TransitionFilterState)).reset(echo_gen);
    }
}

#[no_mangle]
pub unsafe extern "system" fn Java_com_music_violence_playback_audio_NativeAudioDsp_transitionProcessF32(
    env: JNIEnv,
    _cls: jclass,
    handle: jlong,
    samples_arr: jfloatArray,
    frame_count: jint,
    target_low_hz: jfloat,
    target_high_hz: jfloat,
    echo_engaged: jboolean,
    echo_send: jfloat,
    echo_dry: jfloat,
    echo_seconds: jfloat,
    echo_gen: jint,
) -> jboolean {
    if handle == 0 || frame_count <= 0 {
        return JNI_FALSE;
    }
    let Some(mut samples) = CriticalFloatSlice::new(env, samples_arr, false) else {
        return JNI_FALSE;
    };
    let filtering = (&mut *(handle as *mut TransitionFilterState)).process_f32(
        samples.as_mut_slice(),
        frame_count as usize,
        target_low_hz,
        target_high_hz,
        echo_engaged != 0,
        echo_send,
        echo_dry,
        echo_seconds,
        echo_gen,
    );
    if filtering { JNI_TRUE } else { JNI_FALSE }
}

#[no_mangle]
pub unsafe extern "system" fn Java_com_music_violence_playback_audio_NativeAudioDsp_transitionProcessI16Direct(
    env: JNIEnv,
    _cls: jclass,
    handle: jlong,
    in_buf: jobject,
    in_pos: jint,
    in_rem: jint,
    out_buf: jobject,
    out_pos: jint,
    out_rem: jint,
    frame_count: jint,
    target_low_hz: jfloat,
    target_high_hz: jfloat,
) -> jboolean {
    if handle == 0 || frame_count <= 0 {
        return JNI_FALSE;
    }
    let Some(src) = direct_slice(env, in_buf, in_pos, in_rem) else {
        return JNI_FALSE;
    };
    let Some(dst) = direct_slice_mut(env, out_buf, out_pos, out_rem) else {
        return JNI_FALSE;
    };
    let filtering = (&mut *(handle as *mut TransitionFilterState)).process_i16(
        src,
        dst,
        frame_count as usize,
        target_low_hz,
        target_high_hz,
    );
    if filtering { JNI_TRUE } else { JNI_FALSE }
}

// ===========================================================================
// LoudnessProcessor
// ===========================================================================

#[no_mangle]
pub unsafe extern "system" fn Java_com_music_violence_playback_audio_NativeAudioDsp_loudnessCreate(
    _env: JNIEnv,
    _cls: jclass,
) -> jlong {
    Box::into_raw(Box::new(LoudnessState::new())) as jlong
}

#[no_mangle]
pub unsafe extern "system" fn Java_com_music_violence_playback_audio_NativeAudioDsp_loudnessDestroy(
    _env: JNIEnv,
    _cls: jclass,
    handle: jlong,
) {
    if handle != 0 {
        drop(Box::from_raw(handle as *mut LoudnessState));
    }
}

#[no_mangle]
pub unsafe extern "system" fn Java_com_music_violence_playback_audio_NativeAudioDsp_loudnessConfigure(
    _env: JNIEnv,
    _cls: jclass,
    handle: jlong,
    sample_rate: jint,
    channels: jint,
) {
    if handle != 0 && channels > 0 {
        (&mut *(handle as *mut LoudnessState)).configure(sample_rate, channels as usize);
    }
}

#[no_mangle]
pub unsafe extern "system" fn Java_com_music_violence_playback_audio_NativeAudioDsp_loudnessFlush(
    _env: JNIEnv,
    _cls: jclass,
    handle: jlong,
) {
    if handle != 0 {
        (&mut *(handle as *mut LoudnessState)).flush();
    }
}

#[no_mangle]
pub unsafe extern "system" fn Java_com_music_violence_playback_audio_NativeAudioDsp_loudnessReset(
    _env: JNIEnv,
    _cls: jclass,
    handle: jlong,
) {
    if handle != 0 {
        (&mut *(handle as *mut LoudnessState)).reset();
    }
}

#[no_mangle]
pub unsafe extern "system" fn Java_com_music_violence_playback_audio_NativeAudioDsp_loudnessProcessF32(
    env: JNIEnv,
    _cls: jclass,
    handle: jlong,
    samples_arr: jfloatArray,
    frame_count: jint,
    target_gain: jfloat,
    target_trim: jfloat,
    hold_limiter: jboolean,
    snap: jboolean,
) {
    if handle == 0 || frame_count <= 0 {
        return;
    }
    let Some(mut samples) = CriticalFloatSlice::new(env, samples_arr, false) else {
        return;
    };
    (&mut *(handle as *mut LoudnessState)).process_f32(
        samples.as_mut_slice(),
        frame_count as usize,
        target_gain,
        target_trim,
        hold_limiter != 0,
        snap != 0,
    );
}

// ===========================================================================
// DacFormatConverter (Polyphase Kaiser-Sinc Resampler + TPDF Dither)
// ===========================================================================

#[no_mangle]
pub unsafe extern "system" fn Java_com_music_violence_playback_audio_NativeAudioDsp_dacCreate(
    _env: JNIEnv,
    _cls: jclass,
    encoding: jint,
    channels: jint,
    input_rate: jint,
    output_rate: jint,
    valid_bits: jint,
    container_bits: jint,
) -> jlong {
    if channels <= 0 || input_rate <= 0 || output_rate <= 0 {
        return 0;
    }
    match DacConverterState::new(
        encoding,
        channels as usize,
        input_rate as usize,
        output_rate as usize,
        valid_bits,
        container_bits,
    ) {
        Some(st) => Box::into_raw(Box::new(st)) as jlong,
        None => 0,
    }
}

#[no_mangle]
pub unsafe extern "system" fn Java_com_music_violence_playback_audio_NativeAudioDsp_dacDestroy(
    _env: JNIEnv,
    _cls: jclass,
    handle: jlong,
) {
    if handle != 0 {
        drop(Box::from_raw(handle as *mut DacConverterState));
    }
}

#[no_mangle]
pub unsafe extern "system" fn Java_com_music_violence_playback_audio_NativeAudioDsp_dacReset(
    _env: JNIEnv,
    _cls: jclass,
    handle: jlong,
) {
    if handle != 0 {
        (&mut *(handle as *mut DacConverterState)).reset();
    }
}

/// Returns packed `((in_bytes_consumed as u64) << 32) | (out_bytes_written as u64)`, or `-1` on error.
#[no_mangle]
pub unsafe extern "system" fn Java_com_music_violence_playback_audio_NativeAudioDsp_dacProcessDirect(
    env: JNIEnv,
    _cls: jclass,
    handle: jlong,
    in_buf: jobject,
    in_pos: jint,
    in_rem: jint,
    out_buf: jobject,
    out_pos: jint,
    out_rem: jint,
) -> jlong {
    if handle == 0 {
        return -1;
    }
    let Some(src) = direct_slice(env, in_buf, in_pos, in_rem) else {
        return -1;
    };
    let Some(dst) = direct_slice_mut(env, out_buf, out_pos, out_rem) else {
        return -1;
    };
    let (consumed, written) = (&mut *(handle as *mut DacConverterState)).process(src, dst);
    (((consumed as u64) << 32) | (written as u64 & 0xFFFF_FFFF)) as jlong
}

/// Returns packed `((drained as u64) << 62) | (out_bytes_written as u64)`, or `-1` on error.
#[no_mangle]
pub unsafe extern "system" fn Java_com_music_violence_playback_audio_NativeAudioDsp_dacDrainDirect(
    env: JNIEnv,
    _cls: jclass,
    handle: jlong,
    out_buf: jobject,
    out_pos: jint,
    out_rem: jint,
) -> jlong {
    if handle == 0 {
        return -1;
    }
    let Some(dst) = direct_slice_mut(env, out_buf, out_pos, out_rem) else {
        return -1;
    };
    let (drained, written) = (&mut *(handle as *mut DacConverterState)).drain(dst);
    ((if drained { 1u64 << 62 } else { 0u64 }) | (written as u64 & 0xFFFF_FFFF)) as jlong
}

// ===========================================================================
// VersionAudioAligner (RMS Energy Envelope + FFT Cross-Correlation)
// ===========================================================================

#[no_mangle]
pub unsafe extern "system" fn Java_com_music_violence_playback_audio_NativeAudioDsp_alignerEnergyEnvelope(
    env: JNIEnv,
    _cls: jclass,
    samples_arr: jfloatArray,
    sample_rate: jdouble,
    hop_ms: jdouble,
    win_ms: jdouble,
) -> jfloatArray {
    let env_vec = {
        let Some(samples) = CriticalFloatSlice::new(env, samples_arr, true) else {
            return new_float_array(env, 0);
        };
        aligner::compute_energy_envelope(samples.as_slice(), sample_rate, hop_ms, win_ms)
    };
    let out = new_float_array(env, env_vec.len() as jint);
    if !out.is_null() && !env_vec.is_empty() {
        set_float_array_region(env, out, 0, env_vec.len() as jint, env_vec.as_ptr());
    }
    out
}

#[no_mangle]
pub unsafe extern "system" fn Java_com_music_violence_playback_audio_NativeAudioDsp_alignerCrossCorrelate(
    env: JNIEnv,
    _cls: jclass,
    source_arr: jfloatArray,
    target_arr: jfloatArray,
    hop_ms: jdouble,
    max_lag_sec: jdouble,
) -> jdoubleArray {
    // Copy both float arrays cleanly before running FFT so no GC critical lock is held during FFT.
    let src_len = if source_arr.is_null() { 0 } else { get_array_length(env, source_arr).max(0) as usize };
    let tgt_len = if target_arr.is_null() { 0 } else { get_array_length(env, target_arr).max(0) as usize };
    let mut src = vec![0.0f32; src_len];
    let mut tgt = vec![0.0f32; tgt_len];
    if src_len > 0 {
        get_float_array_region(env, source_arr, 0, src_len as jint, src.as_mut_ptr());
    }
    if tgt_len > 0 {
        get_float_array_region(env, target_arr, 0, tgt_len as jint, tgt.as_mut_ptr());
    }
    let res = aligner::cross_correlate(&src, &tgt, hop_ms, max_lag_sec);
    let out = new_double_array(env, 4);
    if !out.is_null() {
        set_double_array_region(env, out, 0, 4, res.as_ptr());
    }
    out
}

// ===========================================================================
// SincRateConverter (DesktopRateConverter)
// ===========================================================================

#[no_mangle]
pub unsafe extern "system" fn Java_com_music_violence_playback_audio_NativeAudioDsp_sincCreate(
    _env: JNIEnv,
    _cls: jclass,
    from_rate: jint,
    to_rate: jint,
    channels: jint,
) -> jlong {
    if from_rate <= 0 || to_rate <= 0 || channels <= 0 {
        return 0;
    }
    match SincRateConverter::new(from_rate as usize, to_rate as usize, channels as usize) {
        Some(conv) => Box::into_raw(Box::new(conv)) as jlong,
        None => 0,
    }
}

#[no_mangle]
pub unsafe extern "system" fn Java_com_music_violence_playback_audio_NativeAudioDsp_sincDestroy(
    _env: JNIEnv,
    _cls: jclass,
    handle: jlong,
) {
    if handle != 0 {
        drop(Box::from_raw(handle as *mut SincRateConverter));
    }
}

#[no_mangle]
pub unsafe extern "system" fn Java_com_music_violence_playback_audio_NativeAudioDsp_sincMaxOutputSamples(
    _env: JNIEnv,
    _cls: jclass,
    handle: jlong,
    input_count: jint,
) -> jint {
    if handle == 0 || input_count < 0 {
        return 0;
    }
    (&*(handle as *const SincRateConverter)).max_output_samples(input_count as usize) as jint
}

#[no_mangle]
pub unsafe extern "system" fn Java_com_music_violence_playback_audio_NativeAudioDsp_sincProcess(
    env: JNIEnv,
    _cls: jclass,
    handle: jlong,
    input_arr: jfloatArray,
    input_count: jint,
    output_arr: jfloatArray,
) -> jint {
    if handle == 0 || input_arr.is_null() || output_arr.is_null() || input_count < 0 {
        return 0;
    }
    let in_len = get_array_length(env, input_arr).max(0) as usize;
    let copy_len = (input_count as usize).min(in_len);
    let conv = &mut *(handle as *mut SincRateConverter);
    if copy_len > 0 {
        let dst = conv.append_slice_mut(copy_len);
        if !dst.is_empty() {
            get_float_array_region(env, input_arr, 0, dst.len() as jint, dst.as_mut_ptr());
        }
    }
    let Some(mut out_slice) = CriticalFloatSlice::new(env, output_arr, false) else {
        return 0;
    };
    conv.render_available(out_slice.as_mut_slice()) as jint
}

// ===========================================================================
// WSOLA Best-Join Search (DesktopAudioSpeed)
// ===========================================================================

#[no_mangle]
pub unsafe extern "system" fn Java_com_music_violence_playback_audio_NativeAudioDsp_wsolaBestOffset(
    env: JNIEnv,
    _cls: jclass,
    tail_arr: jfloatArray,
    pending_arr: jfloatArray,
    pending_frames: jint,
    channels: jint,
    hop: jint,
    search: jint,
    from: jint,
    last_offset: jint,
) -> jint {
    if pending_frames <= 0 || channels <= 0 || hop <= 0 || search < 0 {
        return last_offset;
    }
    let Some(tail) = CriticalFloatSlice::new(env, tail_arr, true) else {
        return last_offset;
    };
    let Some(pending) = CriticalFloatSlice::new(env, pending_arr, true) else {
        return last_offset;
    };
    wsola_best_offset(
        tail.as_slice(),
        pending.as_slice(),
        pending_frames as usize,
        channels as usize,
        hop as usize,
        search,
        from,
        last_offset,
    )
}
