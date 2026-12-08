@echo off
rem ============================================================
rem  AscentSys - start server only (close this window to stop)
rem  Data lives in .\data\ascent-store.bin
rem ============================================================
chcp 65001 >nul
cd /d "%~dp0"

if not exist "bin\com\ascent\server\ServerMain.class" goto NO_BUILD

echo AscentSys server will listen on 127.0.0.1:5150
echo Close this window (or press Ctrl+C) to stop.
echo.
java -Dfile.encoding=UTF-8 -cp bin com.ascent.server.ServerMain
echo.
echo Server stopped.
pause
exit /b 0

:NO_BUILD
echo.
echo [ERROR] bin\ not found. Double click build.bat first.
pause
exit /b 1
