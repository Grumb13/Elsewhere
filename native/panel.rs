//! Image queue of the hybrid panel. Java's ImageReader makes a new HardwareBuffer object for
//! every frame, and ART starts a garbage collection for each (it counts the whole picture).
//! Here Kotlin gets an address that stays the same per buffer, and keeps one object for each.
//! A new frame is announced through an eventfd, so no JVM call happens on frame delivery.
//!
//! While the panel rests ([rest]) no Kotlin runs per picture either: `available` puts it on the
//! layer itself. Whatever needs more than that goes back to Kotlin through the eventfd: a buffer
//! the screen process has not met yet, an error, no free image, and every [TIMES]th picture.
use crate::{now_ns, Ptr};
use std::collections::{HashMap, HashSet};
use std::ffi::c_char;
use std::fs::File;
use std::io::{Read, Write};
use std::os::fd::{AsRawFd, FromRawFd, IntoRawFd};
use std::ptr::null_mut;
use std::sync::{Arc, Condvar, LazyLock, Mutex};
use std::time::Duration;
use std::sync::atomic::{AtomicI64, Ordering::Relaxed};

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
    fn AImageReader_acquireNextImageAsync(reader: Ptr, out: *mut Ptr, fence: *mut i32) -> i32;
    fn AImageReader_delete(reader: Ptr);
    fn AImage_deleteAsync(image: Ptr, fence: i32);
    fn AImage_getTimestamp(image: Ptr, out: *mut i64) -> i32;
    fn AImage_getHardwareBuffer(image: Ptr, out: *mut Ptr) -> i32;
}
#[link(name = "android")]
extern "C" {
    fn ANativeWindow_toSurface(env: Ptr, window: Ptr) -> Ptr;
    fn AHardwareBuffer_toHardwareBuffer(env: Ptr, buffer: Ptr) -> Ptr;
    fn ASurfaceControl_release(layer: Ptr);
    fn ASurfaceTransaction_create() -> Ptr;
    fn ASurfaceTransaction_apply(t: Ptr);
    fn ASurfaceTransaction_delete(t: Ptr);
}
#[link(name = "dl")]
extern "C" { fn dlsym(handle: Ptr, name: *const c_char) -> Ptr; }
#[repr(C)]
struct PollFd { fd: i32, events: i16, revents: i16 }
type FromJava = unsafe extern "C" fn(Ptr, Ptr) -> Ptr; // Android 14
type Submit = unsafe extern "C" fn(Ptr, Ptr, Ptr, i32, Ptr, unsafe extern "C" fn(Ptr, i32)); // Android 16
static LAYERS: LazyLock<Option<(FromJava, Submit)>> = LazyLock::new(|| unsafe {
    let from = dlsym(null_mut(), c"ASurfaceControl_fromJava".as_ptr());
    let submit = dlsym(null_mut(), c"ASurfaceTransaction_setBufferWithRelease".as_ptr());
    if from.is_null() || submit.is_null() { return None }
    Some((std::mem::transmute::<Ptr, FromJava>(from), std::mem::transmute::<Ptr, Submit>(submit)))
});
extern "C" {
    fn eventfd(initial: u32, flags: i32) -> i32;
    fn fill(env: Ptr, out: Ptr, data: *const i64, n: i32) -> i32; // arrays.c
    fn poll(fds: *mut PollFd, n: u64, ms: i32) -> i32;
}
const NONBLOCK_CLOEXEC: i32 = 0o2000000 | 0o4000;
const NO_BUFFER: i32 = -30001;
const ALL_IN_USE: i32 = -30002;

/// At rest Kotlin gets every so many pictures, for the statistics: 5 s at 60 fps.
const TIMES: usize = 300;

/// An image somebody still needs: how many do, and the screen's fence for whoever draws next.
struct Held { users: i32, released: Option<File> }

/// A picture at rest. Counts as one user of its image.
struct Picture { image: usize, buffer: usize, made: i64, fence: Option<File>, shown: bool }
impl Picture {
    fn finished(&self) -> bool {
        let Some(f) = &self.fence else { return true };
        let mut p = PollFd { fd: f.as_raw_fd(), events: 1, revents: 0 };
        unsafe { poll(&mut p, 1, 0) > 0 && p.revents & 1 != 0 }
    }
}

