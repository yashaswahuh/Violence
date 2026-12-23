//! Minimal JNI ABI bindings matching Android NDK `jni.h` (JNI 1.6+).
//! Zero external crate dependencies; function-table offsets verified directly
//! against NDK 27 `sysroot/usr/include/jni.h`.

#![allow(non_camel_case_types, non_snake_case, dead_code)]

use std::ffi::c_void;

pub type jboolean = u8;
pub type jbyte = i8;
pub type jint = i32;
pub type jlong = i64;
pub type jfloat = f32;
pub type jdouble = f64;
pub type jsize = jint;

pub type jobject = *mut c_void;
pub type jclass = jobject;
pub type jarray = jobject;
pub type jintArray = jarray;
pub type jfloatArray = jarray;
pub type jdoubleArray = jarray;

pub type JNIEnv = *const *const *const c_void;

pub const JNI_TRUE: jboolean = 1;
pub const JNI_FALSE: jboolean = 0;
pub const JNI_ABORT: jint = 2;

// Verified 0-based indices into `struct JNINativeInterface` (NDK 27 jni.h).
const IDX_GET_ARRAY_LENGTH: usize = 171;
const IDX_NEW_FLOAT_ARRAY: usize = 181;
const IDX_NEW_DOUBLE_ARRAY: usize = 182;
const IDX_GET_INT_ARRAY_REGION: usize = 203;
const IDX_GET_FLOAT_ARRAY_REGION: usize = 205;
const IDX_SET_FLOAT_ARRAY_REGION: usize = 213;
const IDX_SET_DOUBLE_ARRAY_REGION: usize = 214;
const IDX_GET_PRIMITIVE_ARRAY_CRITICAL: usize = 222;
const IDX_RELEASE_PRIMITIVE_ARRAY_CRITICAL: usize = 223;
const IDX_GET_DIRECT_BUFFER_ADDRESS: usize = 230;
const IDX_GET_DIRECT_BUFFER_CAPACITY: usize = 231;

#[inline(always)]
unsafe fn vtable_fn(env: JNIEnv, idx: usize) -> *const c_void {
    *(*env).add(idx)
}

#[inline]
pub unsafe fn get_array_length(env: JNIEnv, arr: jarray) -> jsize {
    let f: unsafe extern "system" fn(JNIEnv, jarray) -> jsize =
        std::mem::transmute(vtable_fn(env, IDX_GET_ARRAY_LENGTH));
    f(env, arr)
}

#[inline]
pub unsafe fn new_float_array(env: JNIEnv, len: jsize) -> jfloatArray {
    let f: unsafe extern "system" fn(JNIEnv, jsize) -> jfloatArray =
        std::mem::transmute(vtable_fn(env, IDX_NEW_FLOAT_ARRAY));
    f(env, len)
}

#[inline]
pub unsafe fn new_double_array(env: JNIEnv, len: jsize) -> jdoubleArray {
    let f: unsafe extern "system" fn(JNIEnv, jsize) -> jdoubleArray =
        std::mem::transmute(vtable_fn(env, IDX_NEW_DOUBLE_ARRAY));
    f(env, len)
}

#[inline]
pub unsafe fn get_int_array_region(
    env: JNIEnv,
    arr: jintArray,
    start: jsize,
    len: jsize,
    buf: *mut jint,
) {
    let f: unsafe extern "system" fn(JNIEnv, jintArray, jsize, jsize, *mut jint) =
        std::mem::transmute(vtable_fn(env, IDX_GET_INT_ARRAY_REGION));
    f(env, arr, start, len, buf);
}

#[inline]
pub unsafe fn get_float_array_region(
    env: JNIEnv,
    arr: jfloatArray,
    start: jsize,
    len: jsize,
    buf: *mut jfloat,
) {
    let f: unsafe extern "system" fn(JNIEnv, jfloatArray, jsize, jsize, *mut jfloat) =
        std::mem::transmute(vtable_fn(env, IDX_GET_FLOAT_ARRAY_REGION));
    f(env, arr, start, len, buf);
}

