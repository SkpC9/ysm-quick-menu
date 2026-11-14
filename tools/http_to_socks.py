"""Minimal HTTP CONNECT -> SOCKS5 bridge.

Some Java tooling (notably the NeoForm runtime's java.net.http.HttpClient)
ignores the JVM's socksProxyHost setting but does honour an HTTP proxy. This
script listens as an HTTP proxy and tunnels every CONNECT request through a
SOCKS5 proxy.

Usage:
    python http_to_socks.py [listen_port] [socks_host] [socks_port]
Defaults: 18080 127.0.0.1 10808
"""

import asyncio
import struct
import sys

LISTEN_PORT = int(sys.argv[1]) if len(sys.argv) > 1 else 18080
SOCKS_HOST = sys.argv[2] if len(sys.argv) > 2 else "127.0.0.1"
SOCKS_PORT = int(sys.argv[3]) if len(sys.argv) > 3 else 10808


async def socks_connect(host: str, port: int):
    reader, writer = await asyncio.open_connection(SOCKS_HOST, SOCKS_PORT)
    writer.write(b"\x05\x01\x00")  # no auth
    await writer.drain()
    if await reader.readexactly(2) != b"\x05\x00":
        raise OSError("SOCKS5 handshake rejected")

    host_b = host.encode("idna")
    request = b"\x05\x01\x00\x03" + bytes([len(host_b)]) + host_b + struct.pack(">H", port)
    writer.write(request)
    await writer.drain()

    reply = await reader.readexactly(4)
    if reply[1] != 0:
        raise OSError("SOCKS5 connect failed: %d" % reply[1])
    atyp = reply[3]
    if atyp == 1:
        await reader.readexactly(4)
    elif atyp == 3:
        length = (await reader.readexactly(1))[0]
        await reader.readexactly(length)
    elif atyp == 4:
        await reader.readexactly(16)
    await reader.readexactly(2)  # port
    return reader, writer


async def pipe(src, dst):
    try:
        while True:
            data = await src.read(65536)
            if not data:
                break
            dst.write(data)
            await dst.drain()
    except Exception:
        pass
    finally:
        try:
            dst.close()
        except Exception:
            pass


async def handle(client_reader, client_writer):
    try:
        request_line = await client_reader.readline()
        if not request_line:
            return
        parts = request_line.split()
        if len(parts) < 3:
            return
        method, target, _ = parts
        while True:
            header = await client_reader.readline()
            if header in (b"\r\n", b"\n", b""):
                break
        if method.upper() != b"CONNECT":
            client_writer.write(b"HTTP/1.1 405 Method Not Allowed\r\n\r\n")
            await client_writer.drain()
            return
        host, _, port = target.decode("ascii").rpartition(":")
        remote_reader, remote_writer = await socks_connect(host, int(port))
        client_writer.write(b"HTTP/1.1 200 Connection Established\r\n\r\n")
        await client_writer.drain()
        await asyncio.gather(
            pipe(client_reader, remote_writer),
            pipe(remote_reader, client_writer),
        )
    except Exception:
        pass
    finally:
        try:
            client_writer.close()
        except Exception:
            pass


async def main():
    server = await asyncio.start_server(handle, "127.0.0.1", LISTEN_PORT)
    print("HTTP->SOCKS proxy listening on 127.0.0.1:%d -> %s:%d" % (LISTEN_PORT, SOCKS_HOST, SOCKS_PORT), flush=True)
    async with server:
        await server.serve_forever()


if __name__ == "__main__":
    asyncio.run(main())
