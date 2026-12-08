@echo off
rem ============================================================
rem  AscentSys - compile everything into bin\
rem  Double click this file (needs JDK 11+, javac on PATH).
rem ============================================================
chcp 65001 >nul
cd /d "%~dp0"

where javac >nul 2>nul
if errorlevel 1 goto NO_JAVA
where java >nul 2>nul
if errorlevel 1 goto NO_JAVA

echo [1/3] cleaning bin ...
if exist bin rmdir /s /q bin
mkdir bin

echo [2/3] compiling sources ...
dir /s /b src\*.java > "%TEMP%\ascentsys-sources.txt"
javac -encoding UTF-8 --release 11 -d bin @"%TEMP%\ascentsys-sources.txt"
if errorlevel 1 goto COMPILE_FAILED
del "%TEMP%\ascentsys-sources.txt" >nul 2>nul

echo [3/3] copying resources ...
if exist src\images (
    mkdir bin\images
    copy /y src\images\* bin\images\ >nul
)
if exist src\resources (
    copy /y src\resources\* bin\ >nul
)

echo.
echo Build OK. Now double click start-all.bat
pause
exit /b 0

:COMPILE_FAILED
echo.
echo [ERROR] compile failed, see messages above.
pause
exit /b 1

:NO_JAVA
echo.
echo [ERROR] javac / java not found. Install JDK 11+ and add its bin folder to PATH.
pause
exit /b 1
