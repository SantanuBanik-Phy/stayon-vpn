"""
Minimal HTTP-CONNECT + SOCKS5 proxy for the emulator test. Both require the login given on the
command line, so the test proves Openlane sends it. Every tunnel it opens is printed to stdout.

    python3 testproxy.py PORT USER PASS
"""
import asyncio, base64, sys

PORT, USER, PASS = int(sys.argv[1]), sys.argv[2], sys.argv[3]
TOKEN = base64.b64encode(f"{USER}:{PASS}".encode()).decode()


def log(*a):
    print(*a, flush=True)


async def pipe(r, w):
    try:
        while True:
            data = await r.read(65536)
            if not data:
                break
            w.write(data)
            await w.drain()
    except Exception:
        pass
    finally:
        try:
            w.close()
        except Exception:
            pass


async def tunnel(cr, cw, host, port, kind, ok_reply):
    try:
        sr, sw = await asyncio.wait_for(asyncio.open_connection(host, port), 15)
    except Exception as e:
        log(f"{kind} CONNECT {host}:{port} failed: {e}")
        return False
    log(f"{kind} tunnel open to {host}:{port}")
    cw.write(ok_reply)
    await cw.drain()
    await asyncio.gather(pipe(cr, sw), pipe(sr, cw))
    log(f"{kind} tunnel closed {host}:{port}")
    return True


async def http(cr, cw, first):
    head = first + await cr.readuntil(b"\r\n\r\n")
    lines = head.decode("latin-1").split("\r\n")
    method, target = lines[0].split(" ")[:2]
    auth = next((l.split(":", 1)[1].strip() for l in lines[1:] if l.lower().startswith("proxy-authorization:")), "")
    if auth != f"Basic {TOKEN}":
        log(f"HTTP {method} {target}: rejected login ({'none' if not auth else 'wrong'})")
        cw.write(b'HTTP/1.1 407 Proxy Authentication Required\r\nProxy-Authenticate: Basic realm="e2e"\r\nContent-Length: 0\r\n\r\n')
        await cw.drain()
        cw.close()
        return
    if method != "CONNECT":
        cw.write(b"HTTP/1.1 405 Method Not Allowed\r\nContent-Length: 0\r\n\r\n")
        cw.close()
        return
    host, port = target.rsplit(":", 1)
    await tunnel(cr, cw, host.strip("[]"), int(port), "HTTP", b"HTTP/1.1 200 Connection established\r\n\r\n")


async def socks(cr, cw):
    n = (await cr.readexactly(1))[0]
    methods = await cr.readexactly(n)
    if 2 not in methods:
        log("SOCKS5: client offered no login, rejected")
        cw.write(b"\x05\xff")
        await cw.drain()
        cw.close()
        return
    cw.write(b"\x05\x02")
    await cw.drain()
    await cr.readexactly(1)
    u = (await cr.readexactly((await cr.readexactly(1))[0])).decode()
    p = (await cr.readexactly((await cr.readexactly(1))[0])).decode()
    if (u, p) != (USER, PASS):
        log("SOCKS5: wrong login")
        cw.write(b"\x01\x01")
        await cw.drain()
        cw.close()
        return
    cw.write(b"\x01\x00")
    await cw.drain()
    ver, cmd, _, atyp = await cr.readexactly(4)
    if atyp == 1:
        host = ".".join(str(b) for b in await cr.readexactly(4))
    elif atyp == 3:
        host = (await cr.readexactly((await cr.readexactly(1))[0])).decode()
    else:
        import ipaddress
        host = str(ipaddress.IPv6Address(await cr.readexactly(16)))
    port = int.from_bytes(await cr.readexactly(2), "big")
    if cmd != 1:
        log(f"SOCKS5: command {cmd} not supported")
        cw.write(b"\x05\x07\x00\x01\x00\x00\x00\x00\x00\x00")
        cw.close()
        return
    if not await tunnel(cr, cw, host, port, "SOCKS5", b"\x05\x00\x00\x01\x00\x00\x00\x00\x00\x00"):
        cw.write(b"\x05\x05\x00\x01\x00\x00\x00\x00\x00\x00")
        cw.close()


async def handle(cr, cw):
    peer = cw.get_extra_info("peername")
    try:
        first = await cr.readexactly(1)
        if first == b"\x05":
            await socks(cr, cw)
        else:
            await http(cr, cw, first)
    except Exception as e:
        log(f"client {peer}: {e!r}")
        try:
            cw.close()
        except Exception:
            pass


async def main():
    server = await asyncio.start_server(handle, "0.0.0.0", PORT)
    log(f"test proxy on :{PORT} (HTTP CONNECT + SOCKS5, login required)")
    async with server:
        await server.serve_forever()


asyncio.run(main())
