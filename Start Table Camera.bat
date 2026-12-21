@echo off
setlocal
title Smart Coffee - Table Camera (Windows)

set "SCRIPT=%~dp0Smart-Retail-Management\tools\table-camera\table_camera.py"

where python >nul 2>nul
if errorlevel 1 (
    echo Python 3 is not installed yet.
    echo Download Python from https://www.python.org/downloads/ and check "Add Python to PATH".
    echo Then install OpenCV:
    echo     pip install opencv-python numpy
    pause
    exit /b 1
)

python -c "import cv2, numpy" >nul 2>nul
if errorlevel 1 (
    echo Installing required packages ^(opencv-python numpy^)...
    python -m pip install opencv-python numpy
    if errorlevel 1 (
        echo Failed to install OpenCV.
        pause
        exit /b 1
    )
)

echo Starting Smart Coffee Table Camera...
echo Tip: add --demo if you want to test without a webcam.
python "%SCRIPT%" %*
pause
