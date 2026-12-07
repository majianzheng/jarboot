@echo off
setlocal
chcp 65001 >nul
if not exist "%JAVA_HOME%\bin\javaw.exe" echo Please set the JAVA_HOME variable in your environment, We need java(x64)! jdk8 or later is better! & exit /b 1
set "JAVAW=%JAVA_HOME%\bin\javaw.exe"
set "JAVA=%JAVA_HOME%\bin\java.exe"
for %%i in ("%~dp0..\..") do set "JARBOOT_HOME=%%~fi"
pushd "%JARBOOT_HOME%"
if not exist ".cache" mkdir ".cache"
if not exist "logs" mkdir "logs"

rem -b: 后台模式（由守护进程调用），不显示暂停
set "NO_PAUSE="
if /i "%~1"=="-b" set "NO_PAUSE=1"

rem JVM Configuration
set "JARBOOT_JVM_OPTS=-Xms512m -Xmx1g -XX:+UseG1GC -XX:MaxGCPauseMillis=5000 -XX:-OmitStackTraceInFastThrow -XX:+HeapDumpOnOutOfMemoryError -XX:HeapDumpPath=logs\java_heapdump.hprof"
set "JARBOOT_OPTS=-Djdk.attach.allowAttachSelf=true -Dloader.path=components\lib,plugins\server -Dfile.encoding=UTF-8 -Djava.io.tmpdir=.cache"

rem start jarboot server
set "SERVER=components\jarboot-server.jar"
start "" "%JAVAW%" %JARBOOT_JVM_OPTS% %JARBOOT_OPTS% -jar "%SERVER%" jarboot.jarboot
echo Jarboot server started.

rem start jarboot daemon, output to logs\daemon.log
set "DAEMON_VM=-Xms50m -Xmx100m -XX:+UseG1GC -XX:MaxGCPauseMillis=5000 -Dfile.encoding=UTF-8 -Djava.io.tmpdir=.cache"
start "jarboot-daemon" /b "%JAVA%" %DAEMON_VM% -cp "components\jarboot-tools.jar" io.github.majianzheng.jarboot.tools.daemon.ServerDaemon 1>>"logs\daemon.log" 2>&1
echo Jarboot daemon started.
echo Start Jarboot success.
echo You can check %JARBOOT_HOME%\logs\jarboot.log

if not defined NO_PAUSE pause
popd
