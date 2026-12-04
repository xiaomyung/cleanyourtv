#!/usr/bin/env python3
"""A paired test client for the phone remote's Shield end (shield/helper, RemoteService).

    TV_HOST=<shield ip> remote/test/rc.py pair CODE            pair this computer (code from the TV's pairing
                                                               screen); keeps the secret in remote/test/pc.json
    TV_HOST=<shield ip> remote/test/rc.py send LINE [LINE...]  sign in, send the lines, print what comes back for 2.5 s
    TV_HOST=<shield ip> remote/test/rc.py tests                the protocol checks against a live, paired Shield

pc.json holds this computer's pairing secret: it is gitignored, and anyone holding it can press keys on the TV.
The protocol is described in remote/README.md.
"""
import base64
import hashlib
import hmac
import json
import os
import socket
import sys
import time

PORT = 7373
KEEP = os.path.join(os.path.dirname(os.path.abspath(__file__)), "pc.json")
HOST = ""


class Lines:
    """Line reading that survives a timeout (a file object made from a socket does not)."""

    def __init__(self, s):
        self.s = s
        self.buf = b""

    def write(self, data):
        self.s.sendall(data)

    def readline(self):
        """One line with its newline; None on a timeout, "" when the connection is gone."""
        while b"\n" not in self.buf:
            try:
                got = self.s.recv(65536)
            except socket.timeout:
                return None
            except OSError:
                return ""
            if not got:
                return ""
            self.buf += got
        line, self.buf = self.buf.split(b"\n", 1)
        return line.decode() + "\n"


def connect():
    """A new connection and the number the Shield's "hello" asks this side to sign."""
    s = socket.create_connection((HOST, PORT), 5)
    s.settimeout(5)
    f = Lines(s)
    hello = (f.readline() or "").split()
    if len(hello) < 2 or hello[0] != "hello":
        sys.exit(f"no hello from {HOST}:{PORT}")
    return s, f, hello[1]


def say(f, line):
    f.write((line + "\n").encode())


def hear(f):
    line = f.readline()
    return line if line in (None, "") else line.rstrip("\n")


def kept():
    try:
        with open(KEEP) as file:
            return json.load(file)
    except FileNotFoundError:
        sys.exit(f"not paired: run '{sys.argv[0]} pair CODE' first")


def sign(secret, number):
    return hmac.new(base64.b64decode(secret), number.encode(), hashlib.sha256).hexdigest()


def auth():
    k = kept()
    s, f, nonce = connect()
    say(f, f"auth {k['id']} {sign(k['secret'], nonce)}")
    ok = hear(f)
    if ok != "ok":
        raise SystemExit(f"auth refused: {ok}")
    return s, f


def drain(f, s, seconds):
    """Every line that arrives within the given time (less if the connection ends)."""
    out = []
    end = time.time() + seconds
    while time.time() < end:
        s.settimeout(max(0.05, end - time.time()))
        line = hear(f)
        if line is None:
            continue
        if line == "":
            break
        out.append(line)
    return out


def wait_closed(f, s, limit):
    """Seconds until the Shield closes the line, or None if it is still open after limit seconds."""
    t = time.time()
    while time.time() - t < limit:
        s.settimeout(1)
        if hear(f) == "":
            return time.time() - t
    return None


def pair(code):
    s, f, _ = connect()
    did = os.urandom(12).hex()
    say(f, f"pair {code} {did} pc")
    t = hear(f) or ""
    print("paired" if t.startswith("token ") else t or "no answer")
    if t.startswith("token "):
        with open(KEEP, "w") as file:
            json.dump({"id": did, "secret": t.split()[1]}, file)
        os.chmod(KEEP, 0o600)
        print(hear(f))
    s.close()


def send(lines):
    s, f = auth()
    for line in lines:
        say(f, line)
    for line in drain(f, s, 2.5):
        print(line if len(line) < 160 else line[:160] + "...")
    s.close()


def check(name, good, detail=""):
    print(("PASS " if good else "FAIL ") + name + (f"  [{detail}]" if detail else ""))


def np_ok(line):
    """'np none', or 'np play|pause POS DUR SPEED PACKAGE TITLE ARTIST ART SEEK'."""
    w = line.split()
    if len(w) < 2:
        return False
    if w[1] == "none":
        return len(w) == 2
    try:
        float(w[4])
    except (IndexError, ValueError):
        return False
    art = w[8] if len(w) > 8 else ""
    return (w[1] in ("play", "pause") and len(w) == 10 and w[2].isdigit() and w[3].isdigit()
            and (art == "-" or (len(art) == 10 and all(c in "0123456789abcdef" for c in art)))
            and w[9] in ("0", "1"))