#[inline]
pub unsafe fn set_float_array_region(
    env: JNIEnv,
    arr: jfloatArray,
    start: jsize,
    len: jsize,
    buf: *const jfloat,
) {
    let f: unsafe extern "system" fn(JNIEnv, jfloatArray, jsize, jsize, *const jfloat) =
        std::mem::transmute(vtable_fn(env, IDX_SET_FLOAT_ARRAY_REGION));
    f(env, arr, start, len, buf);
}

#[inline]
pub unsafe fn set_double_array_region(
    env: JNIEnv,
    arr: jdoubleArray,
    start: jsize,
    len: jsize,
    buf: *const jdouble,
) {
    let f: unsafe extern "system" fn(JNIEnv, jdoubleArray, jsize, jsize, *const jdouble) =
        std::mem::transmute(vtable_fn(env, IDX_SET_DOUBLE_ARRAY_REGION));
    f(env, arr, start, len, buf);
}

#[inline]
pub unsafe fn get_primitive_array_critical(
    env: JNIEnv,
    arr: jarray,
    is_copy: *mut jboolean,
) -> *mut c_void {
    let f: unsafe extern "system" fn(JNIEnv, jarray, *mut jboolean) -> *mut c_void =
        std::mem::transmute(vtable_fn(env, IDX_GET_PRIMITIVE_ARRAY_CRITICAL));
    f(env, arr, is_copy)
}

#[inline]
pub unsafe fn release_primitive_array_critical(
    env: JNIEnv,
    arr: jarray,
    ptr: *mut c_void,
    mode: jint,
) {
    let f: unsafe extern "system" fn(JNIEnv, jarray, *mut c_void, jint) =
        std::mem::transmute(vtable_fn(env, IDX_RELEASE_PRIMITIVE_ARRAY_CRITICAL));
    f(env, arr, ptr, mode);
}

#[inline]
pub unsafe fn get_direct_buffer_address(env: JNIEnv, buf: jobject) -> *mut u8 {
    let f: unsafe extern "system" fn(JNIEnv, jobject) -> *mut c_void =
        std::mem::transmute(vtable_fn(env, IDX_GET_DIRECT_BUFFER_ADDRESS));
    f(env, buf) as *mut u8
}

#[inline]
pub unsafe fn get_direct_buffer_capacity(env: JNIEnv, buf: jobject) -> jlong {
    let f: unsafe extern "system" fn(JNIEnv, jobject) -> jlong =
        std::mem::transmute(vtable_fn(env, IDX_GET_DIRECT_BUFFER_CAPACITY));
    f(env, buf)
}

/// Pins a Java `float[]` via `GetPrimitiveArrayCritical` and releases it on drop.
pub struct CriticalFloatSlice {
    env: JNIEnv,
    arr: jfloatArray,
    ptr: *mut f32,
    len: usize,
    mode: jint,
}

impl CriticalFloatSlice {
    pub unsafe fn new(env: JNIEnv, arr: jfloatArray, read_only: bool) -> Option<Self> {
        if arr.is_null() {
            return None;
        }
        let len = get_array_length(env, arr);
        if len < 0 {
            return None;
        }
        let ptr = get_primitive_array_critical(env, arr, std::ptr::null_mut()) as *mut f32;
        if ptr.is_null() {
            return None;
        }
        Some(Self {
            env,
            arr,
            ptr,
            len: len as usize,
            mode: if read_only { JNI_ABORT } else { 0 },
        })
    }

    #[inline]
    pub fn as_slice(&self) -> &[f32] {
        unsafe { std::slice::from_raw_parts(self.ptr, self.len) }
    }

    #[inline]
    pub fn as_mut_slice(&mut self) -> &mut [f32] {
        unsafe { std::slice::from_raw_parts_mut(self.ptr, self.len) }
    }
}

impl Drop for CriticalFloatSlice {
    fn drop(&mut self) {
        unsafe {
            release_primitive_array_critical(self.env, self.arr, self.ptr as *mut c_void, self.mode);
        }
    }
}