/// The NDK reader and the images still needed. Images go first, then the reader.
struct Reader {
    raw: Ptr,
    held: HashMap<usize, Held>,
    acquired: i64,
    /// Buffers that may go to the layer, see Buffer.known in HybridPictureView.
    known: HashSet<usize>,
    layer: Ptr,
    resting: bool,
    /// The newest picture on the layer, and the one before, which is finished when this is not yet.
    now: Option<Picture>,
    before: Option<Picture>,
    /// For Kotlin's next look.
    pending: Option<Picture>,
    /// Ready and made time per picture at rest.
    times: Vec<i64>,
    sent: i64,
}
unsafe impl Send for Reader {} // all access is serialized by Panel.reader
impl Drop for Reader {
    fn drop(&mut self) {
        unsafe {
            if !self.layer.is_null() { ASurfaceControl_release(self.layer) }
            // On timeout abandon the entire queue. Never enqueue a still-owned image
            // individually with a fake -1 release fence. NDK delete reclaims outstanding images.
            AImageReader_delete(self.raw);
        }
    }
}
unsafe fn fence(fd: i32) -> Option<File> { (fd >= 0).then(|| File::from_raw_fd(fd)) }

impl Reader {
    /// The newest image, or null; 1 when a newer one waits for a free place; 1 on error.
    unsafe fn newest(&mut self, announced: &AtomicI64) -> (Ptr, i32, i64, i64) {
        let before = announced.load(Relaxed);
        let (mut image, mut fence): (Ptr, i32) = (null_mut(), -1);
        loop {
            let (mut newer, mut newer_fence) = (null_mut(), -1);
            match AImageReader_acquireNextImageAsync(self.raw, &mut newer, &mut newer_fence) {
                0 if !newer.is_null() => {
                    if !image.is_null() { AImage_deleteAsync(image, fence) }
                    (image, fence) = (newer, newer_fence);
                    self.acquired += 1;
                }
                NO_BUFFER => { self.acquired = self.acquired.max(before); return (image, fence, 0, 0) }
                // Said whenever every place is taken, also when nothing waits: only the count tells. One
                // not announced yet brings its own event.
                ALL_IN_USE => return (image, fence, (announced.load(Relaxed) > self.acquired) as i64, 0),
                _ => return (image, fence, 0, 1),
            }
        }
    }

    unsafe fn drop_user(&mut self, image: usize, released: Option<File>) {
        let Some(h) = self.held.get_mut(&image) else { return };
        if released.is_some() { h.released = released } // at most once, by the layer
        h.users -= 1;
        if h.users == 0 {
            let h = self.held.remove(&image).unwrap();
            AImage_deleteAsync(image as Ptr, h.released.map_or(-1, |f| f.into_raw_fd()))
        }
    }

    unsafe fn forget(&mut self, p: Option<Picture>) {
        if let Some(p) = p {
            // A skipped, unsubmitted picture still belongs to the producer until its fence signals.
            self.drop_user(p.image, if p.shown { None } else { p.fence });
        }
    }

    /// At rest: the newest picture straight to the layer. False when Kotlin must look.
    unsafe fn forward(&mut self, id: i64, announced: &AtomicI64) -> bool {
        let Some((_, submit)) = *LAYERS else { return false };
        let (image, fd, more, failed) = self.newest(announced);
        let (mut buffer, mut made) = (null_mut(), 0);
        if image.is_null() { return more == 0 && failed == 0 } // else: taken already, together with the one before
        if AImage_getHardwareBuffer(image, &mut buffer) != 0 || buffer.is_null() {
            AImage_deleteAsync(image, fd);
            return false;
        }
        if AImage_getTimestamp(image, &mut made) != 0 { made = 0 }
        let f = fence(fd);
        self.held.insert(image as usize, Held { users: 1, released: None });
        let mut p = Picture { image: image as usize, buffer: buffer as usize, made, fence: None, shown: false };
        let own = f.as_ref().map(|f| f.try_clone());
        if !self.known.contains(&p.buffer) || self.times.len() >= 2 * TIMES || matches!(own, Some(Err(_))) {
            p.fence = f;
            self.pending = Some(p);
            return false;
        }
        p.fence = own.and_then(|f| f.ok());
        p.shown = true;
        self.held.get_mut(&p.image).unwrap().users += 1; // the layer
        let t = ASurfaceTransaction_create();
        submit(t, self.layer, buffer, f.map_or(-1, |f| f.into_raw_fd()), Box::into_raw(Box::new((id, p.image))) as Ptr, released);
        ASurfaceTransaction_apply(t);
        ASurfaceTransaction_delete(t);
        self.sent += 1;
        self.times.extend([now_ns(), made]);
        // Preserve the last readable picture through a burst of unfinished GPU work.
        if let Some(previous) = self.now.replace(p) {
            if previous.finished() {
                let old = self.before.replace(previous);
                self.forget(old);
            } else {
                self.forget(Some(previous));
            }
        }
        more == 0 && failed == 0
    }
}

