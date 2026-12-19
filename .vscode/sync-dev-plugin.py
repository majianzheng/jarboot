#!/usr/bin/env python3
"""开发期把插件同步到本地调试环境（components-dev-home），无需手工拷 jar / 重启。

步骤：
  1. 把 plugins/<name>/target/<name>.jar 复制到 components-dev-home/plugins/server/
     （server 启动时由 DevClasspathAgent 加载）。
  2. 按服务端 PluginPageInstaller.sync 的规则，把 jar 内 page/ 解包到 components-dev-home/fe/<name>/
     （只覆盖 jar 内存在的同名文件；server 对 fe/ 资源返回 Cache-Control: no-cache，刷新浏览器即可）。
  3. 加 --restart 时，结束监听端口的调试 server，并用去掉 JDWP 参数的同一命令行在后台拉起
     （改 Java 代码才需要；只改前端 page/ 资源不用重启）。

运行中的 JVM 持有旧 jar 的句柄并按需懒加载类：直接覆盖会导致后续 NoClassDefFoundError，
因此有 server 在监听时，只在 --restart 下才替换 jar。

用法（仓库根目录）：
    python .vscode/sync-dev-plugin.py
    python .vscode/sync-dev-plugin.py --name ai-chat-plugin --restart
    python .vscode/sync-dev-plugin.py --restart --port 9899
"""

from __future__ import annotations

import argparse
import ctypes
import hashlib
import os
import re
import shutil
import signal
import socket
import subprocess
import sys
import time
import zipfile
from pathlib import Path


def _port_listening(port: int) -> bool:
    """探测本机端口是否有进程在监听（连接成功即视为监听）。"""
    for host in ("127.0.0.1", "::1"):
        try:
            family = socket.AF_INET6 if ":" in host else socket.AF_INET
            with socket.socket(family, socket.SOCK_STREAM) as sock:
                sock.settimeout(0.4)
                if sock.connect_ex((host, port)) == 0:
                    return True
        except OSError:
            continue
    return False


def _find_listening_pid(port: int) -> int | None:
    """从 netstat -ano 找到监听该端口的 PID（兼容 IPv4/IPv6 与系统语言差异）。"""
    try:
        out = subprocess.run(
            ["netstat", "-ano"],
            stdout=subprocess.PIPE,
            stderr=subprocess.DEVNULL,
            text=True,
            encoding="utf-8",
            errors="replace",
            timeout=15,
        ).stdout
    except (OSError, subprocess.SubprocessError):
        return None

    for line in out.splitlines():
        parts = line.split()
        # Windows: Proto  Local Address  Foreign Address  State  PID
        if len(parts) < 5 or parts[0].upper() != "TCP":
            continue
        local, foreign, pid_text = parts[1], parts[2], parts[-1]
        if not pid_text.isdigit() or int(pid_text) == 0:
            continue
        if local.rsplit(":", 1)[-1] != str(port):
            continue
        # 监听套接字的外地址端口为 0（0.0.0.0:0 或 [::]:0）；不依赖本地化的 State 文本。
        if not foreign.rsplit(":", 1)[-1] == "0":
            continue
        return int(pid_text)
    return None


