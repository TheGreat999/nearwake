"""Checks the reference encoder/decoder against spec/test-vectors.json.

Run: python3 -I -m unittest discover -s clients/linux -p 'test_*.py'
"""
import json
import pathlib
import sys
import unittest

HERE = pathlib.Path(__file__).resolve().parent
sys.path.insert(0, str(HERE))
import nearwake as nw  # noqa: E402

V = json.loads((HERE.parent.parent / "spec" / "test-vectors.json").read_text())
KEY = bytes.fromhex(V["key"])


class Vectors(unittest.TestCase):
    def test_requests(self):
        for name in ("request_ping", "request_app_action"):
            f = V[name]
            got = nw.encode_request(KEY, f["sender"], f["action"], f["arg"], f["counter"])
            self.assertEqual(got.hex(), f["hex"], name)
            self.assertEqual(len(got), 18)

    def test_responses_encode_and_decode(self):
        for name in ("response_ping_ok", "response_unsupported"):
            f = V[name]
            raw = bytes.fromhex(f["hex"])
            got = nw.encode_response(KEY, f["sender"], f["action"], f["status"], f["counter"],
                                     bytes.fromhex(f["data"]))
            self.assertEqual(got, raw, name)
            self.assertEqual(nw.decode_response(KEY, raw, f["sender"], f["action"], f["counter"]),
                             (f["status"], bytes.fromhex(f["data"])))

    def test_decode_rejects_tampering(self):
        f = V["response_ping_ok"]
        raw = bytearray(bytes.fromhex(f["hex"]))
        args = (f["sender"], f["action"], f["counter"])
        self.assertIsNone(nw.decode_response(bytes(32), bytes(raw), *args), "wrong key")
        self.assertIsNone(nw.decode_response(KEY, bytes(raw), f["sender"], f["action"], f["counter"] + 1),
                          "other request's counter")
        raw[10] ^= 1
        self.assertIsNone(nw.decode_response(KEY, bytes(raw), *args), "flipped data bit")


if __name__ == "__main__":
    unittest.main()
