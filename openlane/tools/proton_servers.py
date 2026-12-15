#!/usr/bin/env python3
"""
Builds proton.json: Proton VPN's FREE OpenVPN servers (no secrets) for Openlane.

Sources (both public, MIT licensed):
  * server list   - github.com/qdm12/gluetun-servers  pkg/servers/protonvpn.json
                    (refreshed monthly by the gluetun project from Proton's own API)
  * CA + tls-crypt - github.com/qdm12/gluetun  internal/provider/protonvpn/openvpnconf.go
                    (the same CA certificate and tls-crypt key that are in every Proton
                    OpenVPN config file; they are not per-user secrets)

Nobody's Proton login is in here. Each person types their own OpenVPN username and password
into the app, which keeps them encrypted on their phone.

    python3 proton_servers.py OUT.json
"""
import json, re, sys, textwrap, time, urllib.request

SERVERS = "https://raw.githubusercontent.com/qdm12/gluetun-servers/main/pkg/servers/protonvpn.json"
CONF = "https://raw.githubusercontent.com/qdm12/gluetun/master/internal/provider/protonvpn/openvpnconf.go"

CODES = {
    "United States": "US", "Netherlands": "NL", "Japan": "JP", "Singapore": "SG", "Canada": "CA",
    "Romania": "RO", "Mexico": "MX", "Norway": "NO", "Switzerland": "CH", "Poland": "PL",
    "Germany": "DE", "United Kingdom": "GB", "India": "IN", "Bangladesh": "BD", "France": "FR",
}


def get(url, tries=4):
    for i in range(tries):
        try:
            req = urllib.request.Request(url, headers={"User-Agent": "openlane-ci"})
            with urllib.request.urlopen(req, timeout=60) as r:
                return r.read().decode("utf-8")
        except Exception as e:  # noqa: BLE001
            print(f"fetch {url} failed ({e}), retry {i + 1}", file=sys.stderr)
            time.sleep(3 * (i + 1))
    raise SystemExit(f"could not download {url}")


def pem(b64, kind):
    return f"-----BEGIN {kind}-----\n" + "\n".join(textwrap.wrap(b64, 64)) + f"\n-----END {kind}-----\n"


def main(out):
    conf = get(CONF)
    ca = re.search(r'CAs:\s*\[\]string\{"([A-Za-z0-9+/=]+)"\}', conf)
    tc = re.search(r'TLSCrypt:\s*"([0-9a-f]+)"', conf)
    if not ca or not tc or len(tc.group(1)) != 512:
        raise SystemExit("could not find Proton's CA / tls-crypt key in gluetun's source")
    key_hex = tc.group(1)
    static_key = "-----BEGIN OpenVPN Static key V1-----\n" + "\n".join(
        key_hex[i:i + 32] for i in range(0, 512, 32)) + "\n-----END OpenVPN Static key V1-----\n"

    data = json.loads(get(SERVERS))
    rows, seen = [], set()
    for s in data.get("servers", []):
        if s.get("vpn") != "openvpn" or not s.get("free"):
            continue
        ips = [ip for ip in s.get("ips", []) if ":" not in ip]
        name = s.get("server_name", "")
        if not ips or not name or name in seen:
            continue
        seen.add(name)
        cc = CODES.get(s.get("country", ""), "")
        if not cc:
            print("unknown country", s.get("country"), file=sys.stderr)
            continue
        rows.append({
            "name": name, "cc": cc, "city": s.get("city", ""), "host": s.get("hostname", ""),
            "ip": ips[0], "tcp": bool(s.get("tcp")), "udp": bool(s.get("udp")),
        })
    rows.sort(key=lambda r: (r["cc"], r["city"], int(re.sub(r"\D", "", r["name"]) or 0)))
    if len(rows) < 20:
        raise SystemExit(f"only {len(rows)} free servers found, refusing to publish")
    doc = {
        "version": 1,
        "updated": int(time.time()),
        "listUpdated": data.get("timestamp", 0),
        "source": "gluetun-servers (MIT), Proton VPN free servers",
        "ca": pem(ca.group(1), "CERTIFICATE"),
        "tlsCrypt": static_key,
        "servers": rows,
    }
    with open(out, "w") as f:
        json.dump(doc, f, separators=(",", ":"))
    counts = {}
    for r in rows:
        counts[r["cc"]] = counts.get(r["cc"], 0) + 1
    print(f"wrote {out}: {len(rows)} free servers", dict(sorted(counts.items(), key=lambda kv: -kv[1])))


if __name__ == "__main__":
    main(sys.argv[1] if len(sys.argv) > 1 else "proton.json")
