# Phone remote

English · [Русский](README.ru.md)

An Android phone app that drives an NVIDIA SHIELD TV over the home Wi-Fi, together with the Shield
[helper](../shield/README.md#helper). Plain Java, no libraries, no account, no cloud: the phone talks to the
Shield and to nothing else.

| Folder | What it is |
|---|---|
| [`phone/`](phone/) | The phone app, `com.gathin.remote` ("Shield Remote"), Android 8.0 or newer |
| [`test/rc.py`](test/rc.py) | A paired test client for a computer: sends protocol lines and runs the protocol checks |
| [`../shield/helper/`](../shield/helper/) | The Shield end (`RemoteService`), in the same app as the volume-slider fix |

## What it does

- **Pad**: a flick moves the selection one step, a longer drag one step per stretch; a tap is OK, a long still
  press a long OK. Back, Home and the app switcher under it; rewind,
  play/pause and fast forward; power; the launcher's quick settings panel (in the screen's corner over an app).
- **Volume**: a capsule to drag, a mute button, and the phone's own volume keys while the remote is open. The
  level and where the sound goes (TV, Bluetooth, headphones) come from the Shield.
- **Apps**: the Shield's Home apps, in Home's order and with their banners; a tap opens the app on the TV.
- **Typing**: a text field that types into the app on the TV as a keyboard would. Characters with no key on
  Android's virtual keyboard map are dropped; in YouTube, which reads only key codes, other scripts go through
  YouTube's own search link instead.
- **Now Playing**: what plays on the TV as a strip with the cover, title and artist, a line to drag to seek,
  play/pause, and 10 s back and forward where the app on the TV allows seeking. Apps that offer seeking but ignore
  it (Plex) get the 10 s buttons as their own rewind and fast-forward keys, which skip by the app's own steps, and
  no line to drag. On the folded phone the strip opens under the pad, on the unfolded one under the apps. The
  remote's backdrop takes the cover's colours.
- **Lock-screen media card** while the TV plays or holds something paused: title, artist, cover, position, a
  seek line where allowed, play/pause, 10 s back and forward, previous and next; the phone's volume keys set the
  Shield's volume while it is up. Tapping it opens the remote over the lock screen; only typing asks to unlock.
- **Quick settings tiles**: Shield remote (opens the remote, over the lock screen too), Play/Pause, TV power.
- **Home-screen widgets**: a mini remote (the pad as a ring, back, home, volume, play/pause, 10 s back and
  forward) and a row of the Shield's apps; both resize, and the apps widget shows the last known list before
  the link is up.
- **In the background** the link stays up on the Shield's Wi-Fi with a slow keep-alive, so tiles, widgets and the
  media card answer at once. A press that finds the link down waits up to about 3 s for it, then gives up with
  two short buzzes.

The layout adapts to the screen: one column on a phone, the pad beside the app grid on a wide or unfolded screen.

## Build and install

On a computer with JDK 17 and the Android SDK (platform 34, build-tools 34.0.0):

    cd remote/phone
    ./gradlew assembleRelease
    adb install -r app/build/outputs/apk/release/app-release.apk

with the phone on USB debugging (or `adb pair` / `adb connect` over Wi-Fi). Gradle finds the SDK through
`ANDROID_HOME` or a `local.properties` with `sdk.dir=...` (gitignored). The APK is signed with your own debug key;
none is shipped.

On the Shield: [`shield/helper`](../shield/helper/) installed and its ADB key allowed
(`TV_HOST=<shield ip> shield/helper/install.sh`), and Network debugging left on.

After installing, on the phone:

- Allow notifications when asked (Android 13 and newer): the media card is a notification.
- Settings > Apps > Shield Remote > Battery > **Unrestricted**, or the system may stop the background link; the
  remote shows a hint while the exemption is missing.
- For the remote tile over the lock screen on Android 14 and newer, allow **Full screen notifications** for the app
  (`adb shell appops set com.gathin.remote USE_FULL_SCREEN_INTENT allow`). Without it the tile asks to unlock.
