# NVIDIA Shield companions

English · [Русский](README.ru.md)

Three small apps and a few scripts that go with the launcher and the [xiaomiao theme](../themes/README.md#xiaomiao)
on an NVIDIA SHIELD TV. They were written and tested on a SHIELD TV Pro (2019, `mdarcy`) on Android TV 11,
SHIELD Experience 9.2.x, build `NVIDIA/mdarcy/mdarcy:11/RQ1A.210105.003/7825230_4387.0822:user/release-keys`.
Other Shield models run the same software, so the remote, Aura Clock and the network menu should behave the same
there (not tried). The slider fix does nothing on any other build until its call number and build are read again
for it, as the [helper](#helper) section describes under "After a SHIELD Experience update".

| Folder | App | What it does | Shield only? |
|---|---|---|---|
| [`helper/`](helper/) | `com.gathin.boothelper` | Hides the Shield's own volume slider after every start, so only the launcher's glass capsule shows; the Shield end of the [phone remote](../remote/) | Yes (the slider part checks the firmware build) |
| [`aura-clock/`](aura-clock/) | `com.gathin.auraclock` | A screensaver for OLED screens: slow colour clouds on black, a large drifting clock, the date and the weather. Also hands the weather line to Home (`date_weather`) | No, any Android TV 8.0+ |
| [`network-menu/`](network-menu/) | `com.gathin.netmenu` | The dropdown behind the launcher's network button: Ethernet, Wi-Fi with its address, the VPN, network settings | No, any Android TV 8.0+ |

None of them is needed for the launcher or the theme: each part of Home that uses one is left out without a
word when the app is not installed.

## Requirements

- A computer with JDK 17, the Android SDK (platform 34, build-tools 34.0.0) and the repo's Python tools
  (`python3 -m venv tools/venv && tools/venv/bin/pip install -r tools/requirements.txt`). The scripts look for
  the SDK in `ANDROID_HOME`, else `~/Android/Sdk`.
- **Network debugging** on (Settings > Device Preferences > Developer options). The helper needs it left on for
  good: it reaches the Shield's own ADB port to do what only the ADB shell may do. Port 5555 then stays open on
  your network, in plain text, and any device there can ask "Allow debugging?". Only say yes to your own.
- Every script takes the Shield's address in `TV_HOST`; nothing has a default.

## Install everything

    TV_HOST=<shield ip> shield/build-and-install.sh

From the repository root. In order: the launcher (with `INPUT_KEY_SERVICE=1 RESTORE_KEY_SERVICES=1`, so the
key helper and the volume capsule stay on and the launcher may change the sleep and screensaver times),
[Bluetooth Connect](../addons/bluetooth-connect/), the network menu, Aura Clock (also made the screensaver), the
theme, the slider fix once from the computer, the helper, then the HOME key. The first time, the TV asks "Allow
debugging?" for the helper's own key: tick **Always allow** and choose OK.

The theme is `themes/xiaomiao`, or the folder in `THEME_DIR`. The theme leaves out personal keys (`dock_apps`,
`app_keys`, `gamepad_passthrough`, `restore_key_services`); to keep your own, copy `themes/xiaomiao/config.json`
to a folder outside the repo, add them, and run with `THEME_DIR=<that folder>`.

Each app also installs alone, from anywhere:

    TV_HOST=<shield ip> shield/helper/install.sh
    TV_HOST=<tv ip> shield/aura-clock/install.sh
    TV_HOST=<tv ip> shield/network-menu/install.sh

APKs are built from source and signed with your own debug key, like the launcher; nothing prebuilt is in the repo.

## Debloat list

[`debloat.txt`](debloat.txt) is the list used with this setup: the telemetry and leftovers of
[the tested Shield list](../examples/nvidia-shield-tv-pro-2019/debloat.txt), plus the Assistant, Chromecast,
the stock screensaver and NVIDIA's registration, beta, onboarding and messaging packages. Comment out what you
use, then, after the install above:

    TV_HOST=<shield ip> tools/disable.sh shield/debloat.txt

Everything is disabled, never uninstalled. Run it again after a SHIELD Experience update, which can switch
packages back on.

## Undo

    TV_HOST=<shield ip> shield/restore.sh

Re-enables the list (packages that were already off before it stay off, from the record `disable.sh` kept),
hands Home back to the stock launcher, sets Google's Backdrop screensaver again with a five-minute delay
(`SCREEN_OFF_MS=<ms>` for another), and uninstalls the helper. Restart the Shield afterwards so its own volume
slider comes back. The other apps and the launcher stay; the script prints the lines that remove them. The
TV's "Put device to sleep" time, if you changed it with the launcher's **Sleep when idle** row, stays as you
set it; set it back with that row before you run the script, or in the Shield's own settings.

One app at a time: `TV_HOST=<shield ip> tools/tv.py 'pm uninstall <package>'`.

## helper

An app with no screen. It does three things, all through the Shield's own ADB port (127.0.0.1:5555) with a key
of its own, made on the Shield at first use and kept in the app's private files:

- **The stock volume slider.** The Shield shows its grey slider on every volume change, over the launcher's
  capsule. Telling the audio service it has no volume panel (`IAudioService.setVolumeController(null)`) takes it
  away until the next restart; only the ADB shell may make that call. The helper makes it after every start
  (`BOOT_COMPLETED`, retried for about a minute while ADB comes up) and when the launcher finds the slider back,
  then leaves a note (`settings global cleanyourtv_stock_volume_hidden`, the boot count) for the launcher's
  `VolumeHud`. Until then the capsule draws its larger frosted form over the slider.
  [`hide-stock-volume.sh`](hide-stock-volume.sh) does the same once from a computer.
- **The phone remote's Shield end**, `RemoteService`: a foreground service listening on TCP 7373. Key presses go
  to `Injector`, a class of the same APK started as the shell user (`app_process`) over the helper's ADB stream,
  which puts them into the system with `InputManager.injectInputEvent`: about 6 ms a key, where `input keyevent`
  takes about 700 ms. `NowPlaying` reads Android's media sessions for the remote's Now Playing strip; Android
  shows those only to an allowed notification listener, so the helper allows its empty `MediaAccess` listener
  to itself through the shell, and the app in front (`PACKAGE_USAGE_STATS`) the same way.
  The protocol and the security model are in [remote/README.md](../remote/README.md).
- **Broadcasts from the launcher** to its `.Boot` receiver: `com.gathin.boothelper.DOCK` (Home's app order, extra
  `apps`, comma-separated) and `com.gathin.boothelper.APPLY` (do the slider fix now).

Pairing a phone: Launcher settings > **Pair phone remote** (with the theme's `phone_remote`), or
`TV_HOST=<shield ip> tools/tv.py 'am start -n com.gathin.boothelper/.PairActivity'`.

**After a SHIELD Experience update** the slider fix stops by itself: the call goes by number (69), and a wrong
number would call another function of the audio service, so both the script and the helper refuse on any other
build. Read the new number as the comment in [`hide-stock-volume.sh`](hide-stock-volume.sh) says, put it and the
new fingerprint in that script and in [`helper/app/src/main/res/values/options.xml`](helper/app/src/main/res/values/options.xml),
and reinstall the helper. The phone remote keeps working meanwhile.

Undo: uninstall it and restart the Shield. To drop its ADB key as well, Developer options > Revoke USB debugging
authorisations (this computer's key goes too and is asked for again).

## aura-clock

A `DreamService`: black, with a few slow clouds of one deep colour whose hue goes round the wheel in about 25
minutes, and a large clock, the date and the weather riding a slow closed curve, so nothing rests on an OLED
panel and nothing jumps. Any key fades it to black before Home comes back. Pick it in Settings > Device
Preferences > Screen saver (the install script sets it).

Options in [`aura-clock/app/src/main/res/values/options.xml`](aura-clock/app/src/main/res/values/options.xml):
`fahrenheit` and `clock_24h`.

**The weather place** is not in the sources. Put it in `shield/aura-clock/local.properties` (gitignored; the
install script creates the file with `sdk.dir` when it is missing), then build or install again:

    weather.city=Oslo
    weather.latitude=59.91
    weather.longitude=10.75

Without `weather.city` there is no weather line and no request is ever made. With it, the coordinates go to
[Open-Meteo](https://open-meteo.com/) (no account, no key) while the screensaver runs or Home asks: at most every
30 minutes once it has an answer, sooner after a failure; that is the only reason the app holds `INTERNET`. The answer is kept for two hours. Home reads the
line from the app's read-only provider `content://com.gathin.auraclock.weather` (columns `line`, with the city,
and `brief`, without), so the launcher still has no network permission. The provider is exported without a
permission: any app on the TV can read that line. The weather words are English only.

## network-menu

A see-through activity with one glass panel under the launcher's network button (`top_bar_apps` in the theme):
Ethernet and Wi-Fi with their IPv4 address, the VPN on or off, and the TV's network settings. OK on a row opens the
screen that changes it; Android TV has one network screen for Ethernet and Wi-Fi. The VPN row opens Tailscale
when it is installed (`VPN_APP` in `MainActivity.java`), Android's VPN settings otherwise. It only reads network
state (`ACCESS_NETWORK_STATE`, no `INTERNET`). Labels are English only, and the panel's place
(`PANEL_END_DP`) is set for the xiaomiao top bar with Bluetooth and network buttons. `Row.java` and the panel
drawables are copies of [Bluetooth Connect](../addons/bluetooth-connect/)'s, as each app is its own project.

## Firmware behaviour worth knowing

Seen on the build above:

- **Never run `cmd media_session volume`.** Run before the first "set Home app" of a boot (which
  `launcher/build-and-install.sh` does), it makes that step crash the system process and the Shield restarts.
  The helper and the remote never use it (`MediaSessionManager` listeners only; volume by key presses).
- No app may set the volume (`AudioService: can't change the CEC volume, applyVolumeControl is not allowed`),
  so the remote walks to a level with volume key presses. Media volume has 15 steps
  (`ro.config.media_vol_steps`, read-only without root).
- Key 176 (`KEYCODE_SETTINGS`) opens TV Settings; `am start` of the Settings app from the helper's shell did nothing.
- Injected keys do not pass through accessibility services, so the launcher key helper's remaps (a remote button
  opening an app) do not apply to keys from the phone remote.
- Live Channels (`com.google.android.tv`) is switched back on at every boot, so the list leaves it alone.
- Keep `com.google.android.tvrecommendations` enabled if you use NVIDIA's own SHIELD TV phone app: without it
  that app connects but no key works.
- The full Settings pages (Wi-Fi list, pairing dialogs) belong to Android and keep NVIDIA's look; nothing
  short of root restyles them.