def _query_process_info(pid: int) -> tuple[str | None, str | None]:
    """返回运行中进程的 (可执行文件完整路径, 原始命令行)。仅 Windows，失败返回 (None, None)。"""
    if os.name != "nt":
        return None, None
    try:
        from ctypes import wintypes

        kernel32 = ctypes.WinDLL("kernel32", use_last_error=True)
        kernel32.OpenProcess.argtypes = [wintypes.DWORD, wintypes.BOOL, wintypes.DWORD]
        kernel32.OpenProcess.restype = wintypes.HANDLE
        kernel32.QueryFullProcessImageNameW.argtypes = [
            wintypes.HANDLE,
            wintypes.DWORD,
            wintypes.LPWSTR,
            ctypes.POINTER(wintypes.DWORD),
        ]
        kernel32.QueryFullProcessImageNameW.restype = wintypes.BOOL
        handle = kernel32.OpenProcess(0x1000, False, pid)  # PROCESS_QUERY_LIMITED_INFORMATION
        if not handle:
            return None, None
        try:
            exe_buf = ctypes.create_unicode_buffer(32768)
            size = wintypes.DWORD(len(exe_buf))
            exe = None
            if kernel32.QueryFullProcessImageNameW(handle, 0, exe_buf, ctypes.byref(size)):
                exe = exe_buf.value or None

            class UnicodeString(ctypes.Structure):
                _fields_ = [("Length", wintypes.USHORT), ("MaximumLength", wintypes.USHORT), ("Buffer", ctypes.c_void_p)]

            ntdll = ctypes.WinDLL("ntdll")
            ntdll.NtQueryInformationProcess.argtypes = [
                wintypes.HANDLE,
                ctypes.c_int,
                ctypes.c_void_p,
                wintypes.ULONG,
                ctypes.POINTER(wintypes.ULONG),
            ]
            ntdll.NtQueryInformationProcess.restype = ctypes.c_long
            ret_len = wintypes.ULONG(0)
            # ProcessCommandLineInformation = 60；先探测所需字节数（STATUS_INFO_LENGTH_MISMATCH）。
            ntdll.NtQueryInformationProcess(handle, 60, None, 0, ctypes.byref(ret_len))
            cmdline = None
            if ret_len.value:
                buf = ctypes.create_string_buffer(ret_len.value)
                status = ntdll.NtQueryInformationProcess(handle, 60, buf, ret_len.value, ctypes.byref(ret_len))
                if status == 0:
                    ustr = UnicodeString.from_buffer(buf)
                    if ustr.Buffer and ustr.Length:
                        cmdline = ctypes.wstring_at(ustr.Buffer, ustr.Length // 2)
            return exe, cmdline
        finally:
            kernel32.CloseHandle(handle)
    except Exception:  # noqa: BLE001 - 查询失败时由调用方退回保存的启动命令
        return None, None


def _terminate(pid: int) -> None:
    if os.name == "nt":
        subprocess.run(
            ["taskkill", "/PID", str(pid), "/F"],
            stdout=subprocess.DEVNULL,
            stderr=subprocess.DEVNULL,
            check=False,
        )
    else:
        try:
            os.kill(pid, signal.SIGTERM)
        except OSError:
            pass


def _sha256(path: Path) -> str:
    digest = hashlib.sha256()
    with path.open("rb") as fh:
        for chunk in iter(lambda: fh.read(1024 * 1024), b""):
            digest.update(chunk)
    return digest.hexdigest()


def _sync_jar(jar: Path, target: Path, port: int, restart: bool) -> None:
    target.parent.mkdir(parents=True, exist_ok=True)
    listening = _port_listening(port)
    changed = (not target.exists()) or _sha256(jar) != _sha256(target)
    if listening and changed and not restart:
        print(f"[sync] 注意：{jar.name} 已变化，但 server 正在运行（端口 {port}）。为避免类加载错乱，本次未替换 jar；", file=sys.stderr)
        print("[sync]       改了 Java 代码请加 --restart 重启 server。", file=sys.stderr)
    elif changed:
        shutil.copyfile(jar, target)
        print(f"[sync] jar  -> {target}")
    else:
        print("[sync] jar 未变化，跳过")


def _extract_page(jar: Path, fe_dir: Path, name: str) -> int:
    """把 jar 内 page/ 解包到 fe_dir（不删除目标中已有的多余文件）。"""
    fe_dir.mkdir(parents=True, exist_ok=True)
    count = 0
    with zipfile.ZipFile(jar) as zf:
        for entry in zf.infolist():
            if entry.is_dir() or entry.filename.endswith("/") or not entry.filename.startswith("page/"):
                continue
            rel = entry.filename[len("page/"):]
            parts = rel.split("/")
            if not rel or rel.startswith("/") or "\\" in rel or ":" in rel or ".." in parts:
                raise ValueError(f"非法的插件页面资源路径：{entry.filename}")
            dest = fe_dir.joinpath(*parts)
            dest.parent.mkdir(parents=True, exist_ok=True)
            with zf.open(entry) as src, dest.open("wb") as dst:
                shutil.copyfileobj(src, dst)
            count += 1
    if count == 0:
        raise ValueError("插件 jar 内没有 page/ 资源")
    marker = f"type=server\r\nfile={name}.jar\r\n"
    (fe_dir / ".jarboot-plugin").write_bytes(marker.encode("utf-8"))
    return count


def _read_state(state_file: Path) -> tuple[str | None, str | None]:
    if not state_file.is_file():
        return None, None
    try:
        text = state_file.read_text(encoding="utf-8").replace("\r\n", "\n")
        exe, sep, cmd = text.partition("\n")
        if sep and exe.strip() and cmd.strip():
            return exe.strip().strip('"'), cmd.lstrip("\n")
    except OSError:
        pass
    return None, None


def _restart_server(root: Path, home: Path, port: int) -> bool:
    log_dir = home / "logs"
    log_dir.mkdir(parents=True, exist_ok=True)
    state_file = log_dir / "dev-server.cmd.txt"  # 记住上次成功启动的命令，供下次无进程时复用

    listening = _port_listening(port)
    pid = _find_listening_pid(port) if listening else None
    exe: str | None = None
    cmd: str | None = None

    if pid:
        raw_exe, raw_cmd = _query_process_info(pid)
        print(f"[restart] 停止 server pid={pid}（若是 VS Code 调试会话，调试栏会显示已终止）")
        _terminate(pid)
        deadline = time.monotonic() + 20
        while time.monotonic() < deadline and _port_listening(port):
            time.sleep(0.3)
        if raw_cmd:
            cleaned = re.sub(r"-Xrunjdwp:\S+\s*", "", raw_cmd)
            # 去掉开头的可执行文件路径（可能带引号），剩余参数保存到状态文件。
            if cleaned.startswith('"'):
                end = cleaned.find('"', 1)
                exe = raw_exe or cleaned[1:end]
                cmd = cleaned[end + 1:].lstrip()
            else:
                head, _, tail = cleaned.partition(" ")
                exe = raw_exe or head
                cmd = tail.lstrip()
            if exe and cmd:
                state_file.write_bytes(f"{exe}\r\n{cmd}".encode("utf-8"))
    elif listening:
        print(f"[restart] 端口 {port} 在监听，但无法定位监听进程（非 Windows 或权限不足），尝试复用保存的启动命令")

    if not cmd:
        saved_exe, saved_cmd = _read_state(state_file)
        exe = exe or saved_exe
        cmd = saved_cmd

    if not exe or not cmd:
        print(f"[restart] 没有可复用的启动命令（端口 {port} 无进程、{state_file} 不存在），请在 VS Code 里按 F5 启动")
        return False

    # 工作目录：按发布包布局启动（-jar components/jarboot-server.jar，相对路径）的进程必须以 home 为 cwd；
    # VS Code 调试（classpath 方式，-javaagent 绝对路径）则用仓库根目录。
    if re.search(r"-jar\s+\"?components[/\\]jarboot-server\.jar", cmd):
        cwd_dir = home
    else:
        cwd_dir = root
    print(f"[restart] 重新启动：{exe}")
    print(f"[restart] 工作目录：{cwd_dir}")
    print("[restart]   （不含调试参数；需要断点请在 VS Code 里按 F5 重新调试启动）")
    env = os.environ.copy()
    env["JARBOOT_HOME"] = str(home)

    out_log = open(log_dir / "dev-server.out.log", "wb")
    err_log = open(log_dir / "dev-server.err.log", "wb")
    try:
        flags = getattr(subprocess, "CREATE_NO_WINDOW", 0)
        # 传完整命令行字符串并指定 executable，保持原参数里的引号/空格不被重新转义。
        command_line = f'"{exe}" {cmd}'
        subprocess.Popen(
            command_line,
            executable=exe,
            cwd=str(cwd_dir),
            env=env,
            stdin=subprocess.DEVNULL,
            stdout=out_log,
            stderr=err_log,
            creationflags=flags,
        )
    except OSError as exc:
        print(f"[restart] 启动失败：{exc}", file=sys.stderr)
        return False
    finally:
        out_log.close()
        err_log.close()

    deadline = time.monotonic() + 90
    while time.monotonic() < deadline:
        if _port_listening(port):
            break
        time.sleep(0.5)
    if _port_listening(port):
        print(f"[restart] server 已在端口 {port} 重新就绪")
        return True
    print(f"[restart] 等待 90s 仍未监听 {port}，请查看 {log_dir / 'dev-server.out.log'} / dev-server.err.log", file=sys.stderr)
    return False


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description="把插件 jar 与 page/ 资源同步到 JarBoot 本地调试 home")
    parser.add_argument("--name", default="ai-chat-plugin", help="插件目录名，也是 jar 名与 fe/ 目录名（默认 ai-chat-plugin）")
    parser.add_argument("--restart", action="store_true", help="同步后重启本地调试 server")
    parser.add_argument("--port", type=int, default=9899, help="本地调试 server 端口（默认 9899）")
    args = parser.parse_args(argv)

    root = Path(__file__).resolve().parent.parent
    home = root / "components-dev-home"
    jar = root / "plugins" / args.name / "target" / f"{args.name}.jar"
    server_dir = home / "plugins" / "server"
    fe_dir = home / "fe" / args.name

    if not jar.is_file():
        print(f"找不到插件 jar：{jar}，先执行 npm run build:plugin-* 与 mvn package", file=sys.stderr)
        return 1
    if not server_dir.is_dir():
        print(f"找不到 {server_dir}，先运行 python .vscode/prepare-dev-home.py", file=sys.stderr)
        return 1

    try:
        _sync_jar(jar, server_dir / f"{args.name}.jar", args.port, args.restart)
        count = _extract_page(jar, fe_dir, args.name)
    except (OSError, ValueError, zipfile.BadZipFile) as exc:
        print(f"[sync] 失败：{exc}", file=sys.stderr)
        return 1
    print(f"[sync] page -> {fe_dir} ({count} files)")

    if not args.restart:
        print("[sync] 完成。前端改动：浏览器刷新即可；改了 Java 代码请加 --restart 重启 server。")
        return 0

    return 0 if _restart_server(root, home, args.port) else 1


if __name__ == "__main__":
    sys.exit(main())