- Tiles: edit the quick settings panel and drag them in. Widgets: long-press the home screen > Widgets >
  Shield Remote.

## Pairing

1. On the TV: Launcher settings > **Pair phone remote** (the launcher's `phone_remote` key, on in the xiaomiao
   theme), or `TV_HOST=<shield ip> tools/tv.py 'am start -n com.gathin.boothelper/.PairActivity'`. The TV shows a
   six-digit code for one minute; five wrong tries close it.
2. Open the remote on the phone, on the same Wi-Fi. It finds the Shield by itself and asks for the code.

The phone then holds a random 32-byte secret, which never crosses the network again: each connection proves it
with an HMAC over a fresh number, and the Shield proves it knows the same secret in return.

## Protocol

Text lines over TCP port 7373, UTF-8, ending in `\n`. Each side ignores lines it does not know, so either may be
the newer version. The Shield opens with `hello NUMBER` (32 hex digits); the phone's first line must be `auth` or
`pair`, within 15 s.

From the phone:

| Line | Meaning |
|---|---|
| `auth ID SIGNATURE [NUMBER]` | Sign in. `ID` is the phone's id (16 to 64 hex digits), `SIGNATURE` the hex HMAC-SHA256 of the hello `NUMBER` with the pairing secret. With a `NUMBER` of its own, the phone asks the Shield to prove itself |
| `pair CODE ID NAME` | Pair with the code the TV shows; `ID` as above, `NAME` one word |
| `d CODE` / `u CODE` / `p CODE` | Key down, key up, press (down and up). `CODE` is an Android key code, 1 to 3 digits |
| `r CODE N` | The key held down: a repeat with repeat count `N` |
| `t BASE64` | Type this text (base64 of UTF-8) |
| `find BASE64` | Search for this text in the app in front, by its own search link (YouTube only) |
| `vol N` | Set the media volume to `N` (walked there with volume keys) |
| `mute` | The mute key |
| `settings` | Open the launcher's quick settings panel |
| `app PACKAGE` | Open an app from Home's list |
| `apps` | Ask for Home's apps |
| `icon PACKAGE` | Ask for an app's banner or icon |
| `art` | Ask for the cover of what plays |
| `seek MS` | Seek what plays to `MS` milliseconds (1 to 10 digits), where the session allows it |
| `slow N` | This connection's silence limit becomes `N` s, 15 to 120 (`slow 0`: back to 15) |
| `ping` | Keep-alive; answered with `pong` |

From the Shield:

| Line | Meaning |
|---|---|
| `hello NUMBER` | The number to sign |
| `ok` / `ok PROOF` | Signed in. `PROOF` is the hex HMAC-SHA256 of `shield NUMBER` with the same secret, sent when `auth` carried a number. A phone that has once seen a proof takes no bare `ok` again |
| `token SECRET` | After `pair`: the secret, base64 of 32 bytes |
| `no pairing` | Refused; the line closes |
| `vol LEVEL MAX MUTED OUTPUT` | The media volume; `MUTED` 0 or 1, `OUTPUT` `tv`, `bt` or `headphones`. Right after `ok` and on every change |
| `front PACKAGE` | The app in front; after `ok` and on every change |
| `focus PACKAGE` | The app Home's focus is on, `-` for a tile that is no app; after `ok` once known and on every change |
| `awake 1` / `awake 0` | The Shield is on (screensaver included) or asleep; after `ok` and on every change |
| `app PACKAGE LABEL` ... `apps-end` | Home's apps in Home's order, one line each, then the end |
| `apps-changed` | Home's apps changed: ask `apps` again |
| `icon PACKAGE KIND_PNG` | The picture as `b` (banner, 320 x 180) or `i` (icon, 180 x 180) followed by base64 PNG |
| `np none` | Nothing plays or is paused |
| `np STATE POS DUR SPEED PACKAGE TITLE ARTIST ART SEEK` | What plays: `STATE` `play` or `pause`; `POS` and `DUR` in ms (`DUR` 0 for a live stream); `SPEED` 0 while paused or buffering, so the phone moves the position on by itself; `TITLE` and `ARTIST` base64 of UTF-8, `-` when empty; `ART` a 10-hex hash of the cover or `-`; `SEEK` 1 when `seek` works, 2 when the app ignores `seek` but its rewind and fast-forward keys skip (Plex, or an app that let two seeks in a row go nowhere), 0 otherwise. Sent after `ok`, then only when something visible changes or the position drifts by more than 1.5 s, and once more 2 s after a `seek` |
| `art HASH JPEG_BASE64` / `art -` | The cover, at most 256 px, or none |
| `slow N` | The silence limit now in force |
| `pong` | The answer to `ping` |
| `no injector` / `ready` | Key presses stopped reaching the TV (ADB not reachable), and reach it again |

