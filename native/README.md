# Elsewhere native engine

From 2.1.0 the standard release and lab variants ship the same Rust reader and hybrid panel for arm64-v8a and x86_64. The panel requires API 33 or later. Compat uses Kotlin and TextureView without any native libraries. Debug retains its panel opt-in. The experiment notes below describe earlier builds, not the current release configuration.

## Hybrid 4 experiment (supersedes the original configuration below)

The lab variant uses the hybrid panel and synchronous Rust drain for hidden displays, with TextureView and Kotlin setup fallbacks. Release stays on TextureView and Kotlin. While the view draws, stop submitting to the hidden layer. Prime it with the latest completed frame before revealing it, including when a static app never produces another frame. `HybridPanelTest.hiddenLayerSleepsAndResumesWithLastStillPicture` checks both the submission count and the displayed colour.

`EngineProbe` is opt-in. Run the instrumentation class with `-e engines h3,direct,direct,h3,draw,skip,skip,draw -e width 864 -e height 1923 -e ms 3000`. `draw` forces the former redundant submissions; `skip` exercises the new default. `direct` connects the virtual display straight to a separate SurfaceControl and is **test-only**, not the hybrid panel's normal layer mode. It checks PixelCopy and switches the live display to a Rust reader and back three times. It does not exercise panel geometry, transitions or Shizuku.

Android 17 emulator, two windows each: draw vs skip produced 231 vs 250 frames, 229 vs 0 hidden submissions, 7950 vs 7710 ms system busy time. At 720×1280 (2 s windows) the busy-time difference per produced frame was only ~1%. Direct vs h3 imported 166426 vs 192428–205429 KiB in SurfaceFlinger, but producer-inclusive process CPU rose from 941 to 1101 ms across both windows. These are synthetic system counters, not app PSS, presented FPS or phone battery results. Do not select the direct path from these figures alone.

Base f7fdef4, experiment/rust. No release .so. Android API 29+, arm64-v8a and x86_64. The display points to the existing TextureView when visible. When hidden, a Rust-owned NDK ImageReader drains RGBA buffers without inspecting pixels or calling Java each frame. Java owns the returned Surface. Retired registry tokens cannot be used to find the next reader. Close takes the reader after any current acquire, then drops it outside the lock so the NDK callback can finish. Kotlin ImageReader remains the setup fallback; it cannot recover from a native crash. Use `preferRust = false` in tests to force the reference path.

## Reproduction

Run from the lab worktree with `source ../env.sh` in Bash. `native/build.sh` expects the shared Rust targets aarch64-linux-android and x86_64-linux-android plus NDK 28.2.13676358. The local offline workaround needs the Maven mirror and init script in the shared cache (not committed):

```bash
./gradlew --offline -I ../../_tools-cache/caches/elsewhere-offline.init.gradle --max-workers=3 :app:assembleDebug :app:assembleDebugAndroidTest :app:testDebugUnitTest :app:lintDebug :app:lintRelease :app:assembleRelease -PsignReleaseWithDebug=true
```

Install both debug APKs on the emulator, turn off the bubble before instrumentation, then run in its Android shell:

```sh
am instrument -w dev.grumb13.elsewhere.debug.test/androidx.test.runner.AndroidJUnitRunner
logcat -d -s NativeLab:I
```

For an isolated run add `-e class dev.grumb13.hinter.NativeLabTest#sustainedDisplayKeepsDelivering` before the runner. Compare only logs from that run. The old Kotlin namespace is intentional.

## Emulator evidence — 2026-12-30

Android 17 x86_64, API 37. 450 JVM and 21 instrumentation tests passed; both lint reports empty. Last churn test: 100 cycles, fd 125 → 125, no live registry entries. Three concurrent consumers read 80 each on both paths. No crash log entries. This does not exclude long-term leaks.

