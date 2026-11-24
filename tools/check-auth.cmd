@echo off
rem Wrapper: runs manual-auth-check.ps1 with ExecutionPolicy Bypass.
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0manual-auth-check.ps1" %*
