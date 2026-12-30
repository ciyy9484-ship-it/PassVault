"""本地 WebDAV 模拟服务器（仅用于本地测试 PassVault 同步）

按 RFC 4918 的常见行为实现：MKCOL / GET / HEAD / PUT / DELETE / COPY / MOVE / PROPFIND / OPTIONS，
强 ETag（内容 MD5）与条件请求头 If-Match / If-None-Match / If-Unmodified-Since。
getetag / getlastmodified 放在 PROPFIND 的 multistatus 响应体里（207 响应本身不带这两个头），
和 nginx / Apache / Nextcloud 一致；这样本地测试走的是和线上相同的「COPY 备份 + 临时文件 + MOVE」路径，
MOVE 前的 ETag 校验也能真正生效。

用法: python -I dav_mock_server.py [port] [root]
环境变量 DAV_BIND_ALL=1 监听 0.0.0.0（手机经局域网访问）。
环境变量 DAV_NO_MOVE=1 时 COPY / MOVE 返回 405，模拟不支持的服务器，用来测试回退到直接 PUT 的路径。
环境变量 DAV_COPY_STATUS / DAV_MOVE_STATUS 指定这两个方法的应答码，模拟各家网盘的差异
（例如 123 云盘对两者都回 500：DAV_COPY_STATUS=500 DAV_MOVE_STATUS=500）。
环境变量 DAV_NO_VALIDATORS=1 时不返回 ETag / Last-Modified，模拟 123 云盘这类下载跳 CDN、
拿不到校验值的服务器，用来测试客户端「替换前按内容复核」的路径。
环境变量 DAV_PROPFIND_ENTITY=1 时 getetag 里的引号用 &quot; 实体转义（Nextcloud / sabre 风格）。
环境变量 DAV_PROPFIND_LIST_ALL=1 时 PROPFIND 忽略 Depth:0，先列目录再列文件（目录 ETag 与文件不同）。
环境变量 DAV_BARE_GET_ETAG=1 时 GET / HEAD 的 ETag 头不带引号，PROPFIND 里仍带引号（坚果云等写法不一致）。
"""
import hashlib
import os
import sys
import threading
import urllib.parse
from email.utils import formatdate
from http.server import ThreadingHTTPServer, BaseHTTPRequestHandler

PORT = int(sys.argv[1]) if len(sys.argv) > 1 else 8322
ROOT = os.path.abspath(sys.argv[2] if len(sys.argv) > 2 else os.path.join(os.path.dirname(__file__), "dav_root"))
NO_MOVE = os.environ.get("DAV_NO_MOVE") == "1"
# 0 表示正常处理；非 0 时 COPY / MOVE 直接回这个状态码
COPY_STATUS = int(os.environ.get("DAV_COPY_STATUS") or 0)
MOVE_STATUS = int(os.environ.get("DAV_MOVE_STATUS") or 0)
NO_VALIDATORS = os.environ.get("DAV_NO_VALIDATORS") == "1"
PROPFIND_ENTITY = os.environ.get("DAV_PROPFIND_ENTITY") == "1"
PROPFIND_LIST_ALL = os.environ.get("DAV_PROPFIND_LIST_ALL") == "1"
BARE_GET_ETAG = os.environ.get("DAV_BARE_GET_ETAG") == "1"
LOCK = threading.Lock()
ALLOW = "OPTIONS, GET, HEAD, PUT, DELETE, COPY, MOVE, MKCOL, PROPFIND"
PROP_NAMES = {"ETag": "getetag", "Last-Modified": "getlastmodified"}


def fs_path(url_path):
    """URL 路径 → 本地路径：先解码再拼（中文、空格目录名会落成正常文件名），并挡住越出 root 的 .."""
    rel = urllib.parse.unquote(urllib.parse.urlsplit(url_path).path).lstrip("/")
    path = os.path.abspath(os.path.join(ROOT, *rel.split("/"))) if rel else ROOT
    if path != ROOT and not path.startswith(ROOT + os.sep):
        raise ValueError("path escapes root")
    return path


