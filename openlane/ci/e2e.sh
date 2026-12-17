#!/usr/bin/env bash
# End-to-end check on an Android emulator: install, connect to a real free server,
# verify the tunnel, and take screenshots of every tab. Results go to ./e2e/.
set -u
APK="$1"
PKG=app.openlane.vpn
OUT=e2e
mkdir -p "$OUT"

shot() { adb exec-out screencap -p > "$OUT/$1.png"; }

# Tap the centre of the first node whose text, content-desc or test tag matches $1 (fallback: x y in $2 $3).
# A system "isn't responding" / "keeps stopping" dialog (emulator hiccup, e.g. the launcher) is closed first.
tap_text() {
  local xy try
  for try in 1 2; do
    adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1
    adb pull /sdcard/ui.xml "$OUT/ui.xml" >/dev/null 2>&1
    xy=$(python3 - "$1" "$OUT/ui.xml" <<'PY2'
import html, re, sys
want, path = sys.argv[1], sys.argv[2]
xml = open(path, encoding="utf-8", errors="ignore").read()
nodes = re.findall(r"<node [^>]*>", xml)
def centre(node):
    b = re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', node)
    if not b: return None
    x1, y1, x2, y2 = map(int, b.groups())
    return f"{(x1 + x2) // 2} {(y1 + y2) // 2}"
m = re.search(r'text="([^"]*)(isn\'t responding|keeps stopping|has stopped)"', html.unescape(xml))
if m:
    # Our own app: wait. Anything else (launcher, system UI): close it.
    pick = ("Wait",) if "Openlane" in m.group(1) else ("Close app", "Close", "OK")
    for node in nodes:
        t = re.search(r' text="([^"]*)"', node)
        if t and html.unescape(t.group(1)) in pick:
            c = centre(node)
            if c: print("DIALOG", c); sys.exit(0)
for node in nodes:
    t = re.search(r' text="([^"]*)"', node); d = re.search(r' content-desc="([^"]*)"', node)
    r = re.search(r' resource-id="([^"]*)"', node)
    same = lambda v: html.unescape(v) == want or html.unescape(v).startswith(want + ", ")
    if (t and same(t.group(1))) or (d and same(d.group(1))) or (r and r.group(1) == want):
        c = centre(node)
        if c: print(c); break
PY2
)
    case "$xy" in
      DIALOG*) adb shell input tap ${xy#DIALOG }; echo "closed a system dialog"; sleep 3 ;;
      *) break ;;
    esac
  done
  case "$xy" in DIALOG*) xy="" ;; esac
  if [ -n "$xy" ]; then adb shell input tap $xy; echo "tapped '$1' at $xy"
  elif [ -n "${2:-}" ]; then adb shell input tap "$2" "$3"; echo "fallback tap for '$1' at $2 $3"
  else echo "could not find '$1'"; fi
}

hide_kb() { adb shell dumpsys input_method | grep -qE "mInputShown=true|mIsInputViewShown=true|isInputViewShown=true" && adb shell input keyevent 4; sleep 1; }
# Like tap_text, but scrolls down until the item is on screen.
tap_scroll() {
  for i in 1 2 3 4 5 6; do
    adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1
    adb pull /sdcard/ui.xml "$OUT/ui.xml" >/dev/null 2>&1
    if python3 - "$1" "$OUT/ui.xml" <<'PY'
import html, re, sys
want, path = sys.argv[1], sys.argv[2]
for node in re.findall(r"<node [^>]*>", open(path, encoding="utf-8", errors="ignore").read()):
    t = re.search(r' text="([^"]*)"', node)
    v = html.unescape(t.group(1)) if t else ""
    b = re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', node)
    if t and (v == want or v.startswith(want + ", ")) and b and 300 < (int(b.group(2)) + int(b.group(4))) // 2 < 2000:
        sys.exit(0)
sys.exit(1)
PY
    then tap_text "$1"; return; fi
    adb shell input swipe 540 1700 540 1100 900; sleep 2
  done
  echo "could not scroll to '$1'"
}

