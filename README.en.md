# Mauselin

![Mauselin icon](docs/icon.png)

**Turn your Android phone into a bridge for your keyboard and mouse.**
Mauselin takes the keyboard and mouse plugged into your phone over OTG (USB)
and forwards them over **Bluetooth HID** to a tablet or another device, as if
they were connected directly to it. The phone can stay screen-off and locked
while you type on the tablet.

*[Versión en español](README.md)*

## The problem it solves

You have a keyboard and mouse on a single 2.4G USB receiver, a tablet you
want to type on, and a phone. Plugging the receiver into the tablet takes up
its port (which you may need for charging) or is simply impractical.
Mauselin leaves the receiver in the phone and presents the phone to the
tablet as a Bluetooth input device (keyboard + mouse) with its own identity:
"Mauselin".

No app did exactly this: capture a physical HID over OTG on the phone —
without Android taking it over and without the cursor showing on the phone's
screen — and forward it over Bluetooth HID with the screen off. Mauselin was
built for that.

## How it works

```
Keyboard + mouse ── 2.4G receiver ── OTG ──► Phone (Mauselin)
                                               │  Shizuku reader (shell uid)
                                               │  reads /dev/input and grabs
                                               │  the receiver exclusively
                                               │  (EVIOCGRAB): Android stops
                                               │  seeing it, no local cursor
                                               ▼
                                         Bluetooth HID ──► Tablet
```

1. **Capture**: a reader running with shell privileges via
   [Shizuku](https://shizuku.rikka.app/) reads raw events from `/dev/input`
   and grabs the receiver's nodes exclusively (`EVIOCGRAB`). That is why the
   mouse never appears on the phone's screen and keys don't act on it.
2. **Fast path**: events travel to the bridge over a binary local socket
   with `TCP_NODELAY`, no queues, no waits; mouse movements that already
   arrived are coalesced into one report without adding latency.
3. **Bluetooth HID**: the phone advertises itself as an input device named
   "Mauselin" (classic HID profile) with tuned QoS so the link doesn't fall
   asleep between reports. The tablet sees it as an "input device" and
   receives keyboard and mouse as if they were its own.
4. **Screen off**: foreground service + partial wake lock and unrestricted
   battery; the bridge stays alive with the phone locked.

## Requirements

- Android 9 (API 28) or newer phone with **USB OTG (host)** and Bluetooth.
- [Shizuku](https://shizuku.rikka.app/) installed and running on the phone
  (started via wireless debugging or USB cable; no root).
- USB keyboard and/or mouse, or a 2.4G receiver serving both.
- A Bluetooth target that accepts HID input devices (tablet, another
  phone, computer…).
- Bluetooth and notification permissions; unrestricted battery for Mauselin
  if you want screen-off use.

## Install

1. Download [Mauselin-2.2.apk](https://github.com/CalebDicta/Mauselin/releases/download/v2.2/Mauselin-2.2.apk)
   from the v2.2 Release (if not created yet, see [DESCARGA.md](DESCARGA.md);
or build it, see below)
   and install it on the phone.
2. Install Shizuku and start it (wireless debugging or USB cable).
3. Open Mauselin and tap **"Authorize Mauselin in Shizuku"** if asked;
   accept in Shizuku's dialog.

## Use

1. Plug the keyboard/mouse receiver into the phone over OTG.
2. In Mauselin pick the tablet as target (pair over Bluetooth first if
   needed; the tablet should see "Mauselin" as an input device).
3. Tap **"Start connection"**. The Shizuku card should show: running ·
   authorized · reader connected · receiver grabbed exclusively. The
   cursor stops appearing on the phone.
4. Turn the phone screen off and lock it. Type and move the mouse on the
   tablet.
5. To finish, tap **"Stop"**: the receiver is released back to the phone.

## Honest limits

- **Shizuku is required**: without the shell-privileged reader, Android
  takes over the keyboard/mouse and screen-off capture is impossible. If
  the phone reboots, Shizuku must be started again.
- **Bluetooth version is hardware**: it cannot be raised in software.
  Mauselin tunes the HID link QoS so it doesn't sleep, but the physical
  latency receiver → OTG → Bluetooth → target always exists. The goal is
  that you don't notice it.
- Android does not allow changing the Bluetooth device class (CoD): some
  targets may show a phone icon even though it works as keyboard/mouse.
  Cosmetic only.
- Really tested on a Galaxy S22 (phone) with a Galaxy Tab S9 FE (target).
  Other devices may behave differently depending on their Android skin; if
  something fails, Mauselin's screen tells you which link it is (Shizuku,
  authorization, reader, or grab).
- Mauselin only reads your keyboard and mouse events. It does not read your
  screen or send anything to the internet; the only socket is local
  (127.0.0.1) between the reader and the app.

## Build from source

No Gradle: `aapt2 + javac + d8 + zipalign + apksigner`, with PC tests run by
the script itself.

```bash
export JAVA_HOME=/path/to/jdk17
export ANDROID_SDK_ROOT=/path/to/android-sdk   # build-tools 34.0.0, platform 34
export MAUSELIN_KS_PASS='your-keystore-password'
./build.sh
```

You also need `clang` (for the `EVIOCGRAB` native lib, arm64 and x86_64)
and `zip`/`unzip`. The official Shizuku 13.1.5 library is in `libs/` (AAR
from Maven Central). If `mauselin.keystore` does not exist, the script
creates one with your password; **never commit your keystore** (already in
`.gitignore`).

## Layout

- `src/` — Java source (HID bridge, Shizuku reader, fast protocol).
- `jni/` — minimal native code for `EVIOCGRAB` and direct reads.
- `res/` — resources and icon (mouse wired to a Bluetooth receiver).
- `tests/` — logic tests that run on PC inside `build.sh`.
- `libs/` — Shizuku API 13.1.5 (official).
- `release/` — signed 2.2 APK.

## License

[MIT](LICENSE). Use it, improve it, share it.

---

Made by **Caleb** — because it didn't exist and it was needed.
