#!/bin/bash
# Fetches the two VPN engines into openlane-ios/Vendor (not committed) at pinned versions:
#  - WireGuardKit (MIT) from WireGuard's official wireguard-apple, plus wireguard-go built for iPhone
#  - TunnelKit 6.3.2 (GPLv3), OpenVPN parts only (see ci/TunnelKit-Package.swift)
set -euo pipefail
cd "$(dirname "$0")/.."
WG_TAG=1.0.16-27
WG_COMMIT=2fec12a6e1f6e3460b6ee483aa00ad29cddadab1
TK_TAG=v6.3.2
TK_COMMIT=2f2b9eb27804da5834ea9ede375b60d9ca9333c9

mkdir -p Vendor
if [ ! -d Vendor/wireguard-apple ]; then
  git clone -q --depth 1 --branch "$WG_TAG" https://github.com/WireGuard/wireguard-apple Vendor/wireguard-apple
fi
test "$(git -C Vendor/wireguard-apple rev-parse HEAD)" = "$WG_COMMIT"

if [ ! -d Vendor/tunnelkit ]; then
  git clone -q --depth 1 --branch "$TK_TAG" https://github.com/passepartoutvpn/tunnelkit Vendor/tunnelkit
fi
test "$(git -C Vendor/tunnelkit rev-parse HEAD)" = "$TK_COMMIT"
cp ci/TunnelKit-Package.swift Vendor/tunnelkit/Package.swift
rm -rf Vendor/tunnelkit/Package.resolved Vendor/tunnelkit/Tests \
  Vendor/tunnelkit/Sources/TunnelKitWireGuard Vendor/tunnelkit/Sources/TunnelKitWireGuardCore \
  Vendor/tunnelkit/Sources/TunnelKitWireGuardManager Vendor/tunnelkit/Sources/TunnelKitWireGuardAppExtension
echo "engines ready: wireguard-apple $WG_TAG, tunnelkit $TK_TAG"
