import struct
import unittest

import rcon


class FragmentedStream:
    def __init__(self, data):
        self.data = bytearray(data)

    def recv(self, size):
        size = min(size, 2)
        chunk = bytes(self.data[:size])
        del self.data[:size]
        return chunk


class RconTests(unittest.TestCase):
    def test_reads_split_header_and_body(self):
        data = struct.pack("<iii", 12, 2, 0) + b"ok\0\0"
        self.assertEqual(rcon.rd(FragmentedStream(data)), ((2, 0), "ok"))

    def test_reports_eof_in_header_and_body(self):
        for data in (b"\x0c", struct.pack("<iii", 12, 2, 0) + b"ok"):
            with self.subTest(data=data), self.assertRaises(EOFError):
                rcon.rd(FragmentedStream(data))

    def test_rejects_invalid_frame(self):
        for data in (struct.pack("<i", 9), struct.pack("<i", rcon.MAX_FRAME_BYTES + 1),
                     struct.pack("<iii", 10, 2, 0) + b"xx"):
            with self.subTest(data=data), self.assertRaises(ValueError):
                rcon.rd(FragmentedStream(data))
