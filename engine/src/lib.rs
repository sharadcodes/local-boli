//! Functions behind `in.sharadraj.localboli.engine.Native`. Handles are boxed pointers owned by the Kotlin side, which makes
//! every call from one thread and frees each handle once.
pub mod core;

use crate::core::{Detector, Live, Recognizer};
use jni::objects::{JClass, JFloatArray, JString};
use jni::sys::{jboolean, jint, jlong, jstring};
use jni::JNIEnv;
use std::panic::{catch_unwind, AssertUnwindSafe};

type Res<T> = Result<T, String>;

/// Runs `f`; an error or panic becomes a Java RuntimeException.
fn guard<T: Default>(env: &mut JNIEnv, f: impl FnOnce(&mut JNIEnv) -> Res<T>) -> T {
    let r = catch_unwind(AssertUnwindSafe(|| f(env))).unwrap_or_else(|_| Err("recognition failed unexpectedly".into()));
    r.unwrap_or_else(|e| {
        if !env.exception_check().unwrap_or(true) {
            let _ = env.throw_new("java/lang/RuntimeException", e);
        }
        T::default()
    })
}

fn text(env: &mut JNIEnv, s: &JString) -> Res<String> {
    if s.is_null() {
        return Ok(String::new());
    }
    env.get_string(s).map(|s| s.into()).map_err(|e| e.to_string())
}

fn floats(env: &mut JNIEnv, a: &JFloatArray, n: jint) -> Res<Vec<f32>> {
    let mut v = vec![0f32; n.max(0) as usize];
    env.get_float_array_region(a, 0, &mut v).map_err(|e| e.to_string())?;
    Ok(v)
}

fn lines(s: &str) -> Vec<&str> {
    s.lines().map(str::trim).filter(|l| !l.is_empty()).collect()
}

/// A Java string, or null (with the exception pending) on failure.
fn give(env: &mut JNIEnv, f: impl FnOnce(&mut JNIEnv) -> Res<String>) -> jstring {
    guard(env, |env| {
        let s = f(env)?;
        env.new_string(s).map(|s| s.into_raw() as usize).map_err(|e| e.to_string())
    }) as jstring
}

/// # Safety: h is a live handle of type T, or 0.
unsafe fn at<'a, T>(h: jlong) -> Res<&'a mut T> {
    (h as *mut T).as_mut().ok_or_else(|| "engine is closed".to_string())
}
unsafe fn drop_at<T>(h: jlong) {
    if h != 0 {
        drop(Box::from_raw(h as *mut T));
    }
}

/// Pins the calling thread to the cores with at least `percent` of the fastest one's speed. Returns how many threads to
/// use on them (1 to 4).
#[no_mangle]
pub extern "system" fn Java_in_sharadraj_localboli_engine_Native_pinToFastCores(_: JNIEnv, _: JClass, percent: jint) -> jint {
    let caps: Vec<u32> = (0..64)
        .map_while(|i| std::fs::read_to_string(format!("/sys/devices/system/cpu/cpu{i}/cpu_capacity")).ok())
        .map(|s| s.trim().parse().unwrap_or(0))
        .collect();
    let max = caps.iter().copied().max().unwrap_or(0);
    if max == 0 {
        return 2;
    }
    let mut n = 0;
    // SAFETY: a plain bit set, filled by libc's own helpers with indices below 64.
    unsafe {
        let mut set: libc::cpu_set_t = std::mem::zeroed();
        for (i, c) in caps.iter().enumerate() {
            if c * 100 >= max * percent.clamp(1, 100) as u32 {
                libc::CPU_SET(i, &mut set);
                n += 1;
            }
        }
        libc::sched_setaffinity(0, std::mem::size_of_val(&set), &set);
    }
    n.clamp(1, 4)
}

#[no_mangle]
pub extern "system" fn Java_in_sharadraj_localboli_engine_Native_load(mut env: JNIEnv, _: JClass, asr: JString, vad: JString, para: JString, threads: jint) -> jlong {
    guard(&mut env, |env| {
        let (asr, vad, para) = (text(env, &asr)?, text(env, &vad)?, text(env, &para)?);
        let r = Recognizer::load(&asr, &vad, (!para.is_empty()).then_some(para.as_str()), threads.max(1) as usize)?;
        Ok(Box::into_raw(Box::new(r)) as jlong)
    })
}

