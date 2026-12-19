#!/usr/bin/env python3
"""构建 jarboot-mobile 并把 dist/ 同步到本地调试 home（components-dev-home/fe/jarboot/m）。

服务端 9899 直接可访问 http://<host>:9899/jarboot/m/ 。

用法（仓库根目录）：
    python .vscode/sync-mobile.py [--skip-build]
"""

from __future__ import annotations

import argparse
import os
import shutil
import subprocess
import sys
from pathlib import Path


def main(argv: list[str] | None = None) -> int:
    for stream in (sys.stdout, sys.stderr):
        # Windows 管道默认 GBK，构建日志里的 ✓ 等字符会导致输出失败
        if hasattr(stream, "reconfigure"):
            stream.reconfigure(encoding="utf-8", errors="replace")
    parser = argparse.ArgumentParser(description="构建并同步 JarBoot 移动端静态资源到本地调试 home")
    parser.add_argument("--skip-build", action="store_true", help="跳过 npm run build，直接同步已有 dist/")
    args = parser.parse_args(argv)

    root = Path(__file__).resolve().parent.parent
    src = root / "jarboot-mobile"
    dist = src / "dist"
    home = Path(os.environ["JARBOOT_HOME"]) if os.environ.get("JARBOOT_HOME") else root / "components-dev-home"
    dest = home / "fe" / "jarboot" / "m"

    if not args.skip_build:
        npm = shutil.which("npm")
        if not npm:
            print("[mobile] npm not found in PATH", file=sys.stderr)
            return 1
        print("[mobile] npm run build")
        proc = subprocess.run(
            [npm, "run", "build"],
            cwd=src,
            stdout=subprocess.PIPE,
            stderr=subprocess.STDOUT,
            text=True,
            encoding="utf-8",
            errors="replace",
        )
        lines = proc.stdout.splitlines()
        for line in lines[-3:]:
            print(line)
        if proc.returncode != 0:
            print(f"[mobile] build failed (exit {proc.returncode}); full output:", file=sys.stderr)
            for line in lines[-40:]:
                print(line, file=sys.stderr)
            return proc.returncode or 1

    if not (dist / "index.html").is_file():
        print(f"dist/index.html not found: {dist}", file=sys.stderr)
        return 1

    if dest.exists():
        shutil.rmtree(dest)
    dest.mkdir(parents=True, exist_ok=True)
    # 复制 dist 下全部内容（含隐藏文件）到目标目录。
    shutil.copytree(dist, dest, dirs_exist_ok=True)
    count = sum(1 for p in dest.rglob("*") if p.is_file())
    print(f"[mobile] page -> {dest} ({count} files)")
    print("[mobile] 纯静态资源，无需重启服务；手机/Pad 访问 http://<本机IP>:9899/jarboot/ 即自动进入移动版")
    return 0


if __name__ == "__main__":
    sys.exit(main())
