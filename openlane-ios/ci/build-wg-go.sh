#!/bin/bash
# Builds wireguard-go (libwg-go.a, the WireGuard engine WireGuardKit links against) for
# iPhone (arm64) and the iPhone simulator (arm64), into openlane-ios/Vendor/wg-go/<sdk>/.
# Needs Go (see openlane-ios.yml for the version) and Xcode.
set -euo pipefail
cd "$(dirname "$0")/.."
SRC="$PWD/Vendor/wireguard-apple/Sources/WireGuardKitGo"
OUT="$PWD/Vendor/wg-go"
MIN_IOS=16.0
WORK="$(mktemp -d)"

# Same Go runtime patch as WireGuard's own app: timers keep counting while the phone sleeps,
# so the tunnel re-handshakes right after waking.
REAL_GOROOT="$(go env GOROOT)"
export GOROOT="$WORK/goroot"
rsync -a --delete --exclude=pkg/obj/go-build "$REAL_GOROOT/" "$GOROOT/"
if cat "$SRC"/goruntime-*.diff | patch -p1 -f -N -r- -d "$GOROOT"; then
  echo "Go runtime patched (boottime over monotonic)"
else
  echo "::warning::Go runtime patch did not apply; WireGuard timers may pause during sleep"
fi
export GOFLAGS=-mod=mod
export GOCACHE="$WORK/cache"

build() { # sdk target-triple output
  local sdk="$1" triple="$2" dest="$3" sysroot
  sysroot="$(xcrun --sdk "$sdk" --show-sdk-path)"
  mkdir -p "$(dirname "$dest")"
  (
    cd "$SRC"
    CGO_ENABLED=1 GOOS=ios GOARCH=arm64 \
    CC="$(xcrun --sdk "$sdk" --find clang)" \
    CGO_CFLAGS="-isysroot $sysroot -target $triple" \
    CGO_LDFLAGS="-isysroot $sysroot -target $triple" \
    go build -ldflags=-w -trimpath -o "$dest" -buildmode c-archive
  )
  rm -f "${dest%.a}.h"
  echo "built $dest ($(du -h "$dest" | cut -f1))"
}

build iphoneos "arm64-apple-ios$MIN_IOS" "$OUT/iphoneos/libwg-go.a"
build iphonesimulator "arm64-apple-ios$MIN_IOS-simulator" "$OUT/iphonesimulator/libwg-go.a"
