@echo off
chcp 65001 >nul
setlocal enabledelayedexpansion

set sourceDir=%~dp0
set sourceDir=%sourceDir:~0,-13%

set "installDir="
set "autoConfirm=false"

:: 解析命令行参数
:parse_args
if "%1"=="" goto :check_install_dir
if "%1"=="-d" (
    set "installDir=%2"
    shift
    shift
    goto :parse_args
)
if "%1"=="-y" (
    set "autoConfirm=true"
    shift
    goto :parse_args
)
shift
goto :parse_args

:check_install_dir
@rem 检查是否提供了安装目录
if "!installDir!"=="" (
    echo 未指定安装目录，请输入安装目录路径:
    set /p "installDir="
)

@rem 检查安装目录是否存在
if "!installDir!"=="" (
    echo 错误: 未输入安装目录路径
    pause
    exit /b 1
)

if not exist "!installDir!" (
    echo 错误: 指定的安装目录不存在: !installDir!
    pause
    exit /b 1
)

echo Install directory: !installDir!

@rem 步骤1: 提示是否继续（将关闭系统）
if "!autoConfirm!"=="false" (
    echo 警告：升级将关闭系统，是否继续 [Y/N]
    set /p "confirm="
    if /i not "!confirm!"=="Y" (
        echo 升级已取消
        pause
        exit /b 0
    )
) else (
    echo 自动确认模式：正在关闭系统...
)

@rem 关闭系统。优先用升级包里的新 tools jar（含进程树终止修复、带退出码），JARBOOT_HOME 指向安装目录；
@rem 安装目录里旧的 shutdown.cmd 会用旧版 taskkill /T 把升级脚本自己杀掉。
set "SHUTDOWN_FAILED=false"
set "NEW_TOOLS_JAR=%sourceDir%\components\jarboot-tools.jar"
set "SHUTDOWN_VM=-Xms50m -Xmx100m -XX:+UseG1GC -XX:MaxGCPauseMillis=5000 -Dfile.encoding=UTF-8 -Djava.io.tmpdir=.cache"
if exist "!NEW_TOOLS_JAR!" (
    if not exist "%JAVA_HOME%\bin\java.exe" (
        echo 错误: 未设置 JAVA_HOME，无法关闭系统。
        set "SHUTDOWN_FAILED=true"
    ) else (
        echo 正在关闭系统...
        pushd "!installDir!"
        if not exist ".cache" mkdir ".cache"
        rem JARBOOT_HOME 必须指向安装目录：pid 文件、daemon.lock、shutdown 标志都在安装目录的 .cache 下
        set "JARBOOT_HOME=!installDir!"
        "%JAVA_HOME%\bin\java.exe" !SHUTDOWN_VM! -DJARBOOT_HOME="!installDir!" -cp "!NEW_TOOLS_JAR!" io.github.majianzheng.jarboot.tools.shell.Shutdown
        if errorlevel 1 set "SHUTDOWN_FAILED=true"
        popd
    )
) else (
    set "shutdownScript=!installDir!\bin\windows\shutdown.cmd"
    if exist "!shutdownScript!" (
        echo 正在关闭系统...
        call "!shutdownScript!" < nul
        if errorlevel 1 set "SHUTDOWN_FAILED=true"
    ) else (
        echo 警告: shutdown.cmd 脚本未找到: !shutdownScript!
    )
)

@rem 关闭失败时必须中止：服务仍在运行时替换 components 会把安装目录弄坏，且新版本也起不来
if "!SHUTDOWN_FAILED!"=="true" (
    echo 错误: 关闭系统失败，服务端或守护进程仍在运行，升级已中止，未修改任何文件。
    echo 请查看 !installDir!\logs\jarboot.log 后重试，或手动执行 shutdown.cmd 后再升级。
    if "!autoConfirm!"=="false" pause
    exit /b 1
)

@rem 等待一段时间确保系统完全关闭
@rem 用绝对路径，避免 PATH 里 git/msys 的 GNU timeout 抢先（它不认识 /t 参数）
"%SystemRoot%\System32\timeout.exe" /t 5 /nobreak >nul

@rem 步骤2 删除安装目录下的components、fe目录
echo 正在删除旧文件...
if exist "!installDir!\components" (
    rd /s /q "!installDir!\components"
)
if exist "!installDir!\fe" (
    rd /s /q "!installDir!\fe"
)


echo 复制新文件...

@rem 拷贝components目录
if exist "%sourceDir%\components" (
    xcopy "%sourceDir%\components" "!installDir!\components" /E /I /H /Y >nul
)

@rem 拷贝fe目录
if exist "%sourceDir%\fe" (
    xcopy "%sourceDir%\fe" "!installDir!\fe" /E /I /H /Y >nul
)

@rem 拷贝plugins目录
if exist "%sourceDir%\plugins" (
    xcopy "%sourceDir%\plugins" "!installDir!\plugins" /E /I /H /Y >nul
)

@rem 拷贝bin目录
if exist "%sourceDir%\bin" (
    xcopy "%sourceDir%\bin" "!installDir!\bin" /E /I /H /Y >nul
)

@rem 拷贝script目录
if exist "%sourceDir%\script" (
    xcopy "%sourceDir%\script" "!installDir!\script" /E /I /H /Y >nul
)

@rem 拷贝conf、data、script、workspace目录（如果安装目录中不存在则拷贝，若存在则忽略）
if exist "%sourceDir%\conf" (
    if not exist "!installDir!\conf" (
        xcopy "%sourceDir%\conf" "!installDir!\conf" /E /I /H /Y >nul
    )
)

if exist "%sourceDir%\data" (
    if not exist "!installDir!\data" (
        xcopy "%sourceDir%\data" "!installDir!\data" /E /I /H /Y >nul
    )
)

if exist "%sourceDir%\workspace" (
    if not exist "!installDir!\workspace" (
        xcopy "%sourceDir%\workspace" "!installDir!\workspace" /E /I /H /Y >nul
    )
)

@rem 拷贝说明文档README.md和README_CN.md
if exist "%sourceDir%\README.md" (
    copy "%sourceDir%\README.md" "!installDir!\README.md" >nul
)
if exist "%sourceDir%\README_CN.md" (
    copy "%sourceDir%\README_CN.md" "!installDir!\README_CN.md" >nul
)

@rem 步骤4 提示升级完成，询问是否启动系统
set "startSystem=false"
if "!autoConfirm!"=="false" (
    echo 升级完成！是否立即启动系统 [Y/n]
    set /p "startConfirm="

    @rem 默认选是
    if "!startConfirm!"=="" set "startConfirm=Y"
    if /i "!startConfirm!"=="Y" (
        set "startSystem=true"
    ) else (
        set "startSystem=false"
    )
) else (
    echo 自动确认模式：正在启动系统...
    set "startSystem=true"
)

if "!startSystem!"=="true" (
    set "startupScript=!installDir!\bin\windows\startup.cmd"
    if exist "!startupScript!" (
        echo 正在启动系统...
        echo. | call "!startupScript!"
    ) else (
        echo 错误: startup.cmd 脚本未找到: !startupScript!
    )
) else (
    echo 升级已完成，系统未启动。你可以手动执行 !installDir!\bin\windows\startup.cmd 启动系统
)

echo 升级执行完毕
if "!autoConfirm!"=="false" (
    echo 执行完毕，按任意键退出...
    pause
)
echo 执行完成，退出...