Same 360×640 virtual display and animated Presentation, Kotlin/Rust/Rust/Kotlin, 500 ms settling after ≥3 frames, 5 s measured per window. Process CPU in ms (includes producer and instrumentation), PSS in KiB sampled after each window. First run in suite, two isolated runs. PSS baselines differ across processes.

| Run | CPU K/R/R/K | Frames K/R/R/K | PSS K/R/R/K |
|---|---|---|---|
| 1 | 451/398/393/412 | 300/300/300/300 | 82524/82700/82855/83131 |
| 2 | 423/388/422/413 | 300/300/301/300 | 44052/43832/43948/43075 |
| 3 | 439/393/373/421 | 300/300/300/300 | 43615/43767/43919/43274 |

Mean CPU 426.5 vs 394.5 ms (7.5% lower for Rust); zero reader errors. No clear memory saving. Fixed order, few runs and emulator scheduling limit inference. The separate 320×180 canvas benchmark was noisy: early median 49.5 vs 42 ms, latest 78.5 vs 83 ms excluding the first pair. Do not extrapolate to game FPS, power or ARM64.

Manual integration: Shizuku shell, ImmGame and Clock on separate 1440×3120 displays. Rust activation confirmed via NativeLab log and two reader threads. Repeated hide/reopen, five alternating selections and full-screen handoff preserved game PID 6406. Hidden 95 s averaged 29.8 buffers/s at requested 30. Elsewhere app process alone used 3.84 CPU seconds in a 46 s hidden window; PSS 100688 → 99144 KiB (no Kotlin control). Both displays briefly went OFF then immediately ON; not a sustained screen-off test. Visible panel was only ~16–18 fps in observed game windows, not a Rust measurement. After shutdown only display 0 remained and game mode was standard.

## Expanded lab — 31 instrumentation tests, 450 JVM tests, both lint reports clean

For real missing-library injection rebuild debug with `-PomitLabReader=true`, verify no reader .so, install and run only `-e missingReader true -e class dev.grumb13.hinter.ReaderStartupTest`. Negative control with library failed as intended; without it all three readers fell back and drained five frames each. Rebuild and reinstall normally before the full suite.

`NativeLabTest` compares a shared Kotlin worker, one Kotlin worker per reader, synchronous Rust (debug default) and asynchronous Rust (experiment only). All four drained 60 posts per reader at 1–3 readers. Canvas posts did not produce fences. The live display did: both async segments counted 183 fences each including warmup. No pixel access: the acquire fence is passed straight to AImage_deleteAsync. CPU results changed direction across runs; last sync/async/async/sync CPU ms 196/237/220/194. Keep sync as default. Normal Kotlin/Rust/Rust/Kotlin CPU ms 417/386/397/419 at 300 buffers each. Sixteen display resizes with surface replacement passed. Cold FD checks failed twice at 103 → 115. A sync-only Presentation warmup showed the increase before async work (103 → 116 → 115). With warm baseline the final suite reported 121 → 121 → 121, sync_file 0 → 0. No assertion threshold was raised.

`KernelTest` invokes bounded test-only Rust via JNI. Last full run, thread CPU ns per call (Kotlin / Rust): black sample 2087 / 1392; icon RGB filtering 3593 / 783; 360×640 opaque 2× downsampling 933953 / 223824. Exact pixel comparison on deterministic input. These exclude TextureView readback, HSV conversion and PNG encoding; the filter is compared to Kotlin loops, not Android GPU scaling. Debug/JIT variability especially high for the dark sample. FrameStats collected 600 frames in 14252 ns versus 4734 ns for batch Rust reduction of already paired timestamps. Not identical workloads: Kotlin tracks top gaps, Rust returns 13 numeric fields, neither times the full log format. Keep the UI unchanged. Phase-anchored deadlines skip past late slots; deterministic checks cover 15/30/45/60/90/120 Hz. Controlled live producer read 30/30 and 60/60, posting p95 33/17 ms, not physical presentation FPS. No game timing policy is changed.

