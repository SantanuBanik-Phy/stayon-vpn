#!/bin/bash
# Fetches the two VPN engines into openlane-ios/Vendor (not committed) at pinned versions:
#  - WireGuardKit (MIT) from WireGuard's official wireguard-apple, plus wireguard-go built for iPhone
#  - TunnelKit 6.3.2 (GPLv3), OpenVPN parts only (see ci/TunnelKit-Package.swift)
set -euo pipefail
cd "$(dirname "$0")/.."
WG_TAG=1.0.16-27
WG_COMMIT=2fec12a6e1f6e3460b6ee483aa00ad29cddadab1
TK_TAG=v6.3.2
TK_COMMIT=f2c0fb079e2a318a4717d5fb8daa8f149174dadd

mkdir -p Vendor
if [ ! -d Vendor/wireguard-apple ]; then
  git -c advice.detachedHead=false clone -q --depth 1 --branch "$WG_TAG" https://github.com/WireGuard/wireguard-apple Vendor/wireguard-apple
fi
test "$(git -C Vendor/wireguard-apple rev-parse HEAD)" = "$WG_COMMIT"
# Its manifest says tools 5.3 but uses macOS 12 / iOS 15 (5.5 names); new SwiftPM refuses that.
sed -i '' -e '1s/swift-tools-version:5.3/swift-tools-version:5.5/' Vendor/wireguard-apple/Package.swift 2>/dev/null || \
  sed -i -e '1s/swift-tools-version:5.3/swift-tools-version:5.5/' Vendor/wireguard-apple/Package.swift
head -1 Vendor/wireguard-apple/Package.swift
# Xcode 16+ needs the header that defines u_int32_t/u_char included explicitly.
H=Vendor/wireguard-apple/Sources/WireGuardKitC/WireGuardKitC.h
grep -q '<sys/types.h>' "$H" || { printf '#include <sys/types.h>\n' | cat - "$H" > "$H.new" && mv "$H.new" "$H"; }

if [ ! -d Vendor/tunnelkit ]; then
  git -c advice.detachedHead=false clone -q --depth 1 --branch "$TK_TAG" https://github.com/passepartoutvpn/tunnelkit Vendor/tunnelkit
fi
test "$(git -C Vendor/tunnelkit rev-parse HEAD)" = "$TK_COMMIT"
cp ci/TunnelKit-Package.swift Vendor/tunnelkit/Package.swift
rm -rf Vendor/tunnelkit/Package.resolved Vendor/tunnelkit/Tests \
  Vendor/tunnelkit/Sources/TunnelKitWireGuard Vendor/tunnelkit/Sources/TunnelKitWireGuardCore \
  Vendor/tunnelkit/Sources/TunnelKitWireGuardManager Vendor/tunnelkit/Sources/TunnelKitWireGuardAppExtension
echo "engines ready: wireguard-apple $WG_TAG, tunnelkit $TK_TAG"
