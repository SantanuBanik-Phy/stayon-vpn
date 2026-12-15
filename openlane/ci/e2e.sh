#!/usr/bin/env bash
# End-to-end check on an Android emulator: install, connect to a real free server,
# verify the tunnel, and take screenshots of every tab. Results go to ./e2e/.
set -u
APK="$1"
PKG=app.openlane.vpn
OUT=e2e
mkdir -p "$OUT"

shot() { adb exec-out screencap -p > "$OUT/$1.png"; }

# Tap the centre of the first node whose text or content-desc matches $1.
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
  if [ -n "$xy" ]; then adb shell input tap $xy; echo "tapped '$1' at $xy"; else echo "could not find '$1'"; fi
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

adb shell am start-foreground-service -n $PKG/.vpn.OpenlaneVpnService -a $PKG.CONNECT --es target best
connected=0
for i in $(seq 1 80); do
  if adb logcat -d -s Openlane:I | grep -q "Connected to"; then connected=1; break; fi
  sleep 3
done
sleep 12
shot 05-home-connected
adb shell dumpsys connectivity | grep -i -m5 "VPN" > "$OUT/connectivity.txt" || true
adb shell ip addr show tun0 > "$OUT/tun0.txt" 2>&1 || true

tap_text "Tools"; sleep 2
tap_text "Start test"; sleep 25; shot 06-speedtest
tap_text "VPN"; sleep 2

# Kill-switch style failover: ask for the next server and make sure it reconnects.
adb logcat -d -s Openlane:I > "$OUT/log-before-next.txt"
adb shell am startservice -n $PKG/.vpn.OpenlaneVpnService -a $PKG.NEXT
next_ok=0
for i in $(seq 1 60); do
  n=$(adb logcat -d -s Openlane:I | grep -c "Connected to")
  if [ "$n" -ge 2 ]; then next_ok=1; break; fi
  sleep 3
done
sleep 5
shot 07-after-next-server

adb shell am startservice -n $PKG/.vpn.OpenlaneVpnService -a $PKG.DISCONNECT
sleep 4
shot 08-disconnected
adb logcat -d -s Openlane:V > "$OUT/openlane-log.txt"
adb logcat -d '*:E' | tail -n 300 > "$OUT/errors.txt"
rm -f "$OUT/ui.xml"

{
  echo "connected=$connected"
  echo "next_server_reconnected=$next_ok"
  grep -m3 "Connected to\|Exit verified\|Tunnel up" "$OUT/openlane-log.txt"
} | tee "$OUT/summary.txt"

[ "$connected" = 1 ]