# Fetch a page from the adb shell (not from Openlane), by name and by IP. stdin stays open a while
# (sleep) so nc doesn't half-close before the reply, the way a browser behaves. Output goes to $1-name.txt / $1-ip.txt.
web_check() {
  adb shell id > "$1-diag.txt" 2>&1
  adb shell 'ping -c 1 -W 5 example.com' >> "$1-diag.txt" 2>&1
  adb shell '(printf "GET / HTTP/1.1\r\nHost: example.com\r\nConnection: close\r\n\r\n"; sleep 8) | nc -w 20 example.com 80' 2>&1 | head -c 600 > "$1-name.txt"
  echo "(exit ${PIPESTATUS[0]})" >> "$1-name.txt"
  adb shell '(printf "GET / HTTP/1.1\r\nHost: one.one.one.one\r\nConnection: close\r\n\r\n"; sleep 8) | nc -w 20 1.1.1.1 80' 2>&1 | head -c 600 > "$1-ip.txt"
  echo "(exit ${PIPESTATUS[0]})" >> "$1-ip.txt"
}

adb shell settings put global hide_error_dialogs 1 2>/dev/null || true
adb install -r -g "$APK"
adb shell appops set $PKG ACTIVATE_VPN allow
adb shell pm grant $PKG android.permission.POST_NOTIFICATIONS 2>/dev/null || true
adb logcat -c
web_check "$OUT/baseline-no-vpn"
grep -q "^HTTP/1" "$OUT/baseline-no-vpn-name.txt" && echo "baseline_web=1" > "$OUT/proxy-test.txt" || echo "baseline_web=0" > "$OUT/proxy-test.txt"

# Start in dark mode (the app follows the phone until someone picks Light or Dark).
adb shell cmd uimode night yes 2>/dev/null || true
adb shell am start -W -n $PKG/.MainActivity
for k in 1 2 3 4 5 6 7 8; do shot "00-intro-$k"; done
sleep 8
tap_text "__close_system_dialogs__" >/dev/null   # only closes an emulator "isn't responding" dialog, if any
# 3.0: a short welcome tour shows once after the intro. Photograph it, then skip.
shot 00c-welcome-1
tap_text "Next" >/dev/null 2>&1; sleep 2; shot 00c-welcome-2
tap_text "Next" >/dev/null 2>&1; sleep 2; shot 00c-welcome-3
tap_text "Next" >/dev/null 2>&1; sleep 2; shot 00c-welcome-4
tap_text "Get started" >/dev/null 2>&1 || tap_text "Skip" >/dev/null 2>&1; sleep 2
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
adb shell input swipe 540 1700 540 500 600; sleep 2; shot 06b-tools-protection
adb shell input swipe 540 500 540 1700 600; sleep 1
tap_text "VPN"; sleep 2

# Kill-switch style failover: ask for the next server and make sure it reconnects.
{ echo "# before next"; adb logcat -d -s Openlane:I; } > "$OUT/log-before-next.txt"
adb shell input swipe 540 1900 540 700 400; sleep 2
shot 05b-home-route-map
adb shell input swipe 540 1500 540 900 500; sleep 2; shot 05c-home-map-connected
adb shell input swipe 540 900 540 1500 500; sleep 2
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

# Pause, then resume.
tap_scroll "Pause"; sleep 2
shot 07a-pause-menu
tap_text "15 min"; sleep 4
adb shell input swipe 540 700 540 1900 400; sleep 1
shot 07b-paused
paused=$(adb logcat -d -s Openlane:I | grep -c "Paused for")
tap_scroll "Resume"
resume_ok=0
for i in $(seq 1 60); do
  [ "$(adb logcat -d -s Openlane:I | grep -c "), tunnel IP")" -ge 3 ] && { resume_ok=1; break; }
  sleep 3
done
sleep 6

# ---- 3.0: connection details sheet, and the full-screen world map while connected ----
tap_scroll "Connection details"; sleep 3; shot 07c-connection-details
adb shell input keyevent 4; sleep 2
adb shell am start -n $PKG/.MainActivity --es open map >/dev/null; sleep 4; shot 07d-world-map
tap_text "Zoom in" >/dev/null 2>&1; sleep 2; shot 07e-world-map-zoomed
tap_text "Back" >/dev/null 2>&1; sleep 2
adb shell input swipe 540 700 540 1900 400; sleep 1
adb shell input swipe 540 700 540 1900 400; sleep 1

