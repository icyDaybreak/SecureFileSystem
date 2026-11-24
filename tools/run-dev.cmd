@echo off
rem Wrapper: runs run-dev.ps1 with ExecutionPolicy Bypass (no admin needed).
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0run-dev.ps1" %*
