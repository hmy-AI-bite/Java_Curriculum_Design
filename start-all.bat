@echo off
rem ============================================================
rem  AscentSys - start server + client
rem  Double click this file. The server window must stay open.
rem ============================================================
chcp 65001 >nul
cd /d "%~dp0"

if not exist "bin\com\ascent\server\ServerMain.class" (
    echo bin\ not found, building first ...
    call build.bat
    if not exist "bin\com\ascent\server\ServerMain.class" exit /b 1
)

where javaw >nul 2>nul
if errorlevel 1 goto NO_JAVA

echo Starting server on port 5150 ...
start "AscentSys Server (close this window to stop)" cmd /k "java -Dfile.encoding=UTF-8 -cp bin com.ascent.server.ServerMain"

rem timeout fails when stdin is redirected, ping is safe
ping -n 4 127.0.0.1 >nul

echo Starting client ...
start "" javaw -Dfile.encoding=UTF-8 -cp bin com.ascent.ui.Ascentsys
exit /b 0

:NO_JAVA
echo.
echo [ERROR] javaw not found. Install JDK 11+ and add its bin folder to PATH.
pause
exit /b 1
