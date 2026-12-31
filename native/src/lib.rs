//! JNI bridge: tinyasr (speech -> text), tinytranslate (text -> text), polyg2p (English -> IPA).
//! Handles are raw pointers owned by Kotlin; each is used from one thread at a time.
mod live;

use jni::objects::{JFloatArray, JObject, JString};
use jni::sys::{jboolean, jint, jlong, jstring};
use jni::JNIEnv;
use std::sync::Arc;
use std::time::Instant;
use tinyasr::{Event, Models, Options, Session, Word};
use tinytranslate::{SharedCore, TranslateOptions, Translator};

struct Mt {
    tr: Translator,
    live: live::Live,
}

struct Asr {
    session: Session<'static>, // borrows from `_models`; declared first so it is dropped first
    _models: Arc<Models>,
}

fn text(env: &mut JNIEnv, s: &JString) -> String {
    env.get_string(s).map(Into::into).unwrap_or_default()
}

fn out(env: &mut JNIEnv, s: &str) -> jstring {
    env.new_string(s).map(|s| s.into_raw()).unwrap_or(std::ptr::null_mut())
}

fn fail(env: &mut JNIEnv, msg: String) -> jlong {
    let _ = env.throw_new("java/lang/IllegalStateException", msg);
    0
}

fn join(words: &[Word]) -> String {
    let mut s = String::new();
    for w in words {
        if !s.is_empty() && !w.join {
            s.push(' ');
        }
        s.push_str(&w.text);
    }
    s.replace(['\n', '\t'], " ")
}

/// One event per line: "C\t<final words>" or "P\t<words still open>".
fn encode(events: Vec<Event>) -> String {
    let mut s = String::new();
    for e in events {
        match e {
            Event::Commit(w) => s += &format!("C\t{}\n", join(&w)),
            Event::Partial { mut open, tail } => {
                open.extend(tail);
                s += &format!("P\t{}\n", join(&open));
            }
            Event::Replace(_) | Event::Eou { .. } => {}
        }
    }
    s
}

/// Give translation up to four of the fastest CPUs allowed by the current cpuset.
#[no_mangle]
pub extern "system" fn Java_app_tirgo_engine_Native_pinTranslationCores(_: JNIEnv, _: JObject) -> jint {
    unsafe {
        let mut allowed: libc::cpu_set_t = std::mem::zeroed();
        if libc::sched_getaffinity(0, std::mem::size_of_val(&allowed), &mut allowed) != 0 {
            return std::thread::available_parallelism().map(|n| n.get().min(4) as jint).unwrap_or(1);
        }
        let mut cores: Vec<(u32, usize)> = (0..64).filter(|&i| libc::CPU_ISSET(i, &allowed)).map(|i| {
            let cap = std::fs::read_to_string(format!("/sys/devices/system/cpu/cpu{i}/cpu_capacity"))
                .ok().and_then(|s| s.trim().parse::<u32>().ok()).unwrap_or(0);
            (cap, i)
        }).collect();
        cores.sort_unstable_by(|a, b| b.0.cmp(&a.0).then(a.1.cmp(&b.1)));
        let n = cores.len().min(4);
        if n == 0 { return 1; }
        if cores[0].0 == 0 { return n as jint; }
        let mut set: libc::cpu_set_t = std::mem::zeroed();
        for &(_, i) in cores.iter().take(n) { libc::CPU_SET(i, &mut set); }
        libc::sched_setaffinity(0, std::mem::size_of_val(&set), &set);
        n as jint
    }
}

/// Pins the calling thread (and threads it starts) to the big cores; returns how many there are.
#[no_mangle]
pub extern "system" fn Java_app_tirgo_engine_Native_pinBigCores(_: JNIEnv, _: JObject) -> jint {
    let caps: Vec<u32> = (0..64)
        .map_while(|i| std::fs::read_to_string(format!("/sys/devices/system/cpu/cpu{i}/cpu_capacity")).ok())
        .map(|s| s.trim().parse().unwrap_or(0))
        .collect();
    let max = caps.iter().copied().max().unwrap_or(0);
    if max == 0 {
        return 1;
    }
    let mut n = 0;
    unsafe {
        let mut set: libc::cpu_set_t = std::mem::zeroed();
        for (i, c) in caps.iter().enumerate() {
            if c * 10 >= max * 9 {
                libc::CPU_SET(i, &mut set);
                n += 1;
            }
        }
        libc::sched_setaffinity(0, std::mem::size_of_val(&set), &set);
    }
    n
}

#[no_mangle]
pub extern "system" fn Java_app_tirgo_engine_Native_asrLoad(
    mut env: JNIEnv, _: JObject, model: JString, vad: JString, threads: jint,
) -> jlong {
    let (m, v) = (text(&mut env, &model), text(&mut env, &vad));
    match Models::load_file(&m, &v) {
        Ok(mut models) => {
            models.set_threads(threads.max(1) as usize);
            Arc::into_raw(Arc::new(models)) as jlong
        }
        Err(e) => fail(&mut env, format!("{m}: {e}")),
    }
}

/// An open session keeps its own reference.
#[no_mangle]
pub extern "system" fn Java_app_tirgo_engine_Native_asrFree(_: JNIEnv, _: JObject, models: jlong) {
    unsafe { drop(Arc::from_raw(models as *const Models)) }
}

#[no_mangle]
pub extern "system" fn Java_app_tirgo_engine_Native_mtFree(_: JNIEnv, _: JObject, tr: jlong) {
    unsafe { drop(Box::from_raw(tr as *mut Mt)) }
}

