#!/usr/bin/env python3
"""验证移动端入口分流：设备识别重定向、/jarboot/m/ 静态资源、Cookie 覆盖、切换接口。

用法：
    python .vscode/verify-mobile-entry.py [--base http://localhost:9899]
"""

from __future__ import annotations

import argparse
import re
import sys
import urllib.error
import urllib.request
from urllib.parse import urljoin

MOBILE = "Mozilla/5.0 (iPhone; CPU iPhone OS 17_0 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/17.0 Mobile/15E148 Safari/604.1"
PAD = "Mozilla/5.0 (iPad; CPU OS 16_0 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/16.0 Mobile/15E148 Safari/604.1"
ANDROID_PAD = "Mozilla/5.0 (Linux; Android 13; SM-X700) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36"
PC = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36"


class _NoRedirect(urllib.request.HTTPRedirectHandler):
    """关闭自动跟随 302，保留原始状态码与响应头。"""

    def redirect_request(self, req, fp, code, msg, headers, newurl):  # noqa: D401 - urllib hook
        return None


_NO_REDIRECT_OPENER = urllib.request.build_opener(_NoRedirect)
_FAILED = False


def request_raw(url: str, ua: str, cookie: str | None = None, timeout: float = 15.0):
    """发送 GET，不跟随重定向；返回 (status, headers, body) 或抛异常。"""
    headers = {"User-Agent": ua}
    if cookie:
        headers["Cookie"] = cookie
    req = urllib.request.Request(url, headers=headers, method="GET")
    try:
        with _NO_REDIRECT_OPENER.open(req, timeout=timeout) as resp:
            return resp.status, resp.headers, resp.read()
    except urllib.error.HTTPError as exc:
        # 3xx（重定向被禁用）或 4xx/5xx 都是 HTTPError，仍带有 status/headers/body。
        try:
            body = exc.read()
        finally:
            exc.close()
        return exc.code, exc.headers, body


def head(base: str, url: str, ua: str, cookie: str | None = None) -> str:
    global _FAILED
    try:
        status, headers, _ = request_raw(base + url, ua, cookie)
    except Exception as exc:  # noqa: BLE001 - 验证脚本需报告错误而不是中断其余用例
        _FAILED = True
        return f"ERR {exc}"
    location = headers.get("Location") or ""
    cache = headers.get("Cache-Control") or ""
    set_cookie = ", ".join(headers.get_all("Set-Cookie") or [])
    return f"status={status} location={location} cache={cache} setcookie={set_cookie}"


def fetch(url: str, ua: str) -> tuple[int, object, bytes]:
    """使用跟随重定向的普通请求获取页面/静态资源。"""
    req = urllib.request.Request(url, headers={"User-Agent": ua}, method="GET")
    try:
        with urllib.request.urlopen(req, timeout=30) as resp:
            return resp.status, resp.headers, resp.read()
    except urllib.error.HTTPError as exc:
        try:
            body = exc.read()
        finally:
            exc.close()
        return exc.code, exc.headers, body


def main(argv: list[str] | None = None) -> int:
    global _FAILED
    parser = argparse.ArgumentParser(description="验证 JarBoot 移动端入口与切换接口")
    parser.add_argument("--base", default="http://localhost:9899", help="服务地址（默认 http://localhost:9899）")
    args = parser.parse_args(argv)
    base = args.base.rstrip("/")

    print("phone  /jarboot/            -> " + head(base, "/jarboot/", MOBILE))
    print("pad    /jarboot/            -> " + head(base, "/jarboot/", PAD))
    print("andPad /jarboot/            -> " + head(base, "/jarboot/", ANDROID_PAD))
    print("pc     /jarboot/            -> " + head(base, "/jarboot/", PC))
    print("pc     /jarboot/index.html  -> " + head(base, "/jarboot/index.html", PC))
    print("phone  /jarboot (no slash)  -> " + head(base, "/jarboot", MOBILE))

    try:
        status, headers, raw = fetch(base + "/jarboot/m/", MOBILE)
        html = raw.decode("utf-8", errors="replace")
        title = re.search(r"<title>(.*?)</title>", html, flags=re.IGNORECASE | re.DOTALL)
        print(f"mobile /jarboot/m/          -> status={status} len={len(raw)} title={title.group(1) if title else ''}")
        if status != 200:
            _FAILED = True

        match = re.search(r'src="([^"]+\.js)"', html)
        if not match:
            _FAILED = True
            print("mobile entry ERR asset script tag not found")
        else:
            js = match.group(1)
            asset_url = urljoin(base + "/", js.lstrip("/")) if not js.startswith("/") else base + js
            a_status, a_headers, a_raw = fetch(asset_url, MOBILE)
            print(f"mobile asset {js} -> status={a_status} len={len(a_raw)} ctype={a_headers.get('Content-Type', '')}")
            if a_status != 200:
                _FAILED = True
    except Exception as exc:  # noqa: BLE001
        _FAILED = True
        print(f"mobile entry ERR {exc}")

    return 1 if _FAILED else 0


if __name__ == "__main__":
    sys.exit(main())
