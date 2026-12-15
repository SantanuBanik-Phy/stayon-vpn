#!/usr/bin/env bash
# End-to-end check on an Android emulator: install, connect to a real free server,
# verify the tunnel, and take screenshots of every tab. Results go to ./e2e/.
set -u
APK="$1"
PKG=app.openlane.vpn
OUT=e2e
mkdir -p "$OUT"

shot() { adb exec-out screencap -p > "$OUT/$1.png"; }

# Tap the centre of the first node whose text or content-desc matches $1 (fallback: x y in $2 $3).
tap_text() {
  adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1
  adb pull /sdcard/ui.xml "$OUT/ui.xml" >/dev/null 2>&1
  local xy
  xy=$(python3 - "$1" "$OUT/ui.xml" <<'PY'
import re, sys
want, path = sys.argv[1], sys.argv[2]
xml = open(path, encoding="utf-8", errors="ignore").read()
for node in re.findall(r"<node [^>]*>", xml):
    t = re.search(r' text="([^"]*)"', node); d = re.search(r' content-desc="([^"]*)"', node)
    if (t and t.group(1) == want) or (d and d.group(1) == want):
        b = re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', node)
        if b:
            x1, y1, x2, y2 = map(int, b.groups())
            print((x1 + x2) // 2, (y1 + y2) // 2); break
PY
)
  if [ -n "$xy" ]; then adb shell input tap $xy; echo "tapped '$1' at $xy"
  elif [ -n "${2:-}" ]; then adb shell input tap "$2" "$3"; echo "fallback tap for '$1' at $2 $3"
  else echo "could not find '$1'"; fi
}

adb install -r -g "$APK"
adb shell appops set $PKG ACTIVATE_VPN allow
adb shell pm grant $PKG android.permission.POST_NOTIFICATIONS 2>/dev/null || true
adb logcat -c

adb shell am start -W -n $PKG/.MainActivity
sleep 12
shot 01-home-idle
tap_text "Locations"; sleep 6; shot 02-locations
tap_text "Tools"; sleep 3; shot 03-tools
tap_text "Settings"; sleep 3; shot 04-settings
tap_text "VPN"; sleep 2

# Connect with the big power button, the way a person would.
tap_text "Connect" 540 585
connected=0
for i in $(seq 1 80); do
  if adb logcat -d -s Openlane:I | grep -q "), tunnel IP"; then connected=1; break; fi
  sleep 3
done
sleep 12
shot 05-home-connected
adb shell dumpsys connectivity | grep -i -m5 "VPN" > "$OUT/connectivity.txt" || true
{ echo "# tun0"; adb shell ip addr show tun0 2>&1; } > "$OUT/tun0.txt" || true

tap_text "Tools"; sleep 2
tap_text "Start test"; sleep 32; shot 06-speedtest
tap_text "VPN"; sleep 2

# Kill-switch style failover: ask for the next server and make sure it reconnects.
{ echo "# before next"; adb logcat -d -s Openlane:I; } > "$OUT/log-before-next.txt"
adb shell input swipe 540 1900 540 700 400; sleep 2
tap_text "Next server"
next_ok=0
for i in $(seq 1 60); do
  n=$(adb logcat -d -s Openlane:I | grep -c "), tunnel IP")
  if [ "$n" -ge 2 ]; then next_ok=1; break; fi
  sleep 3
done
for i in $(seq 1 15); do
  [ "$(adb logcat -d -s Openlane:I | grep -c "Exit verified")" -ge 2 ] && break
  sleep 2
done
adb shell input swipe 540 700 540 1900 400; sleep 2
shot 07-after-next-server

tap_text "Disconnect" 540 585
sleep 4
shot 08-disconnected
{ echo "# Openlane log"; adb logcat -d -s Openlane:V; } > "$OUT/openlane-log.txt"
adb logcat -d '*:E' | tail -n 300 > "$OUT/errors.txt"
rm -f "$OUT/ui.xml"

{
  echo "connected=$connected"
  echo "next_server_reconnected=$next_ok"
  grep "tunnel IP\|Exit verified\|Switching\|Tunnel up" "$OUT/openlane-log.txt"
} | tee "$OUT/summary.txt"

[ "$connected" = 1 ]
