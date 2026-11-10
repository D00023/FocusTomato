@echo off
setlocal
rem Wrapper for tools/build.ps1 — works even when the PowerShell execution policy
rem in the current host blocks unsigned scripts.
powershell.exe -NoProfile -ExecutionPolicy Bypass -File "%~dp0build.ps1" %*
exit /b %ERRORLEVEL%