Timing and limits: the phone pings every 4 s with the remote on screen (every 40 s after a `slow 120` was
answered); the Shield drops a connection silent for 15 s (or the `slow` limit), the phone one silent for 12 s
(52 s while slow). A line from the phone is at most 6000 bytes (the first line, `auth` or `pair`: 400); the phone takes lines of up to 1 MiB. The Shield takes at most 8
connections, one per phone id: a phone that signs in again ends its older line. Keys a connection holds down are
let go when it ends.

`TV_HOST=<shield ip> remote/test/rc.py pair CODE` pairs a computer (its secret goes to `remote/test/pc.json`,
which is gitignored: keep it private), `rc.py send LINE...` sends lines and prints the answers, and `rc.py tests`
checks refusals, limits, junk lines, the state after `ok`, `np`, `art`, the Shield's proof and `slow` against a
live, paired Shield.

## Security model

- **Who may connect**: the Shield answers only addresses from private ranges (10/8, 172.16/12, 192.168/16) and
  itself. Anyone there can connect, but without a paired secret gets `no pairing`.
- **Who may pair**: only someone who can read the TV screen, within one minute of it being opened, with five
  guesses. The pairing screen is an exported activity, so another app on the TV can open it, but not read the code.
- **What a paired phone may do**: what the remote in the hand can do, plus typing, opening an app from Home's list
  and the launcher's settings panel. Lines are checked against fixed patterns before anything reaches the shell;
  no line runs a command of the phone's choosing.
- **Not encrypted**: after the HMAC sign-in, lines travel in plain text and are not signed one by one. Someone
  on the same network can read what you type (do not type passwords through it) and, on the path between phone
  and Shield, could inject lines into a live connection.
- **The helper holds an ADB key the TV allows**, so it can do what the ADB shell can. It runs fixed commands
  only; its `.Boot` receiver is exported without a permission, so any app on the TV can make it apply the slider
  fix again or change the order of the remote's row of apps, nothing more.
- **Network debugging stays on**: port 5555 is open to the network, in plain text, and each new device asks
  "Allow debugging?" on the TV. Answer only for your own.
- **Paired phones are never forgotten.** To drop them all, clear the helper's data
  (`TV_HOST=<shield ip> tools/tv.py 'pm clear com.gathin.boothelper'`): that also drops its ADB key, so allow it
  again on the next start, and pair the phones again.

## Limits

- Written for and tested with an NVIDIA SHIELD TV Pro (2019) on Android TV 11. The Shield end uses nothing
  NVIDIA-specific beyond what [shield/README.md](../shield/README.md) lists, but has not been tried on another
  TV or a newer Android version.
- Finding the Shield asks every address of the phone's Wi-Fi /24 on port 7373; a Shield outside that /24 is not
  found, and there is no field to type its address.
- The remote's words are English only.
- Volume is walked with key presses (the firmware lets no app set it). Where the sound goes to a TV over HDMI-CEC,
  Android has no number for the TV's level, and the remote counts the steps it sent instead.
- Typing reaches what a hardware keyboard could type; there is no virtual keyboard device.
- Without the battery exemption the background link, and with it the tiles, widgets and media card, may stop.
