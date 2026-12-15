# Openlane VPN

A free Android VPN with no ads, no account and no time limits. It connects to
free volunteer servers from the [VPN Gate](https://www.vpngate.net/) project in
many countries, or to any OpenVPN server you import.

## What it does

- One-tap connect to the fastest server, a country, or one exact server.
- Locations list with live ping measured from your phone, search, favourites,
  TCP/UDP filter and sort by best, ping, speed or name.
- Auto-switch: if a server fails, drops, or is "connected but nothing loads",
  Openlane moves to the next best one by itself.
- Kill switch: the tunnel is held open while reconnecting, so traffic doesn't
  leak. Shortcut to Android's own "Block connections without VPN".
- Verified location: after connecting it checks where traffic really exits.
- DNS choices: block ads and trackers (AdGuard), block malware (Quad9), family
  filter, Cloudflare, the server's DNS, or your own.
- Split tunnelling: skip the VPN for chosen apps, or only use it for them.
- Pause for 15 minutes, next server, and disconnect from the notification.
- Quick Settings tile, connect on boot or on app launch, drop alerts.
- Speed test (Cloudflare), public IP check, connection details and a full log
  you can copy or share.
- Import your own `.ovpn` file, with username and password if it needs one.
- Light and dark themes, optional Material You colours.

## How it is built

- Kotlin + Jetpack Compose (Material 3), minSdk 24, targetSdk 35.
- Tunnel engine: OpenVPN 2.7 compiled from the
  [ics-openvpn](https://github.com/schwabe/ics-openvpn) sources (GPLv2). The app
  runs it as a child process and drives it over OpenVPN's management interface
  (`vpn/ManagementClient.kt`), handing it the Android tun device and protecting
  its socket.
- Servers: the public VPN Gate list (`data/ServerRepository.kt`), cached for 45
  minutes.

## Build

GitHub Actions (`.github/workflows/openlane.yml`) does everything:

1. `native` builds `libopenvpn.so` and `libovpnexec.so` for arm64-v8a,
   armeabi-v7a and x86_64 with the NDK (cached after the first run).
2. `app` builds the debug and unsigned release APKs and publishes a pre-release.
3. `e2e` installs the release build on an Android 14 emulator, connects to a
   real free server, runs the speed test, switches server, disconnects, and
   attaches screenshots and logs to the release.

Release APKs are signed outside CI with a private key that is never committed.

## Privacy note

Free VPN Gate servers are run by volunteers. Like any ISP, a server operator
can see unencrypted traffic, and VPN Gate keeps connection logs. Openlane is
good for changing country and for public Wi-Fi with HTTPS sites. For sensitive
use, import your own server.

## Licence

App code: original work. The bundled OpenVPN engine is GPLv2, so if you
distribute the APK, also make this source available.
