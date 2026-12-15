"""Samples the VPN Gate public list several times and reports which countries appear."""
import base64, collections, re, sys, time, urllib.request

SRC = ["https://www.vpngate.net/api/iphone/", "http://www.vpngate.net/api/iphone/"]
rounds = int(sys.argv[1]) if len(sys.argv) > 1 else 6
seen = {}
for r in range(rounds):
    text = None
    for u in SRC:
        try:
            text = urllib.request.urlopen(urllib.request.Request(u, headers={"User-Agent": "Mozilla/5.0"}), timeout=40).read().decode("utf-8", "ignore")
            break
        except Exception as e:
            print("fetch failed", u, e)
    if not text:
        continue
    n = 0
    for line in text.splitlines():
        if not line or line[0] in "*#":
            continue
        f = line.split(",")
        if len(f) < 15:
            continue
        cfg = base64.b64decode(f[-1] + "==").decode("utf-8", "ignore")
        m = re.search(r"(?m)^\s*proto\s+(\w+)", cfg)
        seen[(f[1], m.group(1) if m else "?")] = (f[6], f[5])
        n += 1
    print(f"round {r}: {n} servers, {len(seen)} unique so far")
    if r < rounds - 1:
        time.sleep(90)

by = collections.Counter(cc for cc, _ in seen.values())
names = {cc: name for cc, name in seen.values()}
print("COUNTRIES", len(by))
for cc, c in by.most_common():
    print(f"{cc} {names[cc]}: {c}")
for want in ["IN", "US", "GB", "BD"]:
    print("WANT", want, by.get(want, 0))
