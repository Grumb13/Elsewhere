//! Debug-only JNI bridge for Android API 29+, 64-bit ABIs. No JVM calls on frame delivery.
mod frames;
mod kernels;
mod panel;
use frames::Frames;
use std::collections::HashMap;
use std::ffi::c_void;
use std::ptr::null_mut;
use std::sync::{Arc, LazyLock, Mutex};
use std::sync::atomic::{AtomicI64, Ordering::Relaxed};

type Ptr = *mut c_void;
#[repr(C)]
struct Listener {
    context: Ptr,
    available: unsafe extern "C" fn(Ptr, Ptr),
}
#[link(name = "mediandk")]
extern "C" {
    fn AImageReader_newWithUsage(w: i32, h: i32, format: i32, usage: u64, max: i32, out: *mut Ptr) -> i32;
    fn AImageReader_getWindow(reader: Ptr, out: *mut Ptr) -> i32;
    fn AImageReader_setImageListener(reader: Ptr, listener: *mut Listener) -> i32;
    fn AImageReader_acquireLatestImage(reader: Ptr, out: *mut Ptr) -> i32;
    fn AImageReader_acquireLatestImageAsync(reader: Ptr, out: *mut Ptr, fence: *mut i32) -> i32;
    fn AImage_deleteAsync(image: Ptr, fence: i32);
    fn AImage_delete(image: Ptr);
    fn AImage_getTimestamp(image: Ptr, out: *mut i64) -> i32;
    fn AImageReader_delete(reader: Ptr);
}
#[link(name = "android")]
extern "C" {
    fn ANativeWindow_toSurface(env: Ptr, window: Ptr) -> Ptr;
}

extern "C" {
    fn clock_gettime(clock: i32, out: *mut [i64; 2]) -> i32; // 64-bit timespec only
}
/// CLOCK_MONOTONIC, the clock behind System.nanoTime().
fn now_ns() -> i64 {
    let mut t = [0; 2];
    unsafe { clock_gettime(1, &mut t) };
    t[0] * 1_000_000_000 + t[1]
}

struct Reader(Ptr);
// The NDK allows cross-thread reader calls. All access is serialized by Slot.reader.
unsafe impl Send for Reader {}
impl Drop for Reader {
    fn drop(&mut self) { unsafe { AImageReader_delete(self.0) } }
}
struct Slot {
    asynchronous: bool,
    fences: AtomicI64,
    reader: Mutex<Option<Reader>>,
    frames: AtomicI64,
    errors: AtomicI64,
    // Own lock: reading a report never waits for a buffer acquire.
    segment: Mutex<Frames>,
}
// Callback contexts are non-reused integer tokens, never pointers into freed storage.
static NEXT: AtomicI64 = AtomicI64::new(1);
static SLOTS: LazyLock<Mutex<HashMap<i64, Arc<Slot>>>> = LazyLock::new(Default::default);
fn lookup(id: i64) -> Option<Arc<Slot>> { SLOTS.lock().unwrap().get(&id).cloned() }

unsafe extern "C" fn available(context: Ptr, reader: Ptr) {
    let Some(slot) = lookup(context as i64) else { return };
    let guard = slot.reader.lock().unwrap();
    if guard.as_ref().map(|r| r.0) != Some(reader) { return }
    let mut image = null_mut();
    let mut fence = -1;
    let status = if slot.asynchronous {
        AImageReader_acquireLatestImageAsync(reader, &mut image, &mut fence)
    } else {
        AImageReader_acquireLatestImage(reader, &mut image)
    };
    match status {
        0 if !image.is_null() => {
            let mut made = 0;
            if AImage_getTimestamp(image, &mut made) != 0 { made = 0 }
            // No pixel access. Transfer the acquire fence to the queue as the release
            // fence; the producer must not reuse unfinished buffers. NDK owns it now.
            if fence >= 0 {
                AImage_deleteAsync(image, fence);
                slot.fences.fetch_add(1, Relaxed);
            } else {
                AImage_delete(image);
            }
            slot.frames.fetch_add(1, Relaxed);
            slot.segment.lock().unwrap().add(now_ns(), made);
        }
        -30001 => (), // NO_BUFFER_AVAILABLE after acquireLatest discarded stale frames.
        _ => { slot.errors.fetch_add(1, Relaxed); }
    }
}

