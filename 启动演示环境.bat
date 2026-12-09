@echo off
setlocal
set "DEP="
for /d %%D in ("%~dp003_*") do if exist "%%D\deployment\start-demo.ps1" set "DEP=%%D\deployment"
if not defined DEP (
  echo [error] deployment folder not found
  pause
  exit /b 1
)
powershell -NoProfile -ExecutionPolicy Bypass -File "%DEP%\start-demo.ps1" %*
pause
