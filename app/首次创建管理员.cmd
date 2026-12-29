@echo off
cd /d "%~dp0"
powershell.exe -NoProfile -ExecutionPolicy RemoteSigned -File ".\start.ps1" -Initialize
if errorlevel 1 pause
