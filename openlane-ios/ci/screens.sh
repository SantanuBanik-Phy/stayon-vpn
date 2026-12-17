#!/bin/bash
# Installs the simulator build and takes screenshots of each screen, driven by launch arguments
# (iOS reads "-key value" arguments as settings, so nothing here changes the app's code paths).
#   ci/screens.sh <simulator-udid> <path/to/Openlane.app> <out-dir>
set -uo pipefail
UDID="$1"; APP="$2"; OUT="$3"
BID=app.openlane.vpn
mkdir -p "$OUT"

xcrun simctl bootstatus "$UDID" -b >/dev/null 2>&1 || true
xcrun simctl status_bar "$UDID" override --time "9:41" --dataNetwork wifi --wifiMode active --wifiBars 3 \
  --cellularMode active --cellularBars 4 --batteryState charged --batteryLevel 100 || true
xcrun simctl install "$UDID" "$APP"

shot() { # name wait-seconds args...
  local name="$1" wait="$2"; shift 2
  xcrun simctl terminate "$UDID" "$BID" >/dev/null 2>&1 || true
  xcrun simctl launch "$UDID" "$BID" -OLIntro 0 -onboarded YES -motion YES -AppleLocale en_IN "$@" >/dev/null
  sleep "$wait"
  xcrun simctl io "$UDID" screenshot --type=png "$OUT/$name.png" >/dev/null 2>&1 && echo "shot $name"
}

DARK=(-appearance dark -style aurora -language en)
# First launch: lets the app fetch the server lists once, so later shots show real servers.
shot 00-first-launch 14 "${DARK[@]}"
shot 01-home-idle 5 "${DARK[@]}" -OLTab vpn
shot 02-home-connected 6 "${DARK[@]}" -OLTab vpn -OLDemoConnected YES
shot 03-locations 6 "${DARK[@]}" -OLTab locations
shot 04-tools 6 "${DARK[@]}" -OLTab tools -OLDemoConnected YES
shot 05-settings 4 "${DARK[@]}" -OLTab settings
shot 06-map 6 "${DARK[@]}" -OLDemoConnected YES -OLSheet map
shot 07-proton 4 "${DARK[@]}" -OLSheet proton
shot 08-proxy 4 "${DARK[@]}" -OLSheet proxy
shot 09-details 5 "${DARK[@]}" -OLDemoConnected YES -OLSheet details
shot 10-plain-white 6 -appearance light -style plain -language en -OLTab vpn -OLDemoConnected YES
shot 11-plain-dark 6 -appearance dark -style plain -language en -OLTab vpn -OLDemoConnected YES
shot 12-light-aurora 6 -appearance light -style aurora -language en -OLTab vpn
shot 13-bangla 6 "${DARK[@]/en/bn}" -OLTab vpn -OLDemoConnected YES
shot 14-bangla-settings 4 "${DARK[@]/en/bn}" -OLTab settings
shot 15-ocean-locations 6 -appearance dark -style ocean -language en -OLTab locations

# Welcome tour (first run) and the logo intro, slowed down so its frames can be caught.
xcrun simctl terminate "$UDID" "$BID" >/dev/null 2>&1 || true
xcrun simctl launch "$UDID" "$BID" -OLIntro 0 -onboarded NO "${DARK[@]}" >/dev/null
sleep 4; xcrun simctl io "$UDID" screenshot --type=png "$OUT/16-welcome.png" >/dev/null 2>&1 && echo "shot 16-welcome"

xcrun simctl terminate "$UDID" "$BID" >/dev/null 2>&1 || true
xcrun simctl launch "$UDID" "$BID" -OLIntro 1 -OLIntroMs 9000 -onboarded YES "${DARK[@]}" >/dev/null
for t in 1 3 6; do
  sleep "$([ "$t" = 1 ] && echo 1.2 || echo 2.4)"
  xcrun simctl io "$UDID" screenshot --type=png "$OUT/17-intro-$t.png" >/dev/null 2>&1 && echo "shot 17-intro-$t"
done
xcrun simctl terminate "$UDID" "$BID" >/dev/null 2>&1 || true
ls -la "$OUT"
