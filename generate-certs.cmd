@echo off
setlocal
powershell -ExecutionPolicy Bypass -File "%~dp0generate-certs.ps1" %*
endlocal
