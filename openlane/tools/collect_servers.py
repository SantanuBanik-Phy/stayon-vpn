"""
Openlane free-server collector. Runs on GitHub Actions every 30 minutes.

VPN Gate's public list shows about 100 servers at a time and rotates them, while most other
volunteer servers keep running. This merges every server seen in the last 36 hours, drops ones
that stop answering, and writes servers.csv ("lastSeenMillis|<VPN Gate CSV line>") for the app.
"""
import base64, concurrent.futures, re, socket, sys, time, urllib.request

SOURCES = ["https://www.vpngate.net/api/iphone/", "http://www.vpngate.net/api/iphone/"]
KEEP_MS = 36 * 3600 * 1000
# Countries people ask for most and VPN Gate rarely shows: keep them for a week while they answer.
PRIORITY = {"IN", "GB", "BD", "US"}
PRIORITY_KEEP_MS = 7 * 24 * 3600 * 1000
UA = {"User-Agent": "Mozilla/5.0 (OpenlaneCollector)"}


def fetch(url, timeout=40):
    return urllib.request.urlopen(urllib.request.Request(url, headers=UA), timeout=timeout).read().decode("utf-8", "ignore")


def parse(line):
    f = line.split(",")
    if len(f) < 15 or not f[-1].strip():
        return None
    try:
        cfg = base64.b64decode(f[-1].strip() + "==").decode("utf-8", "ignore")
    except Exception:
        return None
    m = re.search(r"(?m)^\s*remote\s+(\S+)\s+(\d+)(?:\s+(\w+))?", cfg)
    if not m:
        return None
    p = (m.group(3) or (re.search(r"(?m)^\s*proto\s+(\w+)", cfg) or [None, "udp"])[1]).lower()
    proto = "tcp" if p.startswith("tcp") else "udp"
    return {"id": f"{f[1]}:{m.group(2)}:{proto}", "ip": f[1], "port": int(m.group(2)), "proto": proto, "cc": f[6].upper()}


def alive(s):
    ports = [s["port"]] if s["proto"] == "tcp" else [443, s["port"], 1194, 995, 992]
    for port in dict.fromkeys(ports):
        try:
            with socket.create_connection((s["ip"], port), timeout=3):
                return True
        except OSError:
            pass
    return False


def main(prev_path, out_path, rounds):
    now = int(time.time() * 1000)
    seen = {}  # id -> [lastSeen, line, info]
    try:
        for raw in open(prev_path, encoding="utf-8", errors="ignore"):
            raw = raw.strip()
            if not raw or raw[0] in "#*" or "|" not in raw[:20]:
                continue
            at, line = raw.split("|", 1)
            info = parse(line)
            if info and now - int(at) < (PRIORITY_KEEP_MS if info["cc"] in PRIORITY else KEEP_MS):
                seen[info["id"]] = [int(at), line, info]
    except FileNotFoundError:
        pass
    print("previous list:", len(seen))

    fresh = set()
    for r in range(rounds):
        text = None
        for u in SOURCES:
            try:
                text = fetch(u)
                break
            except Exception as e:
                print("fetch failed", u, e)
        if text:
            for line in text.splitlines():
                line = line.strip()
                if not line or line[0] in "*#":
                    continue
                info = parse(line)
                if info:
                    seen[info["id"]] = [now, line, info]
                    fresh.add(info["id"])
        if r < rounds - 1:
            time.sleep(75)
    print("fresh from VPN Gate:", len(fresh))

    # Re-check remembered servers the official list isn't showing right now.
    old = [v for k, v in seen.items() if k not in fresh]
    with concurrent.futures.ThreadPoolExecutor(64) as ex:
        results = list(ex.map(lambda v: alive(v[2]), old))
    dropped = 0
    for v, ok in zip(old, results):
        if ok:
            v[0] = now
        elif now - v[0] > (48 if v[2]["cc"] in PRIORITY else 6) * 3600 * 1000:
            del seen[v[2]["id"]]
            dropped += 1
    print("re-checked:", len(old), "alive:", sum(results), "dropped:", dropped)

    by = {}
    for v in seen.values():
        by[v[2]["cc"]] = by.get(v[2]["cc"], 0) + 1
    summary = " ".join(f"{k}:{n}" for k, n in sorted(by.items(), key=lambda x: -x[1]))
    with open(out_path, "w", encoding="utf-8") as out:
        out.write(f"# Openlane server list {time.strftime('%Y-%m-%dT%H:%M:%SZ', time.gmtime())} servers={len(seen)} {summary}\n")
        for v in sorted(seen.values(), key=lambda v: -v[0]):
            out.write(f"{v[0]}|{v[1]}\n")
    print("wrote", len(seen), "servers in", len(by), "countries:", summary)


if __name__ == "__main__":
    main(sys.argv[1], sys.argv[2], int(sys.argv[3]) if len(sys.argv) > 3 else 3)