def tests():
    k = kept()
    key = base64.b64decode(k["secret"])

    s, f, _ = connect()
    say(f, f"auth {k['id']} {'0' * 64}")
    check("wrong signature refused", hear(f) == "no pairing")
    s.close()

    s, f, _ = connect()
    say(f, f"pair 000000 {os.urandom(12).hex()} x")
    check("pair with no window refused", hear(f) == "no pairing")
    s.close()

    # Asked with a number of ours, the Shield proves it holds our secret: "ok" + HMAC over "shield NUMBER".
    s, f, nonce = connect()
    mine = os.urandom(16).hex()
    say(f, f"auth {k['id']} {sign(k['secret'], nonce)} {mine}")
    ok = hear(f)
    proof = hmac.new(key, f"shield {mine}".encode(), hashlib.sha256).hexdigest()
    check("Shield proves itself", ok == "ok " + proof, (ok or "")[:20])

    # The same id signing in again ends the older line at once.
    s2, _ = auth()
    t = time.time()
    gone = False
    while time.time() - t < 3:
        s.settimeout(0.5)
        if hear(f) == "":
            gone = True
            break
    check("older line of the same id closed", gone, f"{time.time() - t:.1f}s")
    s.close()
    s2.close()

    # An endless first line, before signing in.
    s, f, _ = connect()
    try:
        f.write(b"a" * 20000)
        time.sleep(1)
        f.write(b"a" * 20000)
        closed = hear(f) in ("", "no pairing")
    except OSError:
        closed = True
    check("endless first line dropped", closed)
    s.close()

    # Silence before signing in is cut.
    s, f, _ = connect()
    t = time.time()
    s.settimeout(25)
    line = hear(f)
    check("silent unpaired connection cut", line in ("", "no pairing") and time.time() - t < 22,
          f"{time.time() - t:.0f}s {line!r}")
    s.close()

    # State on connect, what plays, the cover, keys.
    s, f = auth()
    first = drain(f, s, 1.0)
    check("state on connect", any(x.startswith("vol ") for x in first), " | ".join(x[:40] for x in first))
    np = [x for x in first if x.startswith("np ")]
    check("np after auth", len(np) >= 1 and np_ok(np[0]), np[0][:120] if np else "none sent")
    awake = [x for x in first if x.startswith("awake ")]
    check("awake after auth", awake in (["awake 1"], ["awake 0"]), " | ".join(awake) or "none sent")
    say(f, "art")
    art = [x for x in drain(f, s, 2) if x.startswith("art ")]
    check("art answered", len(art) == 1 and (art[0] == "art -" or len(art[0].split()) == 3), art[0][:60] if art else "")
    t = time.time()
    for _ in range(20):
        say(f, "p 59")   # left Shift: does nothing visible
    say(f, "ping")
    got = drain(f, s, 2)
    check("20 presses then pong", "pong" in got, f"{(time.time() - t) * 1000:.0f} ms incl. 2 s drain")
    check("no 'no injector'", "no injector" not in got)

    # Junk lines are ignored and the connection stays.
    for junk in ["d 99999", "p -1", "app ../../x", "app com.android.settings;reboot", "t !!!", "find ***", "vol abc",
                 "icon a b", "seek -5", "seek abc", "seek 99999999999", "art x", "x" * 5000]:
        say(f, junk)
    say(f, "ping")
    check("junk ignored, still alive", "pong" in drain(f, s, 2))

    say(f, "apps")
    apps = [x.split()[1] for x in drain(f, s, 2) if x.startswith("app ")]
    check("apps = dock", len(apps) > 0, ",".join(a.split(".")[-1] for a in apps))

    # A signed-in connection that says nothing is cut after about 15 s.
    gone = wait_closed(f, s, 24)
    check("silent paired connection cut at ~15 s", gone is not None and 12 < gone < 20, f"{gone}")
    s.close()

    # "slow N": this connection's silence limit, 15 to 120 s, answered with the limit now in force.
    s, f = auth()
    drain(f, s, 1.0)

    def slow(n):
        say(f, f"slow {n}")
        return [x for x in drain(f, s, 1.5) if x.startswith("slow ")]

    check("slow capped at 120", slow(999) == ["slow 120"])
    check("slow 0 back to 15", slow(0) == ["slow 15"])
    check("junk slow ignored", slow("-1") == [] and slow("x") == [] and slow(12345) == [])
    check("slow 25 answered", slow(25) == ["slow 25"])
    drain(f, s, 19)
    say(f, "ping")
    check("slow: alive after 20 s of silence", "pong" in drain(f, s, 2))
    gone = wait_closed(f, s, 40)
    check("slow: silent connection cut at ~25 s", gone is not None and 22 < gone < 30, f"{gone}")
    s.close()


def main(argv):
    global HOST
    if len(argv) < 2 or argv[1] not in ("pair", "send", "tests") or (argv[1] == "pair" and len(argv) != 3):
        sys.exit(__doc__)
    HOST = os.environ.get("TV_HOST") or sys.exit("set TV_HOST=<shield ip>")
    if argv[1] == "pair":
        pair(argv[2])
    elif argv[1] == "send":
        send(argv[2:])
    else:
        tests()


if __name__ == "__main__":
    main(sys.argv)