#[no_mangle]
pub extern "system" fn Java_app_tirgo_engine_Native_asrOpen(
    mut env: JNIEnv, _: JObject, models: jlong, lang: JString, beam: jint,
) -> jlong {
    let lang = text(&mut env, &lang);
    let models = unsafe {
        Arc::increment_strong_count(models as *const Models);
        Arc::from_raw(models as *const Models)
    };
    let t0 = Instant::now();
    let opt = Options {
        clock: Some(Box::new(move || t0.elapsed().as_secs_f64())),
        beam: beam.max(1) as usize,
        ..Default::default()
    };
    // The Arc stored next to the session keeps the models alive and at a fixed address.
    let r: &'static Models = unsafe { &*Arc::as_ptr(&models) };
    match Session::new(r, &lang, opt) {
        Ok(session) => Box::into_raw(Box::new(Asr { session, _models: models })) as jlong,
        Err(e) => fail(&mut env, e),
    }
}

#[no_mangle]
pub extern "system" fn Java_app_tirgo_engine_Native_asrPush(
    mut env: JNIEnv, _: JObject, asr: jlong, pcm: JFloatArray, n: jint,
) -> jstring {
    let mut buf = vec![0f32; n.max(0) as usize];
    if env.get_float_array_region(&pcm, 0, &mut buf).is_err() {
        return std::ptr::null_mut();
    }
    let s = encode(unsafe { &mut *(asr as *mut Asr) }.session.push(&buf));
    out(&mut env, &s)
}

#[no_mangle]
pub extern "system" fn Java_app_tirgo_engine_Native_asrFinish(
    mut env: JNIEnv, _: JObject, asr: jlong,
) -> jstring {
    let mut a = unsafe { Box::from_raw(asr as *mut Asr) };
    let s = encode(a.session.finish());
    out(&mut env, &s)
}

#[no_mangle]
pub extern "system" fn Java_app_tirgo_engine_Native_mtCore(
    mut env: JNIEnv, _: JObject, path: JString,
) -> jlong {
    let p = text(&mut env, &path);
    match SharedCore::from_file(std::path::Path::new(&p)) {
        Ok(c) => Arc::into_raw(Arc::new(c)) as jlong,
        Err(e) => fail(&mut env, format!("{p}: {e}")),
    }
}

#[no_mangle]
pub extern "system" fn Java_app_tirgo_engine_Native_mtLoad(
    mut env: JNIEnv, _: JObject, core: jlong, dir: JString, src: JString, dst: JString, threads: jint,
) -> jlong {
    let (d, s, t) = (text(&mut env, &dir), text(&mut env, &src), text(&mut env, &dst));
    let core = unsafe {
        Arc::increment_strong_count(core as *const SharedCore);
        Arc::from_raw(core as *const SharedCore)
    };
    let f = |n: String| format!("{d}/{n}.ttpack");
    match Translator::load_with_core(core, f(s.clone()), f(format!("{s}_in")), f(t.clone()), f(format!("{t}_out"))) {
        Ok(mut tr) => {
            tr.set_threads(threads.max(1) as usize);
            Box::into_raw(Box::new(Mt { tr, live: Default::default() })) as jlong
        }
        Err(e) => fail(&mut env, e),
    }
}

#[no_mangle]
pub extern "system" fn Java_app_tirgo_engine_Native_mtTranslate(
    mut env: JNIEnv, _: JObject, tr: jlong, input: JString, beam: jint, ctrl: jint,
) -> jstring {
    let s = text(&mut env, &input);
    let opt = TranslateOptions { beam: beam.max(1) as usize, ctrl_mask: ctrl as u16, ..Default::default() };
    let r = unsafe { &*(tr as *const Mt) }.tr.translate_with_options(&s, opt);
    out(&mut env, &r)
}

/// The sentence's whole translation so far, and on the next line the part to say now.
#[no_mangle]
pub extern "system" fn Java_app_tirgo_engine_Native_mtLive(
    mut env: JNIEnv, _: JObject, tr: jlong, input: JString, fresh: jboolean, done: jboolean, ctrl: jint,
) -> jstring {
    let s = text(&mut env, &input);
    let m = unsafe { &mut *(tr as *mut Mt) };
    if fresh != 0 {
        m.live = Default::default();
    }
    let (whole, now) = m.live.update(&m.tr, &s, done != 0, ctrl as u16);
    out(&mut env, &format!("{}\n{}", whole.replace('\n', " "), now.replace('\n', " ")))
}

#[no_mangle]
pub extern "system" fn Java_app_tirgo_engine_Native_g2pLoad(
    mut env: JNIEnv, _: JObject, dir: JString,
) -> jlong {
    let d = text(&mut env, &dir);
    std::env::set_var("POLYG2P_EN_MODEL", "large"); // the model BlueV3 was trained with
    Box::into_raw(Box::new(polyg2p::G2p::new(Some(std::path::Path::new(&d))))) as jlong
}

#[no_mangle]
pub extern "system" fn Java_app_tirgo_engine_Native_g2p(
    mut env: JNIEnv, _: JObject, g: jlong, input: JString, lang: JString,
) -> jstring {
    let s = text(&mut env, &input);
    let l = text(&mut env, &lang);
    let Some(l) = polyg2p::Lang::parse(&l) else {
        fail(&mut env, format!("no phonemes for {l}"));
        return std::ptr::null_mut();
    };
    let r = unsafe { &*(g as *const polyg2p::G2p) }.phonemize(&s, l);
    out(&mut env, &r)
}