/// # Safety
/// Takes only numbers; called by the JVM through JNI.
#[no_mangle]
pub unsafe extern "system" fn Java_dev_grumb13_hinter_lib_RustReader_open(_: Ptr, _: Ptr, w: i32, h: i32) -> i64 {
    create(w, h, false)
}

/// # Safety
/// Takes only numbers; called by the JVM through JNI.
#[no_mangle]
pub unsafe extern "system" fn Java_dev_grumb13_hinter_lib_RustReader_openAsync(_: Ptr, _: Ptr, w: i32, h: i32) -> i64 {
    create(w, h, true)
}

#[no_mangle]
pub extern "system" fn Java_dev_grumb13_hinter_lib_RustReader_fences(_: Ptr, _: Ptr, id: i64) -> i64 {
    lookup(id).map_or(-1, |s| s.fences.load(Relaxed))
}

unsafe fn create(w: i32, h: i32, asynchronous: bool) -> i64 {
    if w <= 0 || h <= 0 { return 0 }
    let mut raw = null_mut();
    // RGBA_8888, GPU_SAMPLED_IMAGE, two images, same as the Kotlin consumer.
    if AImageReader_newWithUsage(w, h, 1, 1 << 8, 2, &mut raw) != 0 || raw.is_null() { return 0 }
    let reader = Reader(raw);
    let id = NEXT.fetch_add(1, Relaxed);
    let mut listener = Listener { context: id as Ptr, available };
    if AImageReader_setImageListener(raw, &mut listener) != 0 { return 0 }
    SLOTS.lock().unwrap().insert(id, Arc::new(Slot {
        asynchronous, fences: AtomicI64::new(0),
        reader: Mutex::new(Some(reader)), frames: AtomicI64::new(0), errors: AtomicI64::new(0),
        segment: Mutex::new(Frames::new()),
    }));
    id
}

/// # Safety
/// Called by the JVM through JNI: `env` is the calling thread's valid JNIEnv.
#[no_mangle]
pub unsafe extern "system" fn Java_dev_grumb13_hinter_lib_RustReader_surface(env: Ptr, _: Ptr, id: i64) -> Ptr {
    let Some(slot) = lookup(id) else { return null_mut() };
    let guard = slot.reader.lock().unwrap();
    let Some(reader) = guard.as_ref() else { return null_mut() };
    let mut window = null_mut();
    // Borrowed from AImageReader; the Java Surface acquires its own reference.
    if AImageReader_getWindow(reader.0, &mut window) != 0 || window.is_null() { return null_mut() }
    ANativeWindow_toSurface(env, window)
}

#[no_mangle]
pub extern "system" fn Java_dev_grumb13_hinter_lib_RustReader_count(_: Ptr, _: Ptr, id: i64, errors: u8) -> i64 {
    lookup(id).map_or(-1, |s| if errors != 0 { s.errors.load(Relaxed) } else { s.frames.load(Relaxed) })
}

/// Pacing since the previous call (see FrameStats.snapshot), then starts a new segment.
///
/// # Safety
/// Called by the JVM through JNI: `env` is the calling thread's valid JNIEnv.
#[no_mangle]
pub unsafe extern "system" fn Java_dev_grumb13_hinter_lib_RustReader_segment(env: Ptr, _: Ptr, id: i64) -> Ptr {
    let Some(slot) = lookup(id) else { return null_mut() };
    let done = std::mem::replace(&mut *slot.segment.lock().unwrap(), Frames::new());
    kernels::longs(env, &done.snapshot())
}

#[no_mangle]
pub extern "system" fn Java_dev_grumb13_hinter_lib_RustReader_live(_: Ptr, _: Ptr) -> i32 {
    SLOTS.lock().unwrap().len() as i32
}

#[no_mangle]
pub extern "system" fn Java_dev_grumb13_hinter_lib_RustReader_close(_: Ptr, _: Ptr, id: i64) {
    let slot = SLOTS.lock().unwrap().remove(&id);
    if let Some(slot) = slot {
        // Wait for an in-flight acquire, then release BOTH locks before joining the NDK looper.
        let reader = slot.reader.lock().unwrap().take();
        drop(reader);
    }
}
