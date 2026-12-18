"""Error-report sink for the observability overlay: a stand-in for GlitchTip.

Accepts Sentry envelopes (POST /api/<project>/envelope/) and keeps them in
memory. GET /envelopes lists them as JSON, DELETE /envelopes clears the list.
"""
import gzip
import json
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

received = []


def items(body):
    """The (header, payload) pairs of an envelope; payloads are JSON when they parse."""
    rest = body.split(b"\n", 1)[1] if b"\n" in body else b""
    while rest:
        head_line, _, rest = rest.partition(b"\n")
        if not head_line.strip():
            continue
        head = json.loads(head_line)
        if "length" in head:
            payload, rest = rest[: head["length"]], rest[head["length"] + 1 :]
        else:
            payload, _, rest = rest.partition(b"\n")
        try:
            payload = json.loads(payload)
        except ValueError:
            payload = payload.decode("utf-8", "replace")
        yield {"type": head.get("type"), "payload": payload}


class Handler(BaseHTTPRequestHandler):
    def reply(self, status, body=b"{}"):
        self.send_response(status)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(body)))
        self.send_header("Access-Control-Allow-Origin", "*")
        self.end_headers()
        self.wfile.write(body)

    def do_POST(self):
        body = self.rfile.read(int(self.headers.get("Content-Length", 0)))
        if self.headers.get("Content-Encoding") == "gzip":
            body = gzip.decompress(body)
        if self.path.rstrip("/").endswith("/envelope"):
            received.append({"path": self.path, "items": list(items(body))})
        self.reply(200)

    def do_GET(self):
        self.reply(200, json.dumps(received).encode())

    def do_DELETE(self):
        received.clear()
        self.reply(200)

    def do_OPTIONS(self):
        self.send_response(204)
        for name, value in (("Allow-Origin", "*"), ("Allow-Headers", "*"), ("Allow-Methods", "*")):
            self.send_header("Access-Control-" + name, value)
        self.end_headers()

    def log_message(self, *args):
        pass


ThreadingHTTPServer(("0.0.0.0", 9000), Handler).serve_forever()
