# Build jarboot-tools.jar from the already-compiled tools/target/classes, adding the
# DevClasspathAgent manifest headers (Premain-Class / Agent-Class).
#
# Used by the "build-dev-agent" preLaunchTask so the server debug launch can load
# plugins/server/*.jar via -javaagent (equivalent to production's loader.path).
#
# Why not mvn: the VSCode Java language server auto-builds in the background
# (updateBuildConfiguration=automatic). Running mvn -am at F5 races with it on target/
# and fails with file-lock errors. This script reuses the language server's output.
# If the classes are not compiled yet, it falls back to a Maven build.

param(
    [string]$Repo = (Split-Path -Parent $PSScriptRoot)
)
$ErrorActionPreference = 'Stop'

$classes = Join-Path $Repo 'tools\target\classes'
$target  = Join-Path $Repo 'tools\target'
# 独立文件名：正在调试的 server 以 -javaagent 加载着这个 jar，会锁住文件；
# 若覆盖同名文件会失败（这也是直接用 mvn 时 preLaunchTask 退出码 1 的根因）。
$jarOut  = Join-Path $target 'jarboot-dev-agent.jar'
$agentClass = 'io\github\majianzheng\jarboot\dev\DevClasspathAgent.class'

# Language server has not compiled tools yet -> build once with Maven
if (-not (Test-Path (Join-Path $classes $agentClass))) {
    Write-Host '[build-dev-agent] tools/target/classes not compiled, falling back to mvn'
    $mvn = (Get-Command mvn -ErrorAction SilentlyContinue).Source
    if (-not $mvn) { Write-Error 'mvn not found and tools/target/classes missing'; exit 1 }
    # 2>&1 + Out-Null：吞掉 JDK 25 对 Maven 自身的 native-access 警告，避免任务面板出现假错误
    & $mvn -q -pl tools -am package '-Dmaven.test.skip=true' 2>&1 | Out-Null
    if ($LASTEXITCODE -ne 0) { Write-Error "mvn build failed (exit $LASTEXITCODE)"; exit 1 }
    Write-Host "[build-dev-agent] classes built by maven"
}

# Write a minimal manifest: Main-Class (CLI) + agent headers
$manifestDir = Join-Path $target 'dev-agent-manifest'
New-Item -ItemType Directory -Path $manifestDir -Force | Out-Null
$manifest = @(
    'Manifest-Version: 1.0',
    'Main-Class: io.github.majianzheng.jarboot.tools.shell.JarbootShell',
    'Premain-Class: io.github.majianzheng.jarboot.dev.DevClasspathAgent',
    'Agent-Class: io.github.majianzheng.jarboot.dev.DevClasspathAgent'
) -join "`r`n"
$manifestPath = Join-Path $manifestDir 'MANIFEST.MF'
[System.IO.File]::WriteAllText($manifestPath, $manifest + "`r`n`r`n", [System.Text.Encoding]::ASCII)

# Package classes + manifest (and resources such as logback.xml if present).
# Dedicated file name so it never collides with jarboot-tools.jar (which a running
# session or the language server may hold open).
# Package classes + manifest into a jar (a jar is a zip whose first entry is the manifest).
# Use .NET ZipArchive instead of the jar tool: no shell quoting issues, no dependence on
# PowerShell argument parsing, and deterministic manifest-first ordering.
Add-Type -AssemblyName System.IO.Compression
Add-Type -AssemblyName System.IO.Compression.FileSystem
if (Test-Path $jarOut) { Remove-Item $jarOut -Force -ErrorAction SilentlyContinue }
$zip = [System.IO.File]::Open($jarOut, [System.IO.FileMode]::CreateNew)
try {
    $archive = New-Object System.IO.Compression.ZipArchive($zip, [System.IO.Compression.ZipArchiveMode]::Create)
    try {
        # manifest 必须是第一个条目，且不能压缩（JarFile 读取要求）
        $entry = $archive.CreateEntry('META-INF/MANIFEST.MF', [System.IO.Compression.CompressionLevel]::NoCompression)
        $es = $entry.Open()
        $bytes = [System.IO.File]::ReadAllBytes($manifestPath)
        $es.Write($bytes, 0, $bytes.Length)
        $es.Close()
        # 目录条目（JarFile 对无目录条目的 jar 也能读，但保留它们更接近标准布局）
        $root = (Get-Item $classes).FullName
        Get-ChildItem -Path $classes -Recurse -File | ForEach-Object {
            $rel = $_.FullName.Substring($root.Length + 1).Replace('\', '/')
            $e = $archive.CreateEntry($rel, [System.IO.Compression.CompressionLevel]::Optimal)
            $s = $e.Open()
            $src = [System.IO.File]::OpenRead($_.FullName)
            try { $src.CopyTo($s) } finally { $src.Close(); $s.Close() }
        }
    } finally {
        $archive.Dispose()
    }
} finally {
    $zip.Close()
}
Write-Host "[build-dev-agent] built: $jarOut"
exit 0
