//! Emulator-only, API 36+, one stationary panel per process. No managed callbacks per frame.
use std::{ffi::c_void, ptr::null_mut, sync::{Mutex, atomic::{AtomicI64, Ordering::SeqCst}}};
type P = *mut c_void;
type Submit = unsafe extern "C" fn(P, P, P, i32, P, unsafe extern "C" fn(P, i32));
#[repr(C)]
struct Listener { context: P, available: unsafe extern "C" fn(P, P) }
#[link(name="mediandk")]
extern "C" {
    fn AImageReader_newWithUsage(w:i32,h:i32,format:i32,usage:u64,max:i32,out:*mut P)->i32;
    fn AImageReader_getWindow(reader:P,out:*mut P)->i32;
    fn AImageReader_setImageListener(reader:P,listener:*mut Listener)->i32;
    fn AImageReader_acquireLatestImageAsync(reader:P,image:*mut P,fd:*mut i32)->i32;
    fn AImage_getHardwareBuffer(image:P,buffer:*mut P)->i32;
    fn AImage_deleteAsync(image:P,fd:i32);
    fn AImageReader_delete(reader:P);
}
#[link(name="android")]
extern "C" {
    fn ANativeWindow_toSurface(env:P,window:P)->P;
    fn ASurfaceControl_fromJava(env:P,layer:P)->P;
    fn ASurfaceControl_release(layer:P);
    fn ASurfaceTransaction_create()->P;
    fn ASurfaceTransaction_apply(t:P);
    fn ASurfaceTransaction_delete(t:P);
}
#[link(name="dl")]
extern "C" { fn dlsym(handle:P,name:*const u8)->P; }
struct Run { reader:usize, layer:usize, submit:Submit }
static RUN:Mutex<Option<Run>> = Mutex::new(None);
static SENT:AtomicI64=AtomicI64::new(0);
static HELD:AtomicI64=AtomicI64::new(0);
static ERRORS:AtomicI64=AtomicI64::new(0);
unsafe extern "C" fn release(image:P,fd:i32) {
    AImage_deleteAsync(image,fd);
    HELD.fetch_sub(1,SeqCst);
}
unsafe extern "C" fn available(_:P, reader:P) {
    let guard=RUN.lock().unwrap();
    let Some(run)=guard.as_ref() else { return };
    if run.reader != reader as usize {return}
    let (mut image,mut fd,mut buffer)=(null_mut(),-1,null_mut());
    match AImageReader_acquireLatestImageAsync(reader,&mut image,&mut fd) {
        -30001 => return,
        0 if !image.is_null()=>(),
        _=>{ERRORS.fetch_add(1,SeqCst);return}
    }
    if AImage_getHardwareBuffer(image,&mut buffer)!=0 || buffer.is_null() {
        AImage_deleteAsync(image,fd); ERRORS.fetch_add(1,SeqCst);return
    }
    let t=ASurfaceTransaction_create();
    HELD.fetch_add(1,SeqCst);
    (run.submit)(t,run.layer as P,buffer,fd,image,release);
    ASurfaceTransaction_apply(t);
    ASurfaceTransaction_delete(t);
    SENT.fetch_add(1,SeqCst);
}
#[no_mangle]
unsafe extern "system" fn Java_dev_grumb13_hinter_EngineProbe_start(env:P,_:P,layer:P,w:i32,h:i32)->P {
    let mut guard=RUN.lock().unwrap();
    let sym=dlsym(null_mut(),b"ASurfaceTransaction_setBufferWithRelease\0".as_ptr());
    if sym.is_null() || guard.is_some() || HELD.load(SeqCst)!=0 {return null_mut()}
    let mut r=null_mut();
    if AImageReader_newWithUsage(w,h,1,(1<<8)|(1<<11),4,&mut r)!=0 {return null_mut()}
    let mut window=null_mut();
    let mut listener=Listener{context:null_mut(),available};
    if AImageReader_getWindow(r,&mut window)!=0 || AImageReader_setImageListener(r,&mut listener)!=0 {
        drop(guard); AImageReader_delete(r); return null_mut()
    }
    let surface=ANativeWindow_toSurface(env,window);
    if surface.is_null(){drop(guard);AImageReader_delete(r);return null_mut()}
    SENT.store(0,SeqCst); ERRORS.store(0,SeqCst);
    *guard=Some(Run{reader:r as usize,layer:ASurfaceControl_fromJava(env,layer) as usize,submit:std::mem::transmute::<P,Submit>(sym)});
    surface
}
#[no_mangle]
extern "system" fn Java_dev_grumb13_hinter_EngineProbe_submitted(_:P,_:P)->i64 { SENT.load(SeqCst) }
#[no_mangle]
unsafe extern "system" fn Java_dev_grumb13_hinter_EngineProbe_stop(_:P,_:P)->i64 {
    let Some(run)=RUN.lock().unwrap().take() else {return -1};
    ASurfaceControl_release(run.layer as P);
    // Never delete a reader with callbacks still holding its images. Fail the probe instead.
    for _ in 0..200 {
        if HELD.load(SeqCst)==0 {AImageReader_delete(run.reader as P);return ERRORS.load(SeqCst)}
        std::thread::sleep(std::time::Duration::from_millis(5));
    }
    -2
}
