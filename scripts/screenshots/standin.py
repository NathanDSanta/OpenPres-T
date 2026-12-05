#!/usr/bin/env python3
# A stand-in OpenPres server for the screenshots (screenshots.yaml): two translation channels,
# Spanish with live text (invented sentences, said a word at a time) and English, both sending
# silence to listen to.
#
#   python3 scripts/screenshots/standin.py [port]     8787 if not given

import json
import sys
import threading
import time
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

NAME = "Main hall"
TRACKS = [
    {"language": "es", "name": "Español", "live": True, "lang": "es", "captions": True},
    {"language": "en", "name": "English", "live": True, "lang": "en", "captions": False},
]
# Invented, like a sermon as the interpreter says it.
SENTENCES = [
    "Buenos días a todos, qué alegría vernos otra vez esta mañana.",
    "Hoy vamos a hablar de la esperanza que nos sostiene cada semana.",
    "Cuando el camino se hace largo, nadie camina solo.",
    "Pensemos en las personas que nos ayudaron a llegar hasta aquí.",
    "La fe no se queda en el templo, se vive en casa y en el trabajo.",
    "Por eso esta semana queremos dar gracias con hechos y no solo con palabras.",
]
WORD_SECONDS = 0.5
# Speech as phones get it: 24 kHz mono, 16-bit, every 50 ms.
RATE = 24000
PIECE = bytes(RATE * 2 // 20)


class Transcript:
    """The Spanish channel's text, as the server sends it to phones: finished lines and the one
    in progress (its words so far, and the next one still being decided). It starts with three
    lines already said, so there's text to show straight away."""

    def __init__(self):
        self.changed = threading.Condition()
        self.done = 3
        self.lines = SENTENCES[:3]
        self.words = 0

    def snapshot(self):
        words = SENTENCES[self.done % len(SENTENCES)].split()
        text = " ".join(words[:self.words])
        partial = words[self.words] if self.words < len(words) else ""
        if text and partial:
            partial = " " + partial
        return {
            "track": "es",
            "done": self.done,
            "lines": self.lines[-20:],
            "text": text,
            "partial": partial,
            "at": int(time.time() * 1000),
        }

    def run(self):
        while True:
            time.sleep(WORD_SECONDS)
            with self.changed:
                sentence = SENTENCES[self.done % len(SENTENCES)]
                if self.words < len(sentence.split()):
                    self.words += 1
                else:
                    self.lines.append(sentence)
                    self.lines = self.lines[-50:]
                    self.done += 1
                    self.words = 0
                self.changed.notify_all()


transcript = Transcript()


class Handler(BaseHTTPRequestHandler):
    def do_GET(self):
        path = self.path.split("?")[0].rstrip("/")
        parts = path.split("/")
        if path == "/api/server":
            return self.json({"name": NAME})
        if path == "/api/health":
            return self.json({"beta_program": False})
        if path == "/api/translation/tracks":
            return self.json({"tracks": TRACKS})
        if len(parts) == 6 and parts[:4] == ["", "api", "translation", "tracks"]:
            track = next((t for t in TRACKS if t["language"] == parts[4]), None)
            if track and parts[5] == "listen":
                return self.listen()
            if track and track["captions"] and parts[5] == "text":
                return self.text()
        self.send_error(404)

    def json(self, value):
        body = json.dumps(value).encode()
        self.send_response(200)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)

    def listen(self):
        self.send_response(200)
        self.send_header("Content-Type", f"audio/L16; rate={RATE}; channels=1")
        self.send_header("Cache-Control", "no-store")
        self.end_headers()
        try:
            while True:
                self.wfile.write(PIECE)
                self.wfile.flush()
                time.sleep(0.05)
        except OSError:
            pass

    def text(self):
        self.send_response(200)
        self.send_header("Content-Type", "application/x-ndjson")
        self.send_header("Cache-Control", "no-store")
        self.end_headers()
        try:
            with transcript.changed:
                line = transcript.snapshot()
            while True:
                self.wfile.write((json.dumps(line, ensure_ascii=False) + "\n").encode())
                self.wfile.flush()
                with transcript.changed:
                    transcript.changed.wait(10)
                    line = transcript.snapshot()
        except OSError:
            pass

    def log_message(self, format, *args):
        print("standin:", format % args, flush=True)


def main():
    port = int(sys.argv[1]) if len(sys.argv) > 1 else 8787
    threading.Thread(target=transcript.run, daemon=True).start()
    server = ThreadingHTTPServer(("0.0.0.0", port), Handler)
    server.daemon_threads = True
    print(f"standin: {NAME} on port {port}", flush=True)
    server.serve_forever()


if __name__ == "__main__":
    main()
