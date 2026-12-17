#!/usr/bin/env python3
"""
Pretend to be a Pioneer SPH-10BT so SPH Buttons can be tested at a desk, over Wi-Fi.

On the phone: SPH Buttons > Testing > "Test stereo over Wi-Fi". Then on the PC:

    python stereo_sim.py 192.168.1.23          (the address the app shows)

Type commands such as:  navi   music hold   knob right 3   source app   next   quit
Type "help" for the list. A script can be run instead of typing:

    python stereo_sim.py 192.168.1.23 --script "navi; wait 2; music; wait 1; mail hold"

Only Python 3's standard library is used. The protocol follows docs/PROTOCOL.md.
"""
import argparse
import socket
import sys
import threading
import time

DLE, STX, ETX = 0x9F, 0x02, 0x03

SOURCES = {"radio": 0, "dab": 1, "usb": 5, "aux": 6, "bt": 7, "bluetooth": 7, "off": 9,
           "spotify": 11, "app": 12, "speech": 15, "tts": 15}
SOURCE_NAMES = {0: "Radio", 1: "DAB", 2: "SiriusXM", 3: "HD Radio", 4: "CD", 5: "USB", 6: "AUX",
                7: "Bluetooth audio", 8: "Phone", 9: "Off", 10: "Pandora", 11: "Spotify", 12: "App",
                13: "iPod", 14: "Traffic", 15: "Speech", 16: "Voice"}
BUTTONS = {"back": 0, "music": 1, "navi": 2, "nav": 2, "phone": 3, "mail": 5, "messages": 5,
           "voice": 6, "mic": 6, "app": 7}
MEDIA = {"playpause": 0, "play": 1, "pause": 2, "next": 3, "prev": 4, "previous": 4,
         "ff": 5, "rew": 6, "repeat": 7, "shuffle": 8}
KNOB = {"push": 0, "right": 1, "left": 2}
INFO_FIELDS = {0: "title", 1: "artist", 2: "album", 3: "genre"}


def checksum(ident, typ, data):
    c = ident ^ typ
    for b in data:
        c ^= b
    return c & 0xFF


def encode(ident, typ, d0, *payload):
    data = bytes([d0]) + bytes(payload)
    body = bytes([ident, typ]) + data + bytes([checksum(ident, typ, data)])
    out = bytearray([DLE, STX])
    for b in body:
        if b == DLE:
            out.append(DLE)
        out.append(b)
    out += bytes([DLE, ETX])
    return bytes(out)


class Parser:
    """Turns the byte stream into (id, type, data) tuples; drops bad frames."""

    def __init__(self):
        self.state, self.body, self.esc = 0, bytearray(), False

    def feed(self, chunk):
        frames = []
        for b in chunk:
            if self.state == 0:
                if b == DLE:
                    self.state = 1
            elif self.state == 1:
                if b == STX:
                    self.state, self.body, self.esc = 2, bytearray(), False
                elif b != DLE:
                    self.state = 0
            else:
                if not self.esc:
                    if b == DLE:
                        self.esc = True
                    else:
                        self.body.append(b)
                    continue
                self.esc = False
                if b == DLE:
                    self.body.append(b)
                elif b == ETX:
                    body, self.state = bytes(self.body), 0
                    if len(body) >= 4 and checksum(body[0], body[1], body[2:-1]) == body[-1]:
                        frames.append((body[0], body[1], body[2:-1]))
                    else:
                        print("  (dropped a bad frame from the phone)")
                elif b == STX:
                    self.body = bytearray()
                else:
                    self.state = 0
        return frames


