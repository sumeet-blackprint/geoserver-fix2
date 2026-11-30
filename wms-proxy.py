#!/usr/bin/env python3
"""Serve the Mapbox test HTML and proxy /geoserver/* to the VM (avoids CORS)."""

from http.server import ThreadingHTTPServer, SimpleHTTPRequestHandler
from urllib.error import HTTPError, URLError
from urllib.request import Request, urlopen

UPSTREAM = "http://34.26.116.123:8081"
HOST = "127.0.0.1"
PORT = 8765


class Handler(SimpleHTTPRequestHandler):
    def end_headers(self):
        self.send_header("Access-Control-Allow-Origin", "*")
        self.send_header("Access-Control-Allow-Methods", "GET, HEAD, OPTIONS")
        self.send_header("Access-Control-Allow-Headers", "*")
        super().end_headers()

    def do_OPTIONS(self):
        self.send_response(204)
        self.end_headers()

    def do_GET(self):
        if self.path.startswith("/geoserver/"):
            self._proxy()
            return
        return SimpleHTTPRequestHandler.do_GET(self)

    def do_HEAD(self):
        if self.path.startswith("/geoserver/"):
            self._proxy(head_only=True)
            return
        return SimpleHTTPRequestHandler.do_HEAD(self)

    def _proxy(self, head_only=False):
        url = UPSTREAM + self.path
        try:
            req = Request(url, headers={"User-Agent": "local-wms-proxy/1.0"})
            with urlopen(req, timeout=180) as resp:
                data = b"" if head_only else resp.read()
                ctype = resp.headers.get("Content-Type", "application/octet-stream")
                status = resp.status
            self.send_response(status)
            self.send_header("Content-Type", ctype)
            if not head_only:
                self.send_header("Content-Length", str(len(data)))
            self.end_headers()
            if not head_only:
                self.wfile.write(data)
        except HTTPError as e:
            body = e.read() if not head_only else b""
            self.send_response(e.code)
            self.send_header("Content-Type", e.headers.get("Content-Type", "text/plain"))
            if not head_only:
                self.send_header("Content-Length", str(len(body)))
            self.end_headers()
            if not head_only:
                self.wfile.write(body)
        except URLError as e:
            msg = str(e).encode()
            self.send_response(502)
            self.send_header("Content-Type", "text/plain")
            self.send_header("Content-Length", str(len(msg)))
            self.end_headers()
            if not head_only:
                self.wfile.write(msg)

    def log_message(self, fmt, *args):
        # Quieter: only log WMS / errors-ish paths briefly
        path = args[0] if args else ""
        if isinstance(path, str) and "GetMap" in path:
            print("%s - %s" % (self.address_string(), path[:120]))
            return
        if not str(path).startswith("/geoserver/"):
            super().log_message(fmt, *args)


if __name__ == "__main__":
    print("Serving %s" % (HOST + ":" + str(PORT)))
    print("HTML:  http://%s:%s/wms-speed-test-site-score.html" % (HOST, PORT))
    print("WMS:   http://%s:%s/geoserver/blackprint/wms  ->  %s" % (HOST, PORT, UPSTREAM))
    ThreadingHTTPServer((HOST, PORT), Handler).serve_forever()
