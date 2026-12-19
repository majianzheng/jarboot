#!/usr/bin/env python3
"""生成 server 调试所需的 JARBOOT_HOME（components-dev-home）。

用法（仓库根目录）：
    python .vscode/prepare-dev-home.py [--source-zip packaging/target/jarboot-bin.zip]
"""

from __future__ import annotations

import argparse
import shutil
import subprocess
import sys
import tempfile
import zipfile
from pathlib import Path


def prepare_dev_home(source_zip: Path) -> int:
    home = (Path(__file__).resolve().parent.parent / "components-dev-home").resolve()

    if home.exists():
        print(f"已存在 {home}，跳过（如需重建请先删除）")
        return 0

    if not source_zip.is_file():
        print(f"未找到 {source_zip}，请先构建：")
        print("  mvn -q -Pprod package -Dexec.skip=true -Dmaven.test.skip=true")
        return 1

    print(f"解压 {source_zip} -> {home}")
    tmp = Path(tempfile.mkdtemp(prefix="jarboot-devhome-"))
    try:
        with zipfile.ZipFile(source_zip) as zf:
            zf.extractall(tmp)
        # 发布 zip 内有一层 jarboot/ 目录，把它的内容移动到最终 home。
        entries = list(tmp.iterdir())
        if not entries:
            print(f"{source_zip} 是空压缩包，无法生成 {home}", file=sys.stderr)
            return 1
        inner = entries[0]
        home.parent.mkdir(parents=True, exist_ok=True)
        shutil.move(str(inner), str(home))
    except (OSError, zipfile.BadZipFile) as exc:
        print(f"生成 {home} 失败：{exc}", file=sys.stderr)
        return 1
    finally:
        shutil.rmtree(tmp, ignore_errors=True)

    print(f"完成：JARBOOT_HOME = {home}")
    print("首次启动 server 若报 agent 路径错误，属正常（components 下文件齐全即可）。")
    return 0


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description="准备 JarBoot 本地调试 home（components-dev-home）")
    parser.add_argument(
        "--source-zip",
        default="packaging/target/jarboot-bin.zip",
        help="发行包 zip 路径（默认：packaging/target/jarboot-bin.zip）",
    )
    args = parser.parse_args(argv)
    return prepare_dev_home(Path(args.source_zip).resolve())


if __name__ == "__main__":
    sys.exit(main())