/// From the layer, on any thread: it does not show the picture any more.
unsafe extern "C" fn released(context: Ptr, fd: i32) {
    let (id, image) = *Box::from_raw(context as *mut (i64, usize));
    let f = fence(fd);
    if let Some(panel) = lookup(id) {
        panel.give_back(image, f);
    }
}
struct Panel { reader: Mutex<Option<Reader>>, drained: Condvar, event: File, announced: AtomicI64 }
impl Panel {
    unsafe fn give_back(&self, image: usize, f: Option<File>) {
        if let Some(reader) = self.reader.lock().unwrap().as_mut() {
            reader.drop_user(image, f);
            if reader.held.is_empty() { self.drained.notify_one() }
        }
    }
}
static NEXT: AtomicI64 = AtomicI64::new(1);
static PANELS: LazyLock<Mutex<HashMap<i64, Arc<Panel>>>> = LazyLock::new(Default::default);
fn lookup(id: i64) -> Option<Arc<Panel>> { PANELS.lock().unwrap().get(&id).cloned() }

unsafe extern "C" fn available(context: Ptr, _: Ptr) {
    let Some(p) = lookup(context as i64) else { return };
    p.announced.fetch_add(1, Relaxed);
    if let Some(r) = p.reader.lock().unwrap().as_mut() {
        if r.resting {
            if r.forward(context as i64, &p.announced) { return }
            r.resting = false;
        }
    }
    let _ = (&p.event).write(&1u64.to_ne_bytes());
}

#[no_mangle]
pub unsafe extern "system" fn Java_dev_grumb13_hinter_lib_RustPanel_open(_: Ptr, _: Ptr, w: i32, h: i32, usage: i64, max: i32) -> i64 {
    if w <= 0 || h <= 0 { return 0 }
    let fd = eventfd(0, NONBLOCK_CLOEXEC);
    if fd < 0 { return 0 }
    let event = File::from_raw_fd(fd);
    let mut raw = null_mut();
    if AImageReader_newWithUsage(w, h, 1, usage as u64, max, &mut raw) != 0 || raw.is_null() { return 0 }
    let reader = Reader {
        raw, held: HashMap::new(), acquired: 0, known: HashSet::new(), layer: null_mut(), resting: false,
        now: None, before: None, pending: None, times: Vec::with_capacity(2 * TIMES + 2), sent: 0,
    };
    let id = NEXT.fetch_add(1, Relaxed);
    let mut listener = Listener { context: id as Ptr, available };
    if AImageReader_setImageListener(raw, &mut listener) != 0 { return 0 }
    PANELS.lock().unwrap().insert(id, Arc::new(Panel { reader: Mutex::new(Some(reader)), drained: Condvar::new(), event, announced: AtomicI64::new(0) }));
    id
}

/// A file descriptor of its own, for the caller to close; -1 when closed.
#[no_mangle]
pub extern "system" fn Java_dev_grumb13_hinter_lib_RustPanel_events(_: Ptr, _: Ptr, id: i64) -> i32 {
    lookup(id).and_then(|p| p.event.try_clone().ok()).map_or(-1, |f| f.into_raw_fd())
}

#[no_mangle]
pub unsafe extern "system" fn Java_dev_grumb13_hinter_lib_RustPanel_surface(env: Ptr, _: Ptr, id: i64) -> Ptr {
    let Some(panel) = lookup(id) else { return null_mut() };
    let guard = panel.reader.lock().unwrap();
    let Some(reader) = guard.as_ref() else { return null_mut() };
    let mut window = null_mut();
    if AImageReader_getWindow(reader.raw, &mut window) != 0 || window.is_null() { return null_mut() }
    ANativeWindow_toSurface(env, window)
}

