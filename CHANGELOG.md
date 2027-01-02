# Changelog

All notable changes to **Elsewhere** (formerly Hinter) are documented in this file.

## [2.3.0] (118) — 2027-01-02

- **App theme:** Home, Logs and the settings screens have their own theme and accent under Settings → App appearance. The default still follows Android, and the choice never changes the sidebar or panel.
- **Colors:** the sidebar, handle and panel colors can be changed one by one, including the plus button, badge, stripe and action labels. Each theme remembers its own colors, and **Reset colors** restores only the current theme. Existing custom colors move to the theme in use.
- **Awake:** the active button is now a filled capsule with a moon and a check mark, so it can be told apart without color. It uses the accent unless **Awake active** has its own color.

## [2.2.1] (117) — 2027-01-02

- **Awake:** the moon button under the panel is now green in every theme while Awake is on. It used the theme accent before, which could be white or a muted colour.
- **Recovery:** FPS limits and muted audio are restored more carefully after an interrupted or uncertain Android command. A game mode chosen outside Elsewhere is not overwritten.
- **Turning the bubble off:** Home shows when the bubble is stopping and ignores extra taps until it is done. Tap-position logging is withdrawn at once.
- **Screenshots and logs:** one screenshot is taken at a time, and a capture already accepted is still saved when the panel closes. A failed save no longer leaves an unfinished file behind.
- **Logs page:** an empty or invalid number of days disables Export and Clear instead of reusing the last value. 0 days only clears all logs. Clearing older logs keeps newer and unreadable entries.
- **Settings:** added a switch for measuring hitches in the panel, off by default, and a Ko-fi link.

## [2.2.0] (116) — 2027-01-01

- **Refined AMOLED:** the app follows Android’s light or dark theme independently of the floating panel. Dark mode uses a black background, neutral cards and softer green accents.
- **Home:** add an app directly when the bubble is ready and has a free slot. Home shows the app count and guidance when no apps are running.
- **Privacy:** logging tap positions now requires confirmation. The switch follows the actual setting when the bubble stops. Turn logging off before exporting to exclude positions.
- **Saving:** screenshots and logs no longer report success if Android fails to publish the file.
- **Settings:** grouped controls, clearer selection indicators and space above the navigation bar keep the last rows readable.
- **Downloads:** choose `-arm64.apk` for 64-bit Android (ARM64 or x86_64) or `-arm32.apk` for 32-bit Android (no native libraries). Both update the same app.
- **Maintenance:** cleaned up static analysis findings and updated layout checks.

## [2.1.0] (114) — 2027-01-01

- **Two APKs:** use the standard build on 64-bit ARM or x86 Android, or the compatibility build for the Kotlin reader and TextureView without native libraries. Both use the same Elsewhere app ID.
- **Hybrid rendering:** on Android 13 and later, the standard build can show a resting panel directly on a surface and switch rendering paths during motion. Hidden displays use a native reader when available.
- **Navigation:** Home, Appearance, Performance, Behavior and Settings now share one window with the navigation bar. Selected controls use glowing outlines in the theme accent.
- **Customization:** reorder apps by dragging, adjust handle position in Appearance and find OLED burn-in protection in Settings.
- **Recovery:** retain cleanup instructions when Android times out while changing audio, FPS or wake locks. Keep the wake-lock record when the boot count cannot be read. Distinguish task lookup failures from empty results in logs.
- **Panel stability:** use a finished frame when leaving direct rendering instead of waiting for the GPU on the UI thread. Allow outstanding buffer callbacks to finish during shutdown.
- **Privacy:** tap-position logging no longer stays enabled after a process restart.

## [2.0.0] (103) — 2026-12-25

- **Rebranded to Elsewhere (`dev.grumb13.elsewhere`):** Updated app identity, `applicationId`, UI strings, log/screenshot export filenames, and documentation. Because `applicationId` changed from `dev.grumb13.hinter` to `dev.grumb13.elsewhere`, existing Hinter users should install Elsewhere fresh and grant Shizuku/overlay permissions once.

## [1.9.0] (102) — 2026-12-22

### Android 17 / Target SDK 37
- Upgraded `targetSdk` from `36` to `37` (`minSdk = 29`, `compileSdk = 37`).
- Hardened `HiddenApiBypass` initialization in `HinterApplication` so refused exemptions or linkage errors are logged safely without blocking app startup.
- Replaced reflective `ActivityOptions` construction in `ActivityHelper` with public `ActivityOptions.makeBasic().setLaunchDisplayId(...)` APIs.
- Consolidated `ServiceManager`, `IActivityManager`, `IActivityTaskManager`, and `IWindowManager` lookups with scoped, documented `@SuppressLint("PrivateApi")` annotations and stricter legacy `moveTaskToBack(int): boolean` matching.
- Added `SdkCompatibilityTest` and `HinterApplicationTest`, and pinned `BottomNavigationLayoutTest` to `Display.DEFAULT_DISPLAY`.

### Stability, Frame Pacing & Freeze Prevention
- **ADD_R focus/PAUSING race fix (`ActivityHelper`)**: Moves a running full-screen task to its virtual display *before* bringing the underlying task forward (`UNDER_R`), preventing Display 0 focus loss / mid-`PAUSING` stalls during reparenting.
- **Hidden FPS cap debounce (`BubbleController`)**: Debounced the hidden 30 FPS Game Mode override to `1.5 s` (while keeping hidden-app mute at `200 ms`) so quick close/reopen cycles do not flap Game Mode or interrupt frame rhythm.
- **UI-thread & IPC optimizations (`BubbleController`)**: Cached `isGameApp(pkg)` to eliminate repeated synchronous `PackageManager` Binder IPCs on the main thread, and deduplicated in-flight `hideTransientBars` IPCs on `shellIo`.
- **Lifecycle & teardown hardening (`ExtendService`, `Prefs`, `DisplayHelper`, `RootService`)**: Guarded `ExtendService.onRootProcessLost` against stale disconnects, synchronized `Prefs.awakePackages` cache reads/writes, and wrapped display teardown / orientation-watch cleanup in `try/finally`.
- **Freeze diagnostics (`FrameStats`, `AppPanelView`, `ExpandedWindow`)**: Added trailing silence reporting (frozen at `park()` so close animations are excluded) and surface identity (`surface=0x...`), plus negotiated `hz=` in display creation logs, with zero extra polling or PII.

## [1.8.0] (99)
- Previous stable release (`targetSdk = 36`).