tap_text "Disconnect" 540 585
sleep 4
shot 08-disconnected
# Home now shows Recent and Smart connect below the map
adb shell input swipe 540 1800 540 700 500; sleep 2; shot 08b-home-recent-smart
adb shell input swipe 540 700 540 1900 400; sleep 1
adb shell input swipe 540 700 540 1900 400; sleep 1
# ---- Themes: switch from the home screen sheet, then in Settings ----
tap_text "Themes"; sleep 3; shot 09-theme-sheet
tap_text "Sunset"; sleep 3
adb shell input keyevent 4; sleep 2; shot 10-home-sunset
tap_text "Settings"; sleep 3
tap_text "Frost"; sleep 3; shot 11-settings-frost
tap_text "Neon"; sleep 3; shot 12-settings-neon
tap_text "Aurora"; sleep 2

# ---- Light mode: one tap on the sun in the home header, then each tab ----
tap_text "VPN"; sleep 2
tap_text "Light mode"; sleep 3; shot 30-light-home
tap_text "Locations"; sleep 4; shot 31-light-locations
tap_text "Tools"; sleep 3; shot 32-light-tools
tap_text "Settings"; sleep 3; shot 33-light-settings
adb shell input swipe 540 1600 540 900 600; sleep 2; shot 34-light-settings-look
tap_text "Ocean"; sleep 3; shot 35-light-ocean
tap_text "Aurora"; sleep 2
tap_text "Dark"; sleep 3; shot 36-settings-dark-again
adb shell input swipe 540 900 540 1600 600; sleep 1

# ---- Language, glass and the India list on the home screen ----
tap_text "Settings"; sleep 2
tap_text "বাংলা"; sleep 3; shot 16-settings-bangla
tap_text "ভিপিএন"; sleep 4; shot 17-home-bangla
adb shell input swipe 540 1800 540 700 900; sleep 2; shot 18-home-bangla-servers
adb shell input swipe 540 700 540 1800 900; sleep 1
tap_text "সেটিংস"; sleep 2
tap_text "English"; sleep 2
tap_scroll "Glass effect"; sleep 2; shot 19-settings-glass-off
tap_text "Glass effect"; sleep 1
tap_text "VPN"; sleep 3
adb shell input swipe 540 1800 540 700 900; sleep 3; shot 20-home-fastest-india
adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1
adb shell cat /sdcard/ui.xml | grep -o 'text="Fastest in[^"]*"\|text="[0-9]* online[^"]*"' | head -3 > "$OUT/home-india.txt"
adb shell input swipe 540 700 540 1800 900; sleep 1

# ---- Proton VPN free: save a made-up login and connect. Proton must refuse the login, which proves the
# whole OpenVPN setup (CA, tls-crypt, cipher) works up to the login step. No real Proton login is used. ----
adb shell am start -n $PKG/.MainActivity --es open proton >/dev/null; sleep 5
shot 21-proton-open
tap_text proton_user; sleep 1; adb shell input text "openlane-e2e-not-a-real-user"; sleep 1
hide_kb
tap_text proton_pass; sleep 1; adb shell input text "not-a-password"; sleep 1
hide_kb
tap_scroll "Save login"; sleep 3
adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1
proton_saved=0
adb shell cat /sdcard/ui.xml | grep -q 'text="Change login"' && proton_saved=1
shot 22-proton-saved
before_fail=$(adb logcat -d -s Openlane:I | grep -c "Failed:")
tap_scroll "Fastest Proton server"
proton_rejected=0
for i in $(seq 1 60); do
  if adb logcat -d -s Openlane:I | grep -q "Failed: Proton didn't accept"; then proton_rejected=1; break; fi
  [ "$(adb logcat -d -s Openlane:I | grep -c "Failed:")" -gt "$before_fail" ] && break
  sleep 3