/// Fills [out] (made once by the caller, not per frame) with the newest image: [image or 0, buffer, timestamp, fence or -1, 1 when a newer one waits for
/// a free place, 1 on error, 1 when the layer has it already]. False once closed. The caller owns the image and the fence. Ends the rest.
#[no_mangle]
pub unsafe extern "system" fn Java_dev_grumb13_hinter_lib_RustPanel_next(env: Ptr, _: Ptr, id: i64, out: Ptr) -> bool {
    let Some(panel) = lookup(id) else { return false };
    let mut guard = panel.reader.lock().unwrap();
    let Some(reader) = guard.as_mut() else { return false };
    reader.resting = false;
    let _ = (&panel.event).read(&mut [0u8; 8]); // before looking, so nothing later is missed
    let (image, fence, more, failed) = reader.newest(&panel.announced);
    let pending = reader.pending.take();
    if image.is_null() {
        let p = pending.map_or([0, 0, 0, -1, more, failed, 0], |p| [
            p.image as i64, p.buffer as i64, p.made, p.fence.map_or(-1, |f| f.into_raw_fd()) as i64, more, failed, p.shown as i64
        ]);
        return fill(env, out, p.as_ptr(), 7) != 0;
    }
    reader.forget(pending);
    let (mut buffer, mut made) = (null_mut(), 0);
    if AImage_getHardwareBuffer(image, &mut buffer) != 0 || buffer.is_null() {
        AImage_deleteAsync(image, fence);
        return fill(env, out, [0, 0, 0, -1, more, 1, 0].as_ptr(), 7) != 0;
    }
    if AImage_getTimestamp(image, &mut made) != 0 { made = 0 }
    reader.held.insert(image as usize, Held { users: 1, released: None });
    fill(env, out, [image as i64, buffer as i64, made, fence as i64, more, failed, 0].as_ptr(), 7) != 0
}

/// The buffer may go to the layer from now on, or is not used any more.
#[no_mangle]
pub extern "system" fn Java_dev_grumb13_hinter_lib_RustPanel_known(_: Ptr, _: Ptr, id: i64, buffer: i64, yes: bool) {
    let Some(panel) = lookup(id) else { return };
    let mut guard = panel.reader.lock().unwrap();
    let Some(reader) = guard.as_mut() else { return };
    if yes { reader.known.insert(buffer as usize); } else { reader.known.remove(&(buffer as usize)); }
}

/// From now on pictures go to [layer] from here, after the finished [image] it shows now. The
/// caller keeps its own hold on that. False when this phone cannot, or when one waits already.
#[no_mangle]
pub unsafe extern "system" fn Java_dev_grumb13_hinter_lib_RustPanel_rest(env: Ptr, _: Ptr, id: i64, layer: Ptr, image: i64, buffer: i64, made: i64) -> bool {
    let Some((from_java, _)) = *LAYERS else { return false };
    let Some(panel) = lookup(id) else { return false };
    let mut guard = panel.reader.lock().unwrap();
    let Some(reader) = guard.as_mut() else { return false };
    if reader.pending.is_some() || panel.announced.load(Relaxed) > reader.acquired { return false }
    if reader.layer.is_null() { reader.layer = from_java(env, layer) }
    let Some(h) = reader.held.get_mut(&(image as usize)) else { return false };
    if reader.layer.is_null() { return false }
    h.users += 1;
    let (now, before) = (reader.now.take(), reader.before.take());
    reader.forget(now);
    reader.forget(before);
    reader.now = Some(Picture { image: image as usize, buffer: buffer as usize, made, fence: None, shown: true });
    reader.resting = true;
    true
}

/// Ends the rest. Fills [out] like [next] with the newest finished picture, which the layer has.
/// A newer one, not finished yet, comes with [next]. False when there is none.
#[no_mangle]
pub unsafe extern "system" fn Java_dev_grumb13_hinter_lib_RustPanel_wake(env: Ptr, _: Ptr, id: i64, out: Ptr) -> bool {
    let Some(panel) = lookup(id) else { return false };
    let mut guard = panel.reader.lock().unwrap();
    let Some(reader) = guard.as_mut() else { return false };
    reader.resting = false;
    let (Some(now), before) = (reader.now.take(), reader.before.take()) else { return false };
    let p = match before {
        Some(b) if !now.finished() => {
            if reader.pending.is_none() {
                reader.pending = Some(now);
                let _ = (&panel.event).write(&1u64.to_ne_bytes());
            } else { reader.forget(Some(now)) }
            b
        }
        b => { reader.forget(b); now }
    };
    if !p.finished() {
        if reader.pending.is_none() {
            reader.pending = Some(p);
            let _ = (&panel.event).write(&1u64.to_ne_bytes());
        } else { reader.forget(Some(p)) }
        return false;
    }
    fill(env, out, [p.image as i64, p.buffer as i64, p.made, -1, 0, 0, 1].as_ptr(), 7) != 0
}

