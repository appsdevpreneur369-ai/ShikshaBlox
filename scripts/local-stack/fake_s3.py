"""Minimal stand-in for object storage during local test runs (loopback only, throwaway files)."""
import hashlib
import pathlib
import sys
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from urllib.parse import urlsplit

ROOT = pathlib.Path(sys.argv[1]).resolve()


class Handler(BaseHTTPRequestHandler):
    protocol_version = "HTTP/1.1"

    def log_message(self, *args):
        pass

    def target(self):
        return ROOT / hashlib.sha256(urlsplit(self.path).path.encode()).hexdigest()

    def body(self):
        if self.headers.get("Transfer-Encoding", "").lower() == "chunked":
            raw = self.chunks()
        else:
            raw = self.rfile.read(int(self.headers.get("Content-Length", 0)))
        if "aws-chunked" not in self.headers.get("Content-Encoding", "") and not self.headers.get(
            "x-amz-content-sha256", ""
        ).startswith("STREAMING"):
            return raw
        out, pos = b"", 0
        while pos < len(raw):
            end = raw.index(b"\r\n", pos)
            size = int(raw[pos:end].split(b";")[0], 16)
            if size == 0:
                break
            out += raw[end + 2 : end + 2 + size]
            pos = end + 4 + size
        return out

    def chunks(self):
        out = b""
        while True:
            size = int(self.rfile.readline().split(b";")[0], 16)
            if size == 0:
                while self.rfile.readline() not in (b"\r\n", b""):
                    pass
                return out
            out += self.rfile.read(size)
            self.rfile.read(2)

    def reply(self, code, data=b"", ctype="application/octet-stream"):
        self.send_response(code)
        self.send_header("Content-Type", ctype)
        self.send_header("Content-Length", str(len(data)))
        self.send_header("ETag", '"' + hashlib.md5(data).hexdigest() + '"')
        self.end_headers()
        if self.command != "HEAD":
            self.wfile.write(data)

    def do_PUT(self):
        self.target().write_bytes(self.body())
        self.reply(200)

    def do_GET(self):
        f = self.target()
        if f.is_file():
            self.reply(200, f.read_bytes())
        else:
            self.reply(404, b"<Error><Code>NoSuchKey</Code></Error>", "application/xml")

    do_HEAD = do_GET

    def do_DELETE(self):
        self.target().unlink(missing_ok=True)
        self.reply(204)


ROOT.mkdir(parents=True, exist_ok=True)
ThreadingHTTPServer(("127.0.0.1", 9000), Handler).serve_forever()
