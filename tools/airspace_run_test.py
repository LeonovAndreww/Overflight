#!/usr/bin/env python3
"""Check "/airspace ... run <command>" on a running server over RCON.

The command has to run once, at the point the aircraft was called to and at the
moment it is overhead; one that cannot run has to be refused, and /airspace
clear has to call off what is waiting. Needs 1.16.5 or later and takes a couple
of minutes. A server without players must not pause: pause-when-empty-seconds=0.
"""
import argparse
import re
import socket
import sys
import time

from rcon import pkt, rd

X, Y, Z = 100, 100, 200
TICKS_PER_SECOND = 20


class Server:
    def __init__(self, port, password):
        self.sock = socket.create_connection(("127.0.0.1", port), timeout=60)
        pkt(self.sock, 1, 3, password)
        if rd(self.sock)[0] != (1, 2):
            raise SystemExit("RCON authentication failed")

    def run(self, command, quiet=False):
        pkt(self.sock, 2, 2, command)
        body = rd(self.sock)[1]
        if not quiet:
            print(f"> {command}\n{body}", flush=True)
        return body

    def ticks(self):
        return int(re.search(r"\d+", self.run("time query gametime")).group())

    def is_block(self, x, block, quiet=False):
        return "passed" in self.run(f"execute if block {x} {Y} {Z} minecraft:{block}", quiet)


def check(what, ok):
    print(("ok: " if ok else "FAILED: ") + what, flush=True)
    if not ok:
        raise SystemExit(1)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("port", type=int)
    parser.add_argument("password")
    args = parser.parse_args()
    server = Server(args.port, args.password)

    server.run(f"forceload add {X} {Z}")
    for x in (X, X + 1, X + 2):
        server.run(f"setblock {x} {Y} {Z} minecraft:air")

    for bad in ("nonsense", "setblock ~ ~", "say", ""):
        reply = server.run(f"airspace spawn airliner_widebody run {bad}")
        check(f"'{bad}' is refused and no aircraft sent", "Put a" not in reply)

    server.run(f"execute positioned {X + 2} {Y} {Z} run "
               "airspace spawn airliner_widebody run setblock ~ ~ ~ minecraft:stone")
    reply = server.run("airspace clear")
    check("clear calls off the waiting command", "and 1 command waiting" in reply)

    server.run(f"execute positioned {X + 1} {Y} {Z} run airspace convoy 3 military_fighter vee run "
               "/setblock ~ ~ ~ minecraft:iron_block")
    ordered = server.ticks()
    reply = server.run(f"execute positioned {X} {Y} {Z} run airspace spawn military_transport 280 "
                       "90 smoking run setblock ~ ~ ~ minecraft:gold_block")
    seconds = int(re.search(r"Overhead in (\d+) s", reply).group(1))
    check("nothing happens at once", not server.is_block(X, "gold_block"))

    deadline = time.monotonic() + seconds * 4 + 60
    while not server.is_block(X, "gold_block", quiet=True):
        if time.monotonic() > deadline:
            check("the command ran", False)
        time.sleep(0.25)
    took = server.ticks() - ordered
    # The order, the poll and the clock are separate requests, a few ticks apart.
    check(f"it ran overhead: after {took} ticks, {seconds} s promised",
          abs(took - seconds * TICKS_PER_SECOND) <= 2 * TICKS_PER_SECOND)
    check("the formation's ran too", server.is_block(X + 1, "iron_block"))
    check("the one called off did not", not server.is_block(X + 2, "stone"))

    server.run(f"setblock {X} {Y} {Z} minecraft:air")
    time.sleep(3)
    check("it ran only once", not server.is_block(X, "gold_block"))
    check("nothing is left waiting", "waiting" not in server.run("airspace clear"))


if __name__ == "__main__":
    sys.exit(main())