/// Moves the ready and made time of each picture shown at rest to [out], room for TIMES pairs; how many pairs.
#[no_mangle]
pub unsafe extern "system" fn Java_dev_grumb13_hinter_lib_RustPanel_times(env: Ptr, _: Ptr, id: i64, out: Ptr) -> i32 {
    let Some(panel) = lookup(id) else { return 0 };
    let mut guard = panel.reader.lock().unwrap();
    let Some(reader) = guard.as_mut() else { return 0 };
    let n = reader.times.len();
    if n == 0 || fill(env, out, reader.times.as_ptr(), n as i32) == 0 { return 0 }
    reader.times.clear();
    n as i32 / 2
}

/// How many pictures went to the layer from here.
#[no_mangle]
pub extern "system" fn Java_dev_grumb13_hinter_lib_RustPanel_sent(_: Ptr, _: Ptr, id: i64) -> i64 {
    lookup(id).and_then(|p| p.reader.lock().unwrap().as_ref().map(|r| r.sent)).unwrap_or(0)
}

/// The Java object for the buffer of an image still held.
#[no_mangle]
pub unsafe extern "system" fn Java_dev_grumb13_hinter_lib_RustPanel_buffer(env: Ptr, _: Ptr, id: i64, image: i64) -> Ptr {
    let Some(panel) = lookup(id) else { return null_mut() };
    let guard = panel.reader.lock().unwrap();
    let Some(reader) = guard.as_ref() else { return null_mut() };
    if !reader.held.contains_key(&(image as usize)) { return null_mut() }
    let mut buffer = null_mut();
    if AImage_getHardwareBuffer(image as Ptr, &mut buffer) != 0 || buffer.is_null() { return null_mut() }
    AHardwareBuffer_toHardwareBuffer(env, buffer)
}

/// One user less. Takes the fence (or -1) in every case. An image of a closed reader is gone already.
#[no_mangle]
pub unsafe extern "system" fn Java_dev_grumb13_hinter_lib_RustPanel_giveBack(_: Ptr, _: Ptr, id: i64, image: i64, fd: i32) {
    let f = fence(fd);
    if let Some(panel) = lookup(id) {
        panel.give_back(image as usize, f);
    }
}

#[no_mangle]
pub extern "system" fn Java_dev_grumb13_hinter_lib_RustPanel_live(_: Ptr, _: Ptr) -> i32 {
    PANELS.lock().unwrap().len() as i32
}

/// Stop native submission before the detach transaction clears the layer.
#[no_mangle]
pub extern "system" fn Java_dev_grumb13_hinter_lib_RustPanel_stop(_: Ptr, _: Ptr, id: i64) {
    if let Some(panel) = lookup(id) {
        if let Some(r) = panel.reader.lock().unwrap().as_mut() { r.resting = false; }
    }
}

#[no_mangle]
pub extern "system" fn Java_dev_grumb13_hinter_lib_RustPanel_close(_: Ptr, _: Ptr, id: i64) {
    if let Some(panel) = lookup(id) {
        let mut guard = panel.reader.lock().unwrap();
        if let Some(r) = guard.as_mut() {
            r.resting = false;
            for picture in [r.pending.take(), r.now.take(), r.before.take()] {
                unsafe { r.forget(picture) }
            }
            // Only the reader thread closes a live queue. Keep the token reachable
            // for both layer callbacks and worker copies, releasing the mutex while waiting.
            let _drain = panel.drained.wait_timeout_while(guard, Duration::from_secs(1), |r| {
                r.as_ref().is_some_and(|r| !r.held.is_empty())
            }).unwrap();
        }
    }
    let panel = PANELS.lock().unwrap().remove(&id);
    if let Some(panel) = panel {
        // Release both locks before the NDK joins its own thread.
        let reader = panel.reader.lock().unwrap().take();
        drop(reader);
    }
}
