"""极简 WebDAV 模拟服务器（仅用于本地测试 PassVault 同步）
支持 MKCOL / GET / PUT / PROPFIND / OPTIONS，文件落在 <root> 目录。
用法: python -I dav_mock_server.py [port] [root]
"""
import sys
import os
from http.server import HTTPServer, BaseHTTPRequestHandler

PORT = int(sys.argv[1]) if len(sys.argv) > 1 else 8322
ROOT = sys.argv[2] if len(sys.argv) > 2 else os.path.join(os.path.dirname(__file__), "dav_root")


class Handler(BaseHTTPRequestHandler):
    def _path(self):
        return os.path.join(ROOT, self.path.lstrip("/").replace("/", os.sep))

    def _reply(self, code, body=b"", ctype="text/plain"):
        self.send_response(code)
        self.send_header("Content-Type", ctype)
        self.send_header("Access-Control-Allow-Origin", "*")
        self.send_header("Access-Control-Allow-Methods", "GET, PUT, PROPFIND, MKCOL, OPTIONS")
        self.send_header("Access-Control-Allow-Headers", "Authorization, Content-Type, Depth, Accept")
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        if body:
            self.wfile.write(body)

    def do_OPTIONS(self):
        self._reply(200)

    def do_MKCOL(self):
        p = self._path()
        os.makedirs(os.path.dirname(p), exist_ok=True)
        try:
            os.makedirs(p, exist_ok=True)
            self._reply(201)
        except Exception as e:
            self._reply(500, str(e).encode())

    def do_PROPFIND(self):
        p = self._path()
        if os.path.isdir(p) or os.path.isfile(p):
            self._reply(207, b"<?xml version=\"1.0\"?><D:multistatus xmlns:D=\"DAV:\"><D:response/></D:multistatus>", "application/xml")
        else:
            self._reply(404)

    def do_GET(self):
        p = self._path()
        if os.path.isfile(p):
            with open(p, "rb") as f:
                self._reply(200, f.read(), "application/octet-stream")
        else:
            self._reply(404)

    def do_PUT(self):
        p = self._path()
        length = int(self.headers.get("Content-Length", 0))
        data = self.rfile.read(length)
        os.makedirs(os.path.dirname(p), exist_ok=True)
        with open(p, "wb") as f:
            f.write(data)
        self._reply(201, str(len(data)).encode())

    def log_message(self, fmt, *args):
        sys.stderr.write("%s %s\n" % (self.command, self.path))


if __name__ == "__main__":
    os.makedirs(ROOT, exist_ok=True)
    bind = ("0.0.0.0", PORT) if os.environ.get("DAV_BIND_ALL") else ("127.0.0.1", PORT)
    HTTPServer(bind, Handler).serve_forever()
    print(f"DAV mock on {bind} root {ROOT}")
