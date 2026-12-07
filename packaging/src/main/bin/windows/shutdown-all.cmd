@echo off
setlocal
chcp 65001 >nul
if not exist "%JAVA_HOME%\bin\java.exe" echo Please set the JAVA_HOME variable in your environment, We need java(x64)! jdk8 or later is better! & exit /b 1
set "JAVA=%JAVA_HOME%\bin\java.exe"
for %%i in ("%~dp0..\..") do set "JARBOOT_HOME=%%~fi"
pushd "%JARBOOT_HOME%"
if not exist ".cache" mkdir ".cache"

set "VM_OPTS=-Xms50m -Xmx100m -XX:+UseG1GC -XX:MaxGCPauseMillis=5000 -Dfile.encoding=UTF-8 -Djava.io.tmpdir=.cache"

rem shutdown-all：终止daemon与server（含进程树），与shutdown.cmd行为一致
"%JAVA%" %VM_OPTS% -cp "components\jarboot-tools.jar" io.github.majianzheng.jarboot.tools.shell.Shutdown %*
set "EXIT_CODE=%ERRORLEVEL%"
popd
exit /b %EXIT_CODE%