## Kernels removed — 2026-12-30

`RustKernels` (black-frame check, icon colour) and the half-size preview are gone; the app uses Kotlin for all of it, and `LookAndroid.kt` is as in the base. They saved 1-2 µs on calls made rarely, at the price of more JNI where a native fault kills the app. The measurements above and below are kept as the reason. `KernelTest` still checks `frames.rs` and the deadline.

If `RustPanel` cannot open its image queue, `AppPanelView` shows the app in a TextureView instead (it stayed black before).

## Kernels wired into the debug UI and stability comparison (history, removed)

`RustKernels` now serves the black-frame check (`AppPanelView.hasPicture`) and icon colour (`LookAndroid.appColor`) in debug. A missing library or oversized input returns null and the Kotlin version runs; release always uses Kotlin. TextureView readback and HSV conversion stay in Android. This supersedes "Keep the UI unchanged" above for these two only. FrameStats stays in Kotlin (it already allocates nothing per frame, and the Rust batch lacks the top-gap log); half-size preview stays on the GPU path; pacing has no producer in the app to drive.

450 JVM and 34 instrumentation tests passed, lint empty. Four threads made 20,000 random parity checks of each wired kernel. Normal sustained display, K/R/R/K: 300 frames each, longest observed gap 27/26/25/23 ms, process allocation 256/96/96/288 KiB per 5 s, CPU 504/436/415/422 ms. With a thread allocating about 1 GiB/s (about 500 collections per 5 s), eight segments K/R/R/K/K/R/R/K: 300 frames each, longest gap 30/29/30/28/27/28/30/26 ms, no errors. So Rust allocated less, but delivery was equally stable. Gaps are polled every 4 ms, not presentation times.

Kernel time depends on ART compilation state. In the full suite black sample K/R was 1701/3059 ns (Rust slower, includes library setup differences); in six fresh processes K was 27.7–29.2 µs and R about 1.3 µs. Icon colour K/R was about 1.9/1.0 µs in the fresh processes. A native fault kills the whole app process, and no Kotlin fallback can catch it.

## Frame engine with pacing at the source

`frames.rs` is a port of `FrameStats.kt` including the five longest gaps; `reader.rs` feeds it in the frame callback (CLOCK_MONOTONIC arrival plus `AImage_getTimestamp`) without per-frame JVM calls or heap allocation. Kotlin opens, reads counters, takes a segment report and closes. `segment(id)` returns 33 numbers in the order documented at `FrameStats.snapshot` and starts over; `FrameStats.describe` writes the text for both backends. In debug, `changeSegment` appends that report to the existing "reader received" log line when the cap or screen state changes. Release has no reader statistics, as before, and its panel log text is unchanged. The panel's own FrameStats stays in Kotlin: its frames arrive in a TextureView callback, not in the Rust reader. This replaces the earlier batch reduction and its numbers.

Field-by-field parity: a fixed trace and 300 random traces with unknown, foreign and backward clocks. Three host tests with overflow checks: `rustc --edition 2021 --test -O -C overflow-checks=on native/frames.rs`.

Five isolated sustained runs with statistics active on both backends (10 windows each): median CPU K/R 422.5/396 ms, mean 424/415 ms including one 599 ms Rust outlier; process allocation 192–320 versus 96–192 KiB per 5 s. In the full suite the CPU means were equal (712/707 ms), so treat the saving as small and unproven. Under GC pressure (three isolated runs, 12 windows each) longest gaps were 27–44 versus 26–29 ms and delivery p95 averaged 7.3 versus 6.5 ms, with overlap: no clear stability difference on the emulator. FD count stayed 117 → 117 in churn and async tests.

Keep out of release pending ARM64 device testing, sustained screen-off, long runs and matched full-app A/B. Use a separately approved configurable phone profiler. Keep SurfaceView separate.