done
sleep 3
shot 23-proton-login-refused
{
  echo "proton_saved=$proton_saved"
  adb logcat -d -s Openlane:I | grep -E "Trying [A-Z]{2}-FREE|Proton|Failed:" | tail -n 12
  echo "proton_tries=$(adb logcat -d -s Openlane:I | grep -cE "Trying [A-Z]{2}-FREE")"
  echo "proton_login_refused_by_proton=$proton_rejected"
} > "$OUT/proton.txt"
adb shell am start -n $PKG/.MainActivity --es open home >/dev/null; sleep 3
tap_text "Proton VPN"; sleep 3
adb shell input swipe 540 1800 540 700 900; sleep 3; shot 24-home-proton-countries
adb shell input swipe 540 700 540 1800 900; sleep 1
tap_text "Free servers"; sleep 2

# ---- Split tunnelling: open the app picker, tick the first app, check it sticks (the next connects use it). ----
adb shell am start -n $PKG/.MainActivity --es open apps >/dev/null; sleep 6
shot 27-split-apps
adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1
adb pull /sdcard/ui.xml "$OUT/ui.xml" >/dev/null 2>&1
xy=$(python3 - "$OUT/ui.xml" <<'PY2'
import re, sys
for node in re.findall(r"<node [^>]*>", open(sys.argv[1], encoding="utf-8", errors="ignore").read()):
    if 'checkable="true"' in node and 'checked="false"' in node:
        b = re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', node)
        x1, y1, x2, y2 = map(int, b.groups())
        if y1 > 500 and x1 > 700: print((x1 + x2) // 2, (y1 + y2) // 2); break
PY2
)
split_apps_listed=0; split_ticked=0
[ -n "$xy" ] && split_apps_listed=1 && adb shell input tap $xy && sleep 2
adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1
adb shell cat /sdcard/ui.xml | grep -q 'text="1 app chosen"' && split_ticked=1
shot 28-split-ticked
echo "split_apps_listed=$split_apps_listed split_ticked=$split_ticked" > "$OUT/split.txt"
tap_text "Back"; sleep 2

# ---- Proxy: save a real HTTP proxy, then a SOCKS5 one (both need a login). For each:
#      1) VPN through the proxy, 2) proxy-only mode for the whole phone. ----
proxy_setup() {  # $1 = label, $2 = chip text, $3 = link
  adb shell am start -n $PKG/.MainActivity --es open proxy >/dev/null; sleep 3
  shot "13-proxy-$1-open"
  tap_text "$2"; sleep 2
  tap_text "Clear address"; sleep 2
  adb shell input text "$3"; sleep 1
  hide_kb
  shot "13-proxy-$1-filled"
  tap_scroll "Test proxy"
  for i in $(seq 1 15); do
    adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1
    adb shell cat /sdcard/ui.xml | grep -q "Proxy works" && break
    sleep 2
  done
  adb shell cat /sdcard/ui.xml | grep -o 'text="Exit address[^"]*"' | head -1 | tee -a "$OUT/proxy-test.txt"
  adb shell cat /sdcard/ui.xml | grep -q "Proxy works" && echo "proxy_test_$1=1" >> "$OUT/proxy-test.txt" || echo "proxy_test_$1=0" >> "$OUT/proxy-test.txt"
  shot "14-proxy-$1-tested"
  tap_scroll "Save & use"; sleep 2
}
proxy_vpn() {  # VPN connection carried through the saved proxy
  tap_text "Back"; sleep 2
  tap_text "VPN"; sleep 2
  # Home may still be on Proxy only (from the previous proxy-only test); switch back to the VPN with free servers.
  tap_text "Free servers"; sleep 2
  local before
  before=$(adb logcat -d -s Openlane:I | grep -c "), tunnel IP")
  tap_text "Connect" 540 585
  local ok=0
  for i in $(seq 1 100); do
    [ "$(adb logcat -d -s Openlane:I | grep -c "), tunnel IP")" -gt "$before" ] && { ok=1; break; }
    sleep 3
  done
  sleep 10
  shot "15-proxy-$1-connected"
  echo "proxy_connect_$1=$ok" >> "$OUT/proxy-test.txt"
  tap_text "Disconnect"; sleep 4
}
proxy_only() {  # the whole phone through the proxy, no VPN server; prove it with a request from the shell
  adb shell am start -n $PKG/.MainActivity --es open home >/dev/null; sleep 3
  tap_text "Proxy only"; sleep 2
  shot "25-proxy-only-$1-idle"
  local before
  before=$(adb logcat -d -s Openlane:I | grep -c "Proxy mode on")
  tap_text "Start proxy" 540 900
  local up=0
  for i in $(seq 1 30); do
    [ "$(adb logcat -d -s Openlane:I | grep -c "Proxy mode on")" -gt "$before" ] && { up=1; break; }
    sleep 2
  done
  sleep 4
  web_check "$OUT/proxy-only-$1"
  local web=0
  grep -q "^HTTP/1" "$OUT/proxy-only-$1-name.txt" && web=1
  local ipweb=0
  grep -q "^HTTP/1" "$OUT/proxy-only-$1-ip.txt" && ipweb=1
  local seen=0
  [ -f testproxy.log ] && grep -q "tunnel open to example.com:80" testproxy.log && seen=1
  sleep 2
  shot "26-proxy-only-$1-on"
  echo "proxy_only_up_$1=$up proxy_only_web_$1=$web proxy_only_ip_$1=$ipweb proxy_server_saw_it_$1=$seen" >> "$OUT/proxy-test.txt"
  tap_text "Stop proxy"; sleep 4
  tap_text "VPN"; sleep 2
}
if [ -n "${PROXY_PORT:-}" ]; then
  proxy_setup http "HTTP" "http://openlane:e2e-pass@10.0.2.2:${PROXY_PORT}"
  tap_scroll "Send the VPN through this proxy too"; sleep 1
  proxy_vpn http
  proxy_only http
  proxy_setup socks "SOCKS5" "socks5://openlane:e2e-pass@10.0.2.2:${PROXY_PORT}"
  proxy_vpn socks
  proxy_only socks
  # Turn the proxy off again.
  adb shell am start -n $PKG/.MainActivity --es open proxy >/dev/null; sleep 3
  tap_text "Off"; sleep 2
  tap_text "Back"; sleep 1
