#!/usr/bin/env python3
"""Run commands against a local Minecraft RCON server."""
import argparse
import socket
import struct

MAX_FRAME_BYTES = 1024 * 1024


def pkt(sock, request_id, kind, body):
    frame = struct.pack("<ii", request_id, kind) + body.encode() + b"\0\0"
    sock.sendall(struct.pack("<i", len(frame)) + frame)


def recv_exact(sock, size):
    data = bytearray()
    while len(data) < size:
        chunk = sock.recv(size - len(data))
        if not chunk:
            raise EOFError(f"RCON stream ended after {len(data)} of {size} bytes")
        data.extend(chunk)
    return data


def rd(sock):
    size, = struct.unpack("<i", recv_exact(sock, 4))
    if not 10 <= size <= MAX_FRAME_BYTES:
        raise ValueError(f"Invalid RCON frame size: {size}")
    data = recv_exact(sock, size)
    if data[-2:] != b"\0\0":
        raise ValueError("Missing RCON frame terminator")
    return struct.unpack("<ii", data[:8]), data[8:-2].decode(errors="replace")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("port", type=int)
    parser.add_argument("password")
    parser.add_argument("commands", nargs="+")
    args = parser.parse_args()
    try:
        with socket.create_connection(("127.0.0.1", args.port), timeout=30) as sock:
            pkt(sock, 1, 3, args.password)
            if rd(sock)[0] != (1, 2):
                parser.exit(1, "RCON authentication failed\n")
            failed = False
            for command in args.commands:
                pkt(sock, 2, 2, command)
                response, body = rd(sock)
                if response != (2, 0):
                    raise ValueError("Unexpected RCON command response")
                print(f"> {command}\n{body}", flush=True)
                failed |= "Unknown" in body or "Incorrect" in body
            return int(failed)
    except (OSError, EOFError, ValueError) as exc:
        parser.exit(1, f"RCON error: {exc}\n")


if __name__ == "__main__":
    raise SystemExit(main())