class Stereo:
    def __init__(self, sock, version, model, quiet):
        self.sock, self.version, self.model, self.quiet = sock, version, model, quiet
        self.lock = threading.Lock()
        self.ready = threading.Event()
        self.closed = threading.Event()
        self.source = 7
        self.song = {}

    def send(self, frame):
        with self.lock:
            self.sock.sendall(frame)

    def status(self):
        self.send(encode(0x11, 0x00, 0x00, 1, self.source, 0))

    # ---------------------------------------------------------------- replies to the phone

    def answer(self, i, t, data):
        d0 = data[0] if data else -1
        if i == 0x00:
            if t == 0x30:
                print("PHONE: refused the session (auth error)", data.hex(" "))
                return
            if t == 0x01 and d0 == 0x80:
                return self.send(encode(0x01, 0x01, 0xE0, 0x11))            # class: SPH
            if t == 0x02 and d0 == 0x80:
                major, minor = self.version
                return self.send(encode(0x01, 0x02, 0xE0, major, minor))     # protocol version
            self.send(encode(0x01, t, 0xC0 + d0, 1))                          # simple OK
            if t == 0x20:
                print("READY: session started; type 'help' for commands")
                self.ready.set()
            return
        if i == 0x02 and t == 0x00 and d0 == 0x80:                              # device spec
            spec = [0x00, 0x01, 32, 0b10100001, 0b00010010] + [0] * 38
            return self.send(encode(0x03, 0x00, 0xE0, *spec))
        if i == 0x10 and t == 0x00 and d0 == 0x80:                              # device status
            return self.send(encode(0x11, 0x00, 0xE0, 1, self.source, 0))
        if i == 0x02 and t == 0x01 and d0 == 0x80:                              # model name
            return self.send(encode(0x03, 0x01, 0xE0, 1, 0, *self.model.encode("ascii"), 0))
        if i == 0x02 and t == 0x01:                                             # address / firmware
            return self.send(encode(0x03, 0x01, 0xE0 + (d0 - 0x80), 0x00, 0x11, 0x22, 0x33, 0x44, 0x55))
        if i == 0x04:                                                           # phone spec / time
            return self.send(encode(0x05, t, 0xC0, 1))
        if i == 0x12 and d0 == 0x00:                                            # phone status (keep-alive)
            playing = {0: "stopped", 1: "paused", 2: "playing", 3: "fast-forward", 4: "rewind"}.get(data[1] & 7, "?") if len(data) > 1 else "?"
            if not self.quiet and getattr(self, "_last_play", None) != playing:
                print("PHONE: music is", playing)
            self._last_play = playing
            return self.send(encode(0x13, 0x00, 0xC0, 1))
        if i == 0x20 and t == 0x00 and d0 == 0x01 and len(data) > 1:           # source switch
            self.source = data[1]
            print("PHONE: switch source to", SOURCE_NAMES.get(self.source, self.source))
            return self.status()
        if i == 0x20 and t == 0x00 and d0 == 0x04:
            return print("PHONE: new message alert")
        if i == 0x20 and t == 0x00 and d0 == 0x03 and len(data) > 1:           # reading start/finish
            if data[1] == 1:
                self._before_tts = self.source
                self.source = 15
                print("PHONE: start reading aloud (stereo switches to speech)")
            else:
                self.source = getattr(self, "_before_tts", 7)
                print("PHONE: finished reading aloud")
            return self.status()
        if i == 0x32 and t == 0x00 and d0 == 0x00 and len(data) > 3:            # song details
            field = INFO_FIELDS.get(data[2], data[2])
            text = data[3:].split(b"\x00")[0].decode("utf-8", "replace")
            self.song[field] = text
            if field == "genre":
                print("PHONE: now playing: %s - %s (%s)" % (self.song.get("title", ""), self.song.get("artist", ""), self.song.get("album", "")))
            return
        if i == 0x32 and t == 0x00 and d0 == 0x10 and len(data) >= 6:           # track time
            if not self.quiet:
                dur, pos = data[2] << 8 | data[3], data[4] << 8 | data[5]
                print("PHONE: track time %d:%02d / %d:%02d" % (pos // 60, pos % 60, dur // 60, dur % 60))
            return
        if i == 0x20 and t == 0xF0:
            return print("PHONE: acknowledged disconnect")
        if not self.quiet:
            print("PHONE: %02X %02X [%s]" % (i, t, data.hex(" ")))

    def reader(self):
        p = Parser()
        try:
            while True:
                chunk = self.sock.recv(4096)
                if not chunk:
                    break
                for frame in p.feed(chunk):
                    self.answer(*frame)
        except OSError:
            pass
        print("DISCONNECTED")
        self.closed.set()

    # ---------------------------------------------------------------- commands typed by the user

    def command(self, line):
        words = line.strip().lower().split()
        if not words:
            return True
        w, rest = words[0], words[1:]
        hold = bool(rest) and rest[0] in ("hold", "long")
        if w in ("quit", "exit"):
            return False
        if w == "help":
            print(HELP)
        elif w == "wait":
            time.sleep(float(rest[0]) if rest else 1)
        elif w == "av":
            self.send(encode(0x21, 0x00, 0x01, 7, 1)); print("sent App (hold)")
        elif w in BUTTONS:
            self.send(encode(0x21, 0x00, 0x01, BUTTONS[w], 1 if hold else 0))
            print("sent", w, "(hold)" if hold else "")
        elif w == "knob" and rest and rest[0] in KNOB:
            count = int(rest[1]) if len(rest) > 1 else 1
            self.send(encode(0x21, 0x00, 0x00, KNOB[rest[0]], count))
            print("sent knob", rest[0], count if rest[0] != "push" else "")
        elif w in MEDIA:
            self.send(encode(0x21, 0x01, 0x00, MEDIA[w])); print("sent media", w)
        elif w == "source" and rest and rest[0] in SOURCES:
            self.source = SOURCES[rest[0]]
            self.status(); print("stereo source is now", SOURCE_NAMES[self.source])
        elif w == "apprequest":
            text = " ".join(line.strip().split()[1:]) or "Pioneer"
            self.send(encode(0x21, 0x02, 0x00, *text.encode("utf-8"), 0)); print("sent app request")
        elif w == "disconnect":
            self.send(encode(0x21, 0xF0, 0x00, 0)); print("sent disconnect")
        elif w == "status":
            print("source:", SOURCE_NAMES.get(self.source, self.source), "| session:", "started" if self.ready.is_set() else "starting")
        else:
            print("unknown command; type 'help'")
        return True


HELP = """Commands:
  navi | music | phone | mail | voice | back | app     press a stereo button
  <button> hold                                        long press (e.g. 'music hold'); 'av' = app hold
  knob right [n] | knob left [n] | knob push           turn or push the knob
  play | pause | playpause | next | prev | ff | rew    media buttons (sent while the source is App)
  source app | bt | radio | usb | aux | off           change the stereo's source
  apprequest [text]                                    stereo asks the phone to open an app
  disconnect                                           stereo says goodbye
  wait <seconds> | status | help | quit"""


def main():
    ap = argparse.ArgumentParser(description="Pretend to be an SPH-10BT for SPH Buttons, over Wi-Fi.")
    ap.add_argument("host", help="the phone's Wi-Fi address (shown in SPH Buttons > Testing)")
    ap.add_argument("--port", type=int, default=12399)
    ap.add_argument("--script", help='commands separated by ";", e.g. "navi; wait 2; music hold"')
    ap.add_argument("--stay", action="store_true", help="keep the session open after the script")
    ap.add_argument("--protocol", default="4.1", help="protocol version to report (default 4.1)")
    ap.add_argument("--model", default="SPH-10BT")
    ap.add_argument("--quiet", action="store_true", help="hide keep-alive and track-time chatter")
    a = ap.parse_args()

    major, _, minor = a.protocol.partition(".")
    try:
        sock = socket.create_connection((a.host, a.port), timeout=10)
    except OSError as e:
        sys.exit("Could not connect to %s:%d (%s). Is 'Test stereo over Wi-Fi' on, and are both on the same Wi-Fi?" % (a.host, a.port, e))
    sock.settimeout(None)
    print("CONNECTED to %s:%d; the phone starts the handshake in about 2 seconds" % (a.host, a.port))
    st = Stereo(sock, (int(major), int(minor or 0)), a.model, a.quiet)
    threading.Thread(target=st.reader, daemon=True).start()
    if not st.ready.wait(15):
        sys.exit("The phone did not finish the handshake.")

    try:
        if a.script:
            for cmd in a.script.split(";"):
                if st.closed.is_set() or not st.command(cmd):
                    break
            if not a.stay:
                time.sleep(0.5)
                return
        while not st.closed.is_set():
            try:
                line = input("> ")
            except EOFError:
                break
            if not st.command(line):
                break
    finally:
        try:
            sock.close()
        except OSError:
            pass


if __name__ == "__main__":
    main()
