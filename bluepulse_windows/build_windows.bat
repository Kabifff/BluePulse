@echo off
title Blue Pulse Windows Builder
setlocal
cd /d "%~dp0"
set ROOT=%~dp0
echo ========================================================
echo  Building Blue Pulse for Windows 10/11
echo   1) Installed app  (dist\BluePulse\ + installer)
echo   2) Portable app   (dist\BluePulse-Portable.exe)
echo ========================================================

if not exist venv (
    python -m venv venv || goto :error
)
call venv\Scripts\activate.bat
python -m pip install --upgrade pip
pip install -r requirements.txt || goto :error
python -m unittest discover tests || goto :error

set COMMON=--noconfirm --windowed --icon "%ROOT%bluepulse.ico" --add-data "%ROOT%bluepulse.ico;." --add-data "%ROOT%..\shared\bluetooth_names.json;." --collect-all customtkinter --collect-submodules bleak --collect-all winrt

rem ---- Installed flavor (folder build, data in %%LOCALAPPDATA%%\BluePulse)
if exist build\installed rmdir /s /q build\installed
mkdir build\installed
copy /y bluepulse_desktop.py build\installed\ >nul
copy /y bluepulse_ble.py build\installed\ >nul
copy /y bluepulse_files.py build\installed\ >nul
copy /y bluepulse_interference.py build\installed\ >nul
echo FLAVOR = "installed"> build\installed\bluepulse_flavor.py
pyinstaller %COMMON% --onedir --name BluePulse --workpath build\work-installed --specpath build build\installed\bluepulse_desktop.py || goto :error

rem ---- Portable flavor (single EXE, data in BluePulse_Data next to the EXE)
if exist build\portable rmdir /s /q build\portable
mkdir build\portable
copy /y bluepulse_desktop.py build\portable\ >nul
copy /y bluepulse_ble.py build\portable\ >nul
copy /y bluepulse_files.py build\portable\ >nul
copy /y bluepulse_interference.py build\portable\ >nul
echo FLAVOR = "portable"> build\portable\bluepulse_flavor.py
pyinstaller %COMMON% --onefile --name BluePulse-Portable --workpath build\work-portable --specpath build build\portable\bluepulse_desktop.py || goto :error

rem ---- Installer (needs NSIS: https://nsis.sourceforge.io)
where makensis >nul 2>nul
if %errorlevel%==0 (
    makensis installer\bluepulse.nsi || goto :error
) else (
    echo NSIS not found - skipping the installer. Install NSIS and re-run to build it.
)

echo.
echo ========================================================
echo Build Complete!
echo  Installed app : dist\BluePulse\BluePulse.exe
echo  Installer     : dist\BluePulse-Setup-1.5.0.exe
echo  Portable EXE  : dist\BluePulse-Portable.exe
echo Portable keeps config and CSV logs in BluePulse_Data\
echo next to the EXE, so it runs cleanly off a USB drive.
echo ========================================================
pause
exit /b 0

:error
echo.
echo Build failed. See the messages above.
pause
exit /b 1
