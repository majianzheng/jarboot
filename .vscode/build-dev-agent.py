#!/usr/bin/env python3
"""把已编译的 tools/target/classes 打包为 jarboot-dev-agent.jar（含 DevClasspathAgent manifest）。

供 VS Code 的 "build-dev-agent" preLaunchTask 使用：server 调试启动时通过 -javaagent 加载
plugins/server/*.jar（等价于生产的 loader.path）。

为什么不直接用 mvn：VS Code 的 Java 语言服务会自动在后台编译（updateBuildConfiguration=automatic），
F5 时再跑 mvn -am 会与它在 target/ 上竞争并触发文件锁错误。本脚本复用语言服务的编译产物；
只有 classes 尚未生成时才回退到 Maven 构建。

用法：
    python .vscode/build-dev-agent.py [--repo <仓库根目录>]
"""

from __future__ import annotations

import argparse
import os
import shutil
import subprocess
import sys
import zipfile
from pathlib import Path

AGENT_CLASS = Path("io/github/majianzheng/jarboot/dev/DevClasspathAgent.class")
MANIFEST = (
    "Manifest-Version: 1.0\r\n"
    "Main-Class: io.github.majianzheng.jarboot.tools.shell.JarbootShell\r\n"
    "Premain-Class: io.github.majianzheng.jarboot.dev.DevClasspathAgent\r\n"
    "Agent-Class: io.github.majianzheng.jarboot.dev.DevClasspathAgent\r\n"
    "\r\n"
)


def run_maven_build(classes: Path, agent_class: Path) -> None:
    """classes 尚未由语言服务编译时回退到 Maven；任何失败都返回非零退出码。"""
    mvn = shutil.which("mvn")
    if not mvn:
        print("[build-dev-agent] mvn not found and tools/target/classes missing", file=sys.stderr)
        raise SystemExit(1)

    print("[build-dev-agent] tools/target/classes not compiled, falling back to mvn")
    cmd = [mvn, "-q", "-pl", "tools", "-am", "package", "-Dmaven.test.skip=true"]
    # 捕获输出而不是直接打印：避免 JDK 25 对 Maven 自身的 native-access 警告被当成任务错误。
    proc = subprocess.run(cmd, stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True, encoding="utf-8", errors="replace")
    if proc.returncode != 0:
        if proc.stdout:
            print(proc.stdout.rstrip(), file=sys.stderr)
        print(f"[build-dev-agent] mvn build failed (exit {proc.returncode})", file=sys.stderr)
        raise SystemExit(1)
    if not (classes / agent_class).is_file():
        print(f"[build-dev-agent] mvn finished but {classes / agent_class} is still missing", file=sys.stderr)
        raise SystemExit(1)
    print("[build-dev-agent] classes built by maven")


def build_agent_jar(repo: Path) -> Path:
    """以 manifest 为首个（STORED）条目，打包 classes 下全部文件为 agent jar。"""
    classes_dir = repo / "tools" / "target" / "classes"
    target_dir = repo / "tools" / "target"
    # 独立文件名：正在调试的 server 通过 -javaagent 加载着这个 jar 时仍持有文件句柄，
    # 因此不能和 jarboot-tools.jar 共用名字。
    jar_out = target_dir / "jarboot-dev-agent.jar"

    if not (classes_dir / AGENT_CLASS).is_file():
        run_maven_build(classes_dir, AGENT_CLASS)

    manifest_dir = target_dir / "dev-agent-manifest"
    manifest_dir.mkdir(parents=True, exist_ok=True)
    manifest_file = manifest_dir / "MANIFEST.MF"
    manifest_file.write_bytes(MANIFEST.encode("ascii"))

    target_dir.mkdir(parents=True, exist_ok=True)
    try:
        if jar_out.exists():
            jar_out.unlink()
    except PermissionError as exc:
        print(f"[build-dev-agent] cannot replace {jar_out}: it is in use by another process ({exc})", file=sys.stderr)
        raise SystemExit(1)

    # 构建期间先写临时文件，完成后再原子替换，避免留下半个 jar。
    tmp_jar = jar_out.with_name(jar_out.name + ".tmp")
    if tmp_jar.exists():
        tmp_jar.unlink()
    try:
        with zipfile.ZipFile(tmp_jar, "w") as zf:
            # manifest 必须是第一个条目且不能压缩：JarFile 依赖它快速读取启动类信息。
            zf.writestr("META-INF/MANIFEST.MF", manifest_file.read_bytes(), compress_type=zipfile.ZIP_STORED)

            files = sorted((p for p in classes_dir.rglob("*") if p.is_file()), key=lambda p: p.relative_to(classes_dir).as_posix())
            for src in files:
                arcname = src.relative_to(classes_dir).as_posix()
                # 空文件也要写进去；ZIP_DEFLATED 与 PowerShell 原实现的 Optimal 等价。
                zf.write(src, arcname, compress_type=zipfile.ZIP_DEFLATED)
        os.replace(tmp_jar, jar_out)
    except PermissionError as exc:
        try:
            tmp_jar.unlink(missing_ok=True)
        except OSError:
            pass
        print(f"[build-dev-agent] failed to write {jar_out}: {exc}", file=sys.stderr)
        raise SystemExit(1)

    print(f"[build-dev-agent] built: {jar_out}")
    return jar_out


def main() -> int:
    parser = argparse.ArgumentParser(description="Package tools/target/classes as jarboot-dev-agent.jar")
    parser.add_argument("--repo", type=Path, default=Path(__file__).resolve().parent.parent, help="仓库根目录（默认：脚本上级目录）")
    args = parser.parse_args()
    build_agent_jar(args.repo.resolve())
    return 0


if __name__ == "__main__":
    sys.exit(main())
