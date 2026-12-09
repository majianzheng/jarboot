# 生成 server 调试所需的 JARBOOT_HOME（components-dev-home）
# 用法：在仓库根执行  powershell -File .vscode\prepare-dev-home.ps1 [-SourceZip packaging\target\jarboot-bin.zip]

param([string]$SourceZip = "packaging\target\jarboot-bin.zip")

$ErrorActionPreference = 'Stop'
$dest = Join-Path $PSScriptRoot '..\components-dev-home'
$dest = [System.IO.Path]::GetFullPath($dest)

if (-not (Test-Path $SourceZip)) {
    Write-Host "未找到 $SourceZip，请先构建："
    Write-Host "  mvn -q -Pprod package '-Dexec.skip=true' '-Dmaven.test.skip=true'"
    exit 1
}

if (Test-Path $dest) {
    Write-Host "已存在 $dest，跳过（如需重建请先删除）"
    exit 0
}

Write-Host "解压 $SourceZip -> $dest"
Add-Type -AssemblyName System.IO.Compression.FileSystem
$tmp = Join-Path $env:TEMP ("jarboot-devhome-" + [guid]::NewGuid().ToString('N').Substring(0, 8))
[System.IO.Compression.ZipFile]::ExtractToDirectory((Resolve-Path $SourceZip).Path, $tmp)

# zip 内有一层 jarboot/ 目录
$inner = Get-ChildItem $tmp | Select-Object -First 1
Move-Item $inner.FullName $dest
Remove-Item -Recurse -Force $tmp

Write-Host "完成：JARBOOT_HOME = $dest"
Write-Host "首次启动 server 若报 agent 路径错误，属正常（components 下文件齐全即可）。"
