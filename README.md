<p align="center">
  <img src="docs/banner.png" alt="Elsewhere — Live apps behind your screen" width="100%" />
</p>

<p align="center">
  <a href="https://github.com/Grumb13/Elsewhere/releases"><img src="https://img.shields.io/github/v/release/Grumb13/Elsewhere?color=82CBA4&label=Release&style=flat-square" alt="Latest Release" /></a>
  <a href="LICENSE"><img src="https://img.shields.io/badge/License-GPL--3.0--only-82CBA4?style=flat-square" alt="GPL-3.0-only License" /></a>
  <img src="https://img.shields.io/badge/Android-10%2B-3DDC84?style=flat-square" alt="Android 10+" />
  <a href="https://shizuku.rikka.app/"><img src="https://img.shields.io/badge/Requires-Shizuku-5C6BC0?style=flat-square" alt="Requires Shizuku" /></a>
</p>

# Elsewhere

Elsewhere keeps up to three Android apps or games in a floating sidebar. Hide a game while a battle plays out, reply to a message, then swipe in from the edge to check on it. On supported phones, **Awake** keeps the game running even with the screen off.

**[Download the APK](https://github.com/Grumb13/Elsewhere/releases/latest)** · [Getting started](#getting-started) · [What's new](CHANGELOG.md) · [Send feedback](#a-note-from-me)

You'll need **Android 10 or later** and **[Shizuku](https://shizuku.rikka.app/)**. You don't need root.

> **Tested phones:** I've tested Elsewhere on Android 17, mostly on a **Google Pixel 11 Pro XL** and briefly on a **Samsung Galaxy S25 Ultra with One UI 9**. Android 10 is the minimum, but I haven't tested Android 10–16 on a physical phone.

## Getting started

Choose **one APK** from the [latest release](https://github.com/Grumb13/Elsewhere/releases/latest):

| Android version on your device | Filename ending |
|---|---|
| 64-bit (ARM64 or x86_64) | `-arm64.apk` |
| 32-bit | `-arm32.apk` (no native libraries) |

Both APKs update the same app. Each has a matching `.sha256` checksum. If you use [Obtainium](https://github.com/ImranR98/Obtainium) or ShizuStore with a filename filter from before 2.2.0, update it to match the ending in the table. The standard APK became `-arm64.apk`, and `-compat.apk` became `-arm32.apk`.

To open your first app in the panel:

1. Install [Shizuku](https://shizuku.rikka.app/) and [start it](https://shizuku.rikka.app/guide/setup/). On Android 11 and later, you can use wireless debugging. On Android 10 without root, you'll need a computer.
2. Install the Elsewhere APK you chose.
3. Open Elsewhere and approve the Shizuku request. Elsewhere uses Shizuku to enable **Draw over other apps**.
4. On **Home**, check **Shizuku is running**, **Shizuku permission**, and **Draw over other apps**. Turn on **Show bubble** if it's off.
5. Tap **Add app** on **Home** and choose an app. It opens in the floating panel.
6. Tap **Hide**, then swipe in from the handle at the edge of the screen and tap the app's icon to return to it.

The **Show bubble** switch and the Quick Settings tile control the whole bubble. To put the panel away without stopping the apps, use **Hide** instead.

### Why does Elsewhere need Shizuku?

Each app in the bubble runs on its own virtual display. Android normally reserves moving running apps between displays, forwarding touches and keeping a display awake for system tools. Shizuku gives Elsewhere the shell access it needs for those operations.

## From full screen to the sidebar

If you're already using an app full screen, swipe in from the handle, tap **+**, then tap **Add** under **On screen now**. You can also search the picker or long-press an app to save it to **Favorites**.

*Both screenshot galleries show Elsewhere 2.2.0 Debug on the Android 17 emulator in dark mode. ImmGame is a test app. Tap any image to enlarge it.*

| Add the app on screen | Keep a game awake | Switch to another app |
|:---:|:---:|:---:|
| [![App picker showing On screen now and Add for ImmGame](docs/screenshots/app-picker.webp)](docs/screenshots/app-picker.webp) | [![ImmGame in the floating panel with Awake selected](docs/screenshots/awake.webp)](docs/screenshots/awake.webp) | [![Clock open with the game still in the sidebar](docs/screenshots/switch-apps.webp)](docs/screenshots/switch-apps.webp) |

Use the controls in the panel to manage the selected app:

- **Hide** puts the panel away and leaves the app running. **Close** stops the app. Tap **Full** to move it back to full screen.
- **Awake** is the moon button. Turn it on for the apps you want to keep running when you lock your phone. It uses extra battery, so you can leave it off for everything else.
- **App** opens settings just for that app. You can mute it while hidden, change the panel size or choose how it handles rotation. For landscape video, try **Fit to panel** or **Rotate within panel**.
- **Capture** takes a screenshot of the app in the panel.

## When several apps are running

**Home** shows the number of **Running apps**, the frames Elsewhere receives per second from each app, and any active limits. **Add app** appears when the bubble is ready and has fewer than three apps. If all three slots are full, use **Full** or **Close** on one app to make room. **Hide** keeps its slot.

The frame rate on Home isn't the number of frames your phone actually displays. In this example, the hidden game has a 30 fps limit, while Clock sends no new frames because nothing on its screen is changing:

| Running apps | Settings for one game | Defaults for all games |
|:---:|:---:|:---:|
| [![Home lists two running apps: Clock at 0 fps and ImmGame at its 30 fps limit](docs/screenshots/status.webp)](docs/screenshots/status.webp) | [![ImmGame menu with panel size, orientation, frame rate and sound controls](docs/screenshots/app-controls.webp)](docs/screenshots/app-controls.webp) | [![Performance settings with frame-rate limits for hidden games, another open game, screen off and heat](docs/screenshots/performance.webp)](docs/screenshots/performance.webp) |

If you play more than one game, you can give the one you're looking at priority. For example, set hidden games to **30 fps**, then drop them to **15 fps** while another game is open in the panel. You can also set separate limits for when the screen is off or the phone gets hot.

Frame-rate limits use Android's Game Mode on Android 13 and later. They only apply to apps Android recognizes as games, and some phones override them. On supported phones, you can also request **60 Hz** or **Steady performance** for the panel.

**Resolution in the bubble** lets a game draw fewer pixels at 80% or 75%. The change takes effect the next time you add the game. Elsewhere keeps apps at 100% if switching resolution would restart them. In full screen, Elsewhere removes its frame-rate limits and uses full resolution.

## Customize the sidebar and panel

In **Appearance**, choose which edge the handle sits on. If the handle is unlocked, you can also hold it and drag it up or down. The theme, colors, and transparency you choose here apply to the sidebar and panel. **Customize colors** changes single colors, and Elsewhere remembers them for each theme. Home and the settings screens have their own theme and accent under **Settings → App appearance**; by default they follow Android's light or dark mode.

## If something doesn't work

- **No Add app button?** Check that **Show bubble** is on, wait for startup to finish, and check whether three apps are already running.
- **Can't find On screen now?** Open the app you want in full screen first. In the picker, tap the sliders beside the search box and check that **On screen now** is enabled.
- **Black screen in media apps (known limitation).** I've seen some media apps show a black screen when playing video in Elsewhere's floating panel. Some streaming services block protected video on virtual displays. If this happens, tap **Full** to try watching in full screen instead.
- **An app stops when you lock the phone?** Check the moon for that app and **Tips for your phone** in Settings. On some phones Elsewhere needs a one-time *app streaming* association for the Shizuku shell to power the virtual display separately. If Android refuses it, Awake may be unavailable.

If something doesn't work on your phone, you're welcome to [send me a log with a device report](https://github.com/Grumb13/Elsewhere/issues/new?template=device_report.yml). Reports from other phones and Android versions are especially helpful.

## A note from me

I'm not a programmer or a software developer. I'm just a guy in my mid-thirties who started playing around with local AI and app development a few months ago.

Somewhere along the way, I started making apps for things I wanted to do in my own day-to-day life. Elsewhere is one of them. I wanted to be able to put a game away for a bit, use my phone for something else and come back to find the game still running.

I'm still learning as I go. I work on Elsewhere in my spare time, so I can't promise regular updates.

I'd love as much feedback as I can get. What do you use Elsewhere for? Which apps work well? What made you reach for the wrong button? [Open an issue](https://github.com/Grumb13/Elsewhere/issues/new/choose) and tell me. If you've already worked out a fix, [pull requests](https://github.com/Grumb13/Elsewhere/compare) are welcome too.

Even if a bug only happened once, tell me which app you were using, what you did just before it happened, and roughly when.

### Share a log safely

Elsewhere doesn't request internet access or send telemetry. Exported logs include device details and the names of apps you used in the bubble.

**Tap positions can reveal a PIN, password, or other text typed in the bubble.** **Log tap positions** is off by default, asks for confirmation, and switches off when the bubble stops. Avoid entering sensitive information while it's on.

If you're comfortable sharing a log, export it soon after the problem:

1. In **Settings**, turn off **Log tap positions** before exporting. This omits coordinates even for taps recorded while it was on.
2. Open **Logs** and tap **Export**.
3. Check that the file header says `tap positions left out`. Read the rest of the log before attaching it to a public issue. Turning logging off doesn't change files you already exported.

---

## Build from source

Use **JDK 21** and the **Android SDK** (`compileSdk = 37`). Set `ANDROID_HOME` to your SDK directory.

Debug, lab, and standard release builds include native libraries by default. To build them, use Linux x86-64 with Bash, Android NDK `28.2.13676358`, and stable Rust. Install the Rust targets, run the debug unit tests, and build the debug APK from the repository root:

```bash
rustup target add aarch64-linux-android x86_64-linux-android
./gradlew testDebugUnitTest
./gradlew assembleDebug
```

**Elsewhere Debug** (`dev.grumb13.elsewhere.debug`) installs alongside the release. To build it without Rust, run `./gradlew assembleDebug -PomitLabReader=true`. This flag also applies to lab builds, not to the standard release.

For local testing, choose one of these release builds signed with the debug key:

```bash
# Standard build with native libraries
./gradlew assembleRelease -PsignReleaseWithDebug=true

# Compatibility build without Rust or native libraries
./gradlew assembleCompat -PsignReleaseWithDebug=true
```

Both use `dev.grumb13.elsewhere`. A debug-signed APK can't update an installation signed with the official release key.

To sign with your own key, set `HINTER_RELEASE_KEYSTORE` to the keystore path, `HINTER_RELEASE_KEY_ALIAS` to the alias, and `HINTER_RELEASE_STORE_PASSWORD` and `HINTER_RELEASE_KEY_PASSWORD` to their respective passwords in your environment. Run `./gradlew assembleRelease` or `./gradlew assembleCompat` without the debug signing flag.

---

## License and attribution

Elsewhere is free and open-source software licensed under the **GNU General Public License v3.0 only (GPL-3.0-only)**. See [LICENSE](LICENSE) and [NOTICE](NOTICE).

Originally derived from [Extendroid](https://github.com/legendsayantan/Extendroid) by Sayantan Paul (`legendsayantan`), licensed under GPL-3.0, and extensively redesigned and rewritten into a standalone floating-sidebar application. Portions Copyright (C) 2025-2026 Sayantan Paul.
