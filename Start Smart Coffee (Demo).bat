@echo off
setlocal
title Smart Coffee - Demo

set "PROJECT_DIR=%~dp0Smart-Retail-Management"
set "OUT_DIR=%PROJECT_DIR%\out"
set "LIB_JAR=%PROJECT_DIR%\lib\flatlaf-3.8.jar"

call :find_java
if errorlevel 1 (
    echo Could not find Java ^(JDK 21+^). Install a JDK or open the project in IntelliJ IDEA.
    pause
    exit /b 1
)

if not exist "%OUT_DIR%" mkdir "%OUT_DIR%"

echo Compiling Smart Coffee...
powershell -NoProfile -Command "$srcs = Get-ChildItem -Recurse '%PROJECT_DIR%\src' -Filter *.java | ForEach-Object { $_.FullName }; & '%JAVAC_EXE%' -encoding UTF-8 -d '%OUT_DIR%' -cp '%LIB_JAR%' $srcs"
if errorlevel 1 (
    echo Compilation failed.
    pause
    exit /b 1
)
if exist "%PROJECT_DIR%\src\ui\gui\assets" (
    if not exist "%OUT_DIR%\ui\gui\assets" mkdir "%OUT_DIR%\ui\gui\assets"
    copy /y "%PROJECT_DIR%\src\ui\gui\assets\*" "%OUT_DIR%\ui\gui\assets\" >nul
)

echo Launching Smart Coffee ^(Demo^)...
echo Sign in as: owner, manager, cashier, or barista  ^(password: demo1234^)
cd /d "%PROJECT_DIR%"
start "Smart Coffee (Demo)" "%JAVAW_EXE%" -cp "out;lib\flatlaf-3.8.jar" App --gui --demo
exit /b 0

:find_java
where javac >nul 2>nul
if not errorlevel 1 (
    set "JAVAC_EXE=javac"
    set "JAVAW_EXE=javaw"
    exit /b 0
)
for /d %%D in ("C:\Program Files\JetBrains\IntelliJ IDEA*") do (
    if exist "%%~D\jbr\bin\javac.exe" (
        set "JAVAC_EXE=%%~D\jbr\bin\javac.exe"
        set "JAVAW_EXE=%%~D\jbr\bin\javaw.exe"
        exit /b 0
    )
)
for /d %%D in ("C:\Program Files\Java\jdk*" "C:\Program Files\Eclipse Adoptium\jdk*") do (
    if exist "%%~D\bin\javac.exe" (
        set "JAVAC_EXE=%%~D\bin\javac.exe"
        set "JAVAW_EXE=%%~D\bin\javaw.exe"
        exit /b 0
    )
)
exit /b 1
