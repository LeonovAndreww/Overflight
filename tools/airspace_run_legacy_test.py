#!/usr/bin/env python3
"""Check "/airspace ... run <command>" on a server of Minecraft 1.12.2 or older.

Those have no /execute positioned and no reliable RCON, so commands go to the
server's console (a fifo) and the answers come from its log. The command has to
run once and when the aircraft is overhead, one that cannot run has to be
refused, and /airspace clear has to call off what is waiting.

With --blocks and the server's world directory it is also checked to run where
it was given, by a command block and by one in a minecart that has fallen away
since. For 1.7 and later, on a flat world with enable-command-block=true, and
within a minute of the server's start: without players the game stops moving
minecarts after that.
"""
import argparse
import gzip
from pathlib import Path
import re
import struct
import sys
import time

Y = 100


class Server:
    def __init__(self, console, log):
        self.console = console
        self.log = log
        self.asked = 0

    def send(self, command):
        with open(self.console, "w") as console:
            console.write(command + "\n")

    def lines(self):
        with open(self.log, errors="replace") as log:
            return log.read().splitlines()

    def said(self, text):
        """How many times the server's own /say said this, which is not the same as mentioning it."""
        return sum(line.rstrip().endswith("[Server] " + text) for line in self.lines())

    def run(self, command):
        """Runs a command and returns what the log gained from it."""
        self.asked += 1
        end = f"answered {self.asked}"
        before = len(self.lines())
        self.send(command)
        self.send("say " + end)
        wait(lambda: self.said(end), 30, f"an answer to '{command}'")
        answer = "\n".join(line for line in self.lines()[before:] if end not in line)
        print(f"> {command}\n{answer}", flush=True)
        return answer

    def is_gold(self, x, heights, z):
        return any("Successfully found" in self.run(f"testforblock {x} {y} {z} gold_block") for y in heights)


def check(what, ok):
    print(("ok: " if ok else "FAILED: ") + what, flush=True)
    if not ok:
        raise SystemExit(1)


def wait(until, seconds, what):
    deadline = time.monotonic() + seconds
    while not until():
        if time.monotonic() > deadline:
            check(what, False)
        time.sleep(0.1)


def world_spawn(server, world):
    """Where the world's spawn is: only the chunks around it are loaded without players."""
    server.run("save-all")
    level = gzip.decompress((Path(world) / "level.dat").read_bytes())
    return [struct.unpack(">i", level.split(b"\x03\x00\x06Spawn" + axis, 1)[1][:4])[0] for axis in (b"X", b"Z")]


def order_from_blocks(server, x, z):
    """
    One order from a command block, one from a minecart that is then left to fall.
    Returns the two places where a block of gold has to appear: a column and the heights in it that will do.
    """
    cart_x = x + 4
    for column in (x, cart_x):
        for y in range(Y - 1, Y + 4):
            server.run(f"setblock {column} {y} {z} air")
    server.run(f"setblock {x + 1} {Y} {z} air")
    order = "airspace spawn airliner_narrowbody run setblock ~ ~2 ~ gold_block"
    server.run(f'setblock {x} {Y} {z} command_block 0 replace {{Command:"{order}"}}')
    server.run(f"setblock {x + 1} {Y} {z} redstone_block")

    server.run(f"setblock {cart_x} {Y - 1} {z} redstone_block")
    server.run(f"setblock {cart_x} {Y} {z} activator_rail")
    cart = "commandblock_minecart" if "1.12" in version(server) else "MinecartCommandBlock"
    server.run(f'summon {cart} {cart_x} {Y} {z} {{Command:"{order}"}}')
    time.sleep(2)
    server.run(f"setblock {cart_x} {Y} {z} air")
    server.run(f"setblock {cart_x} {Y - 1} {z} air")
    # Before 1.8 a minecart on a rail counts as being in the block above it.
    return [("the block's", (x, [Y + 2], z)), ("the minecart's", (cart_x, [Y + 2, Y + 3], z))]


def version(server):
    found = re.search(r"Starting minecraft server version (\S+)", "\n".join(server.lines()))
    return found.group(1) if found else ""


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("console", help="the fifo the server reads its console from")
    parser.add_argument("log")
    parser.add_argument("--blocks", metavar="WORLD")
    args = parser.parse_args()
    server = Server(args.console, args.log)

    for bad in ("nonsense", "nonsense with words", ""):
        answer = server.run(f"airspace spawn airliner_widebody run {bad}")
        check(f"'{bad}' is refused and no aircraft sent", "Put a" not in answer)
    check("clear takes no command", "Cleared" not in server.run("airspace clear run say cleared"))

    server.run("airspace spawn airliner_widebody run say called off")
    check("clear calls off the waiting command", "and 1 command waiting" in server.run("airspace clear"))

    golden = order_from_blocks(server, *world_spawn(server, args.blocks)) if args.blocks else []
    server.run("airspace convoy 3 military_fighter vee run /say formation overhead")
    answer = server.run("airspace spawn military_transport 280 90 smoking run say transport overhead")
    ordered = time.monotonic()
    seconds = int(re.search(r"Overhead in (\d+) s", answer).group(1))
    check("nothing happens at once", not server.said("transport overhead"))
    for whose, place in golden:
        check(f"{whose} neither", not server.is_gold(*place))

    wait(lambda: server.said("transport overhead"), seconds * 2 + 30, "the command ran")
    took = time.monotonic() - ordered
    # A server that cannot keep up is late by the clock, though not by its ticks; it is never early.
    check(f"it ran overhead: after {took:.0f} s, {seconds} s promised", seconds - 3 <= took <= seconds * 1.5)
    time.sleep(10)
    for whose, place in golden:
        check(f"{whose} ran where it was given", server.is_gold(*place))
    check("the formation's ran once", server.said("formation overhead") == 1)
    check("the transport's ran once", server.said("transport overhead") == 1)
    check("the one called off did not", server.said("called off") == 0)
    check("nothing is left waiting", "waiting" not in server.run("airspace clear"))


if __name__ == "__main__":
    sys.exit(main())