fi

# ---- 3.2: WireGuard. Share the profile of a real WireGuard server on this runner to Openlane (the way a
#      Proton .conf is shared from a browser), confirm the import, connect, and load a page through it. ----
if [ -n "${WG_CONF:-}" ] && [ -f "$WG_CONF" ]; then
  adb push "$WG_CONF" /data/local/tmp/wg.conf >/dev/null
  adb shell am start -n $PKG/.MainActivity --es open proton >/dev/null; sleep 3
  tap_scroll "WireGuard engine"; sleep 1; shot 50-wg-section-empty
  adb shell 'am start -n app.openlane.vpn/.MainActivity -a android.intent.action.SEND -t text/plain --es android.intent.extra.TEXT "$(cat /data/local/tmp/wg.conf)"' >/dev/null
  sleep 3; shot 51-wg-import-dialog
  tap_text "Import"; sleep 3
  adb shell rm -f /data/local/tmp/wg.conf
  tap_scroll "WireGuard engine"; sleep 1
  shot 52-wg-imported
  wg_before=$(adb logcat -d -s Openlane:I | grep -c "WireGuard handshake done")
  # Tapping the profile connects to it (and goes to Home).
  tap_scroll "Openlane CI"
  wg_ok=0
  for i in $(seq 1 30); do
    [ "$(adb logcat -d -s Openlane:I | grep -c "WireGuard handshake done")" -gt "$wg_before" ] && { wg_ok=1; break; }
    sleep 2
  done
  sleep 8
  shot 53-wg-home-connected
  web_check "$OUT/wg"
  wg_web=0; grep -q "^HTTP/1" "$OUT/wg-name.txt" && wg_web=1
  wg_ipweb=0; grep -q "^HTTP/1" "$OUT/wg-ip.txt" && wg_ipweb=1
  sudo wg show wg0 > "$OUT/wg-server.txt" 2>&1
  wg_hs=0; sudo wg show wg0 latest-handshakes | awk '$2 > 0 { f = 1 } END { exit !f }' && wg_hs=1
  wg_rx=$(sudo wg show wg0 transfer | awk '{print $2}')
  tap_scroll "Connection details"; sleep 3; shot 54-wg-details
  adb shell input keyevent 4; sleep 2
  adb shell am start -n $PKG/.MainActivity --es open home >/dev/null; sleep 2
  adb shell input swipe 540 700 540 1900 400; sleep 1
  echo "wg_connected=$wg_ok wg_web=$wg_web wg_ip_web=$wg_ipweb wg_server_handshake=$wg_hs wg_server_bytes_in=$wg_rx" > "$OUT/wg.txt"
  tap_text "Disconnect"; sleep 4
  tap_text "Free servers"; sleep 1
