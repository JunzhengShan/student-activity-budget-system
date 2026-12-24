@echo off
powershell.exe -NoProfile -ExecutionPolicy RemoteSigned -File "%~dp0run-funds-demo.ps1" -Accounts
pause
