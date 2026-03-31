@echo off
setlocal
powershell -ExecutionPolicy Bypass -File "%~dp0start-demo-local.ps1" %*
endlocal