else
  echo "wg_skipped=1" > "$OUT/wg.txt"
fi

adb shell am start -n $PKG/.MainActivity --es open tools >/dev/null; sleep 3
tap_text "Tools"; sleep 2
for k in 1 2 3; do adb shell input swipe 540 1700 540 500 600; sleep 1; done; shot 37-tools-history
# ---- 3.1: Plain white and Plain dark themes ----
tap_text "Settings"; sleep 2
tap_scroll "Plain white"; sleep 3; shot 38-plain-white-settings
tap_text "VPN"; sleep 3; shot 38b-plain-white-home
tap_text "Tools"; sleep 3; shot 38c-plain-white-tools
tap_text "Settings"; sleep 2
tap_scroll "Plain dark"; sleep 3
tap_text "VPN"; sleep 3; shot 39-plain-dark-home
# ---- 3.3: the Jade theme (green and white) and the new proxy-only Home ----
tap_text "Settings"; sleep 2
tap_scroll "Jade"; sleep 3; shot 41-jade-settings
tap_text "VPN"; sleep 2
tap_text "Free servers"; sleep 3; shot 41b-jade-home
tap_text "Proxy only"; sleep 3; shot 41c-jade-proxy-home
adb shell input swipe 540 1700 540 700 900; sleep 2; shot 41d-jade-proxy-home-more
adb shell input swipe 540 700 540 1800 400; sleep 1
tap_text "Free servers"; sleep 2
tap_text "Locations"; sleep 3; shot 41e-jade-locations
tap_text "Tools"; sleep 3; shot 41f-jade-tools
tap_text "Settings"; sleep 2
tap_scroll "Dark"; sleep 2
tap_text "VPN"; sleep 3; shot 41g-jade-dark-home
tap_text "Settings"; sleep 2
tap_scroll "Aurora"; sleep 2
# ---- The opening animation, slowed down to 10 s so it can be photographed ----
adb shell am start -n $PKG/.MainActivity --es open home >/dev/null; sleep 2
tap_text "Disconnect" >/dev/null 2>&1 || true
adb shell am force-stop $PKG; sleep 2
# The CI emulator runs with animations switched off, which makes the intro end at once; turn them on for this.
adb shell settings put global animator_duration_scale 1; adb shell settings put global transition_animation_scale 1; adb shell settings put global window_animation_scale 1
adb shell am start -n $PKG/.MainActivity --ei intro_ms 10000 >/dev/null; sleep 1.5
for k in 1 2 3 4 5 6 7 8 9 10; do shot "40-intro-slow-$k"; sleep 0.4; done
{ echo "# Openlane log"; adb logcat -d -s Openlane:V; } > "$OUT/openlane-log.txt"
adb logcat -d -s OpenlaneEngine:V > "$OUT/engine-log.txt"
adb logcat -d '*:E' | tail -n 300 > "$OUT/errors.txt"
mv -f "$OUT/ui.xml" "$OUT/last-ui.xml" 2>/dev/null || true

{
  echo "connected=$connected"
  echo "next_server_reconnected=$next_ok"
  echo "paused=$paused resumed=$resume_ok"
  cat "$OUT/proxy-test.txt" 2>/dev/null
  cat "$OUT/proton.txt" 2>/dev/null
  cat "$OUT/split.txt" 2>/dev/null
  cat "$OUT/wg.txt" 2>/dev/null
  grep -m2 "Split tunnelling:" "$OUT/openlane-log.txt"
  cat "$OUT/home-india.txt" 2>/dev/null
  grep "WireGuard\|tunnel IP\|Proxy mode off\|Exit verified\|Switching\|Tunnel up\|via .* proxy\|HTTP proxy\|SOCKS\|Proxy mode\|Proxy tunnel\|Proxy refused\|Proxy engine" "$OUT/openlane-log.txt"
} | tee "$OUT/summary.txt"

[ "$connected" = 1 ]