def file_headers(path):
    """ETag 只当「内容有没有变」的标识用，不涉及安全，MD5 足够"""
    if NO_VALIDATORS:
        return []
    with open(path, "rb") as f:
        etag = '"%s"' % hashlib.md5(f.read()).hexdigest()
    return [("ETag", etag), ("Last-Modified", formatdate(os.stat(path).st_mtime, usegmt=True))]


def get_headers(path):
    """GET / HEAD 的响应头；DAV_BARE_GET_ETAG=1 时 ETag 去掉引号（与 PROPFIND 写法不一致）"""
    headers = file_headers(path)
    if BARE_GET_ETAG:
        headers = [("ETag", v.strip('"')) if k == "ETag" else (k, v) for k, v in headers]
    return headers


def xml_prop_value(value):
    if not PROPFIND_ENTITY:
        return value
    return value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace('"', "&quot;")


class Handler(BaseHTTPRequestHandler):
    protocol_version = "HTTP/1.1"

    def log_message(self, fmt, *args):
        sys.stderr.write("%s %s\n" % (self.command, self.path))

    def _reply(self, code, body=b"", ctype="text/plain", headers=()):
        self.send_response(code)
        self.send_header("Content-Type", ctype)
        self.send_header("Access-Control-Allow-Origin", "*")
        self.send_header("Access-Control-Allow-Methods", ALLOW)
        self.send_header(
            "Access-Control-Allow-Headers",
            "Authorization, Content-Type, Depth, Accept, Destination, Overwrite, If-Match, If-None-Match, If-Unmodified-Since",
        )
        for key, value in headers:
            self.send_header(key, value)
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        if body:
            self.wfile.write(body)

    def _resolve(self):
        """取请求对应的本地路径；越出 root 时直接应答 403 并返回 None"""
        try:
            return fs_path(self.path)
        except ValueError:
            self._reply(403, b"forbidden")
            return None

    def _read_body(self):
        length = int(self.headers.get("Content-Length") or 0)
        return self.rfile.read(length) if length > 0 else b""

    def _precondition(self, path):
        """条件写入：返回 None 表示可以写，否则返回应答的状态码"""
        exists = os.path.isfile(path)
        current = dict(file_headers(path)) if exists else {}
        if self.headers.get("If-None-Match") == "*" and exists:
            return 412
        match = self.headers.get("If-Match")
        if match and match != "*":
            if not exists or current["ETag"] != match:
                return 412
        since = self.headers.get("If-Unmodified-Since")
        if since and match is None and exists and current["Last-Modified"] != since:
            return 412
        return None

    def _write(self, path):
        # 先把请求体读完再应答：条件不满足时如果不读，残留的请求体会污染同一条长连接上的下一个请求
        data = self._read_body()
        os.makedirs(os.path.dirname(path), exist_ok=True)
        existed = os.path.isfile(path)
        code = self._precondition(path) if existed else None
        if code:
            return self._reply(code, b"precondition failed")
        with open(path, "wb") as f:
            f.write(data)
        # 204 不能带响应体：OkHttp 遇到「204 + Content-Length>0」会直接当协议错误
        self._reply(204) if existed else self._reply(201, str(len(data)).encode())

    def _copy_move(self, method):
        if NO_MOVE:
            return self._reply(405, b"%s not supported" % method.encode())
        forced = COPY_STATUS if method == "COPY" else MOVE_STATUS
        if forced:
            return self._reply(forced, b"%s failed" % method.encode())
        try:
            source = fs_path(self.path)
            target = fs_path(self.headers.get("Destination", ""))
        except ValueError:
            return self._reply(403, b"forbidden")
        if not os.path.exists(source):
            return self._reply(404, b"source missing")
        existed = os.path.exists(target)
        if existed and self.headers.get("Overwrite") != "T":
            return self._reply(412, b"destination exists")
        os.makedirs(os.path.dirname(target), exist_ok=True)
        with open(source, "rb") as f:
            data = f.read()
        with open(target, "wb") as f:
            f.write(data)
        if method == "MOVE":
            os.remove(source)
        self._reply(204 if existed else 201)

    def do_OPTIONS(self):
        self._reply(200, headers=[("DAV", "1,2"), ("Allow", ALLOW)])

    def do_MKCOL(self):
        path = self._resolve()
        if path is None:
            return
        if os.path.isdir(path):
            return self._reply(405, b"already exists")  # 应用把 405 当作「目录已存在」
        try:
            os.makedirs(path)
        except OSError:
            return self._reply(409, b"parent missing")
        self._reply(201)

    def do_PROPFIND(self):
        path = self._resolve()
        if path is None:
            return
        if not os.path.exists(path):
            return self._reply(404)
        # RFC 4918 §14.5 / §15.7：属性值在 multistatus 响应体里，207 响应本身没有 ETag / Last-Modified 头
        props = "".join(
            "<D:%s>%s</D:%s>" % (PROP_NAMES[key], xml_prop_value(value), PROP_NAMES[key])
            for key, value in (file_headers(path) if os.path.isfile(path) else [])
        )
        # self.path 是已编码的 URL，先解码再编码一次，避免 href 被二次转义
        href = urllib.parse.quote(urllib.parse.unquote(urllib.parse.urlsplit(self.path).path))
        file_xml = ('<D:response><D:href>%s</D:href>'
                    '<D:propstat><D:prop>%s</D:prop><D:status>HTTP/1.1 200 OK</D:status></D:propstat>'
                    '</D:response>' % (href, props))
        if PROPFIND_LIST_ALL:
            # 个别服务器不看 Depth:0：把所在目录也列出来，而且排在文件前面（ETag 与文件不同）
            dir_href = href.rsplit("/", 1)[0] + "/"
            dir_props = "<D:getetag>%s</D:getetag>" % xml_prop_value('"dir-listing"')
            file_xml = ('<D:response><D:href>%s</D:href>'
                        '<D:propstat><D:prop>%s</D:prop><D:status>HTTP/1.1 200 OK</D:status></D:propstat>'
                        '</D:response>' % (dir_href, dir_props)) + file_xml
        body = ('<?xml version="1.0"?><D:multistatus xmlns:D="DAV:">' + file_xml + '</D:multistatus>').encode()
        self._reply(207, body, "application/xml")

    def do_GET(self):
        path = self._resolve()
        if path is None:
            return
        if not os.path.isfile(path):
            return self._reply(404)
        with open(path, "rb") as f:
            self._reply(200, f.read(), "application/octet-stream", get_headers(path))

    def do_HEAD(self):
        path = self._resolve()
        if path is None:
            return
        if not os.path.isfile(path):
            return self._reply(404)
        self.send_response(200)
        for key, value in get_headers(path):
            self.send_header(key, value)
        self.send_header("Content-Length", str(os.path.getsize(path)))
        self.end_headers()

    def do_PUT(self):
        path = self._resolve()
        if path is None:
            return
        with LOCK:
            self._write(path)

    def do_DELETE(self):
        path = self._resolve()
        if path is None:
            return
        if not os.path.exists(path):
            return self._reply(404)
        os.remove(path)
        self._reply(204)

    def do_COPY(self):
        with LOCK:
            self._copy_move("COPY")

    def do_MOVE(self):
        with LOCK:
            self._copy_move("MOVE")


if __name__ == "__main__":
    os.makedirs(ROOT, exist_ok=True)
    bind = ("0.0.0.0", PORT) if os.environ.get("DAV_BIND_ALL") else ("127.0.0.1", PORT)
    print(f"DAV mock on {bind} root {ROOT} no_move={NO_MOVE}", flush=True)
    ThreadingHTTPServer(bind, Handler).serve_forever()
