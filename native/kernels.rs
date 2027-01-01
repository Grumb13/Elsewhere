//! Number arrays for Java, and entries used only by KernelTest. No retained Java memory.
use super::{frames::Frames, Ptr, null_mut};
extern "C" {
    fn read_times(env: Ptr, a: Ptr, out: *mut i64, cap: i32) -> i32;
    fn report(env: Ptr, data: *const i64, n: i32) -> Ptr;
}

// First slot strictly after now. Absolute phase prevents drift and catch-up bursts.
#[no_mangle]
pub extern "system" fn Java_dev_grumb13_hinter_KernelTest_deadline(_: Ptr, _: Ptr, origin: i64, now: i64, hz: i32) -> i64 {
    if origin < 0 || now < origin || !(1..=240).contains(&hz) { return -1; }
    let hz = hz as u128;
    let slot = (now - origin) as u128 * hz / 1_000_000_000 + 1;
    i64::try_from(origin as u128 + (slot * 1_000_000_000).div_ceil(hz)).unwrap_or(-1)
}

// Test-only: replays (arrival, produced) pairs through the engine's own Frames.
#[no_mangle]
pub unsafe extern "system" fn Java_dev_grumb13_hinter_KernelTest_stats(env: Ptr, _: Ptr, a: Ptr) -> Ptr {
    let mut times = [0; 4096];
    let n = read_times(env, a, times.as_mut_ptr(), times.len() as i32);
    if n < 2 || n % 2 != 0 { return null_mut(); }
    let mut frames = Frames::new();
    for &[arrived, made] in times[..n as usize].as_chunks::<2>().0 { frames.add(arrived, made); }
    longs(env, &frames.snapshot())
}

pub unsafe fn longs(env: Ptr, values: &[i64]) -> Ptr {
    report(env, values.as_ptr(), values.len() as i32)
}