#[no_mangle]
pub unsafe extern "system" fn Java_in_sharadraj_localboli_engine_Native_free(_: JNIEnv, _: JClass, h: jlong) {
    drop_at::<Recognizer>(h)
}

#[no_mangle]
pub unsafe extern "system" fn Java_in_sharadraj_localboli_engine_Native_transcribe(mut env: JNIEnv, _: JClass, h: jlong, pcm: JFloatArray, n: jint, lang: JString, phrases: JString) -> jstring {
    give(&mut env, |env| {
        let (pcm, lang, phrases) = (floats(env, &pcm, n)?, text(env, &lang)?, text(env, &phrases)?);
        at::<Recognizer>(h)?.transcribe(&pcm, &lang, &lines(&phrases))
    })
}

#[no_mangle]
pub unsafe extern "system" fn Java_in_sharadraj_localboli_engine_Native_liveNew(mut env: JNIEnv, _: JClass, h: jlong, lang: JString, low_cpu: jboolean, phrases: JString) -> jlong {
    guard(&mut env, |env| {
        let (lang, phrases) = (text(env, &lang)?, text(env, &phrases)?);
        let l = Live::new(at::<Recognizer>(h)?, &lang, low_cpu != 0, &lines(&phrases))?;
        Ok(Box::into_raw(Box::new(l)) as jlong)
    })
}

#[no_mangle]
pub unsafe extern "system" fn Java_in_sharadraj_localboli_engine_Native_livePush(mut env: JNIEnv, _: JClass, h: jlong, pcm: JFloatArray, n: jint) -> jstring {
    give(&mut env, |env| {
        let pcm = floats(env, &pcm, n)?;
        at::<Live>(h)?.push(&pcm)
    })
}

#[no_mangle]
pub unsafe extern "system" fn Java_in_sharadraj_localboli_engine_Native_liveFinish(mut env: JNIEnv, _: JClass, h: jlong) -> jstring {
    give(&mut env, |_| at::<Live>(h)?.finish())
}

#[no_mangle]
pub unsafe extern "system" fn Java_in_sharadraj_localboli_engine_Native_liveFree(_: JNIEnv, _: JClass, h: jlong) {
    drop_at::<Live>(h)
}

#[no_mangle]
pub extern "system" fn Java_in_sharadraj_localboli_engine_Native_lidLoad(mut env: JNIEnv, _: JClass, model: JString, vad: JString, threads: jint) -> jlong {
    guard(&mut env, |env| {
        let (model, vad) = (text(env, &model)?, text(env, &vad)?);
        Ok(Box::into_raw(Box::new(Detector::load(&model, &vad, threads.max(1) as usize)?)) as jlong)
    })
}

#[no_mangle]
pub unsafe extern "system" fn Java_in_sharadraj_localboli_engine_Native_lidFree(_: JNIEnv, _: JClass, h: jlong) {
    drop_at::<Detector>(h)
}

/// The languages of the loaded model, one per line.
#[no_mangle]
pub unsafe extern "system" fn Java_in_sharadraj_localboli_engine_Native_languages(mut env: JNIEnv, _: JClass, h: jlong) -> jstring {
    give(&mut env, |_| Ok(at::<Recognizer>(h)?.languages().join("\n")))
}

/// Whether the loaded model can show text while the user speaks.
#[no_mangle]
pub unsafe extern "system" fn Java_in_sharadraj_localboli_engine_Native_canStream(mut env: JNIEnv, _: JClass, h: jlong) -> jboolean {
    guard(&mut env, |_| Ok(at::<Recognizer>(h)?.can_stream() as jboolean))
}

/// The likeliest of the languages in `candidates` (one per line), or "" when there is no speech.
#[no_mangle]
pub unsafe extern "system" fn Java_in_sharadraj_localboli_engine_Native_lidDetect(mut env: JNIEnv, _: JClass, h: jlong, pcm: JFloatArray, n: jint, candidates: JString) -> jstring {
    give(&mut env, |env| {
        let (pcm, c) = (floats(env, &pcm, n)?, text(env, &candidates)?);
        Ok(at::<Detector>(h)?.detect(&pcm, &lines(&c)).map_or(String::new(), |(l, _)| l))
    })
}
