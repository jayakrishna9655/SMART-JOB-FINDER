@echo off
setlocal

echo ===================================================
echo Stopping Smart Job Finder
echo ===================================================

cd /d "%~dp0"

set "APP_PORT=%PORT%"
if "%APP_PORT%"=="" if exist ".env" for /f "usebackq tokens=1,* delims==" %%a in (".env") do if /i "%%a"=="PORT" set "APP_PORT=%%b"
if "%APP_PORT%"=="" set "APP_PORT=8080"

:: Finds this folder's JAR, or the app on this port when its health check confirms it is this app.
:: An app started as Administrator hides its command line. Never stops anything else that uses the port.
powershell -NoProfile -Command "$ids = @(Get-CimInstance Win32_Process -Filter \"Name='java.exe'\" | Where-Object { $_.CommandLine -like ('*' + (Get-Location).Path + '\target\smart-job-finder-*') } | ForEach-Object { $_.ProcessId }); try { if ((Invoke-RestMethod -TimeoutSec 3 ('http://127.0.0.1:' + $env:APP_PORT + '/api/health')).application -eq 'Smart Job Finder') { $ids += @(Get-NetTCPConnection -LocalPort $env:APP_PORT -State Listen | ForEach-Object { $_.OwningProcess }) } } catch {}; $ids = @($ids | Sort-Object -Unique); if ($ids.Count -eq 0) { Write-Host '[INFO] No running Smart Job Finder instance detected.'; exit 0 }; $failed = $false; foreach ($id in $ids) { try { Stop-Process -Id $id -Force -ErrorAction Stop; Wait-Process -Id $id -Timeout 10 -ErrorAction SilentlyContinue; Write-Host ('[SUCCESS] Stopped Smart Job Finder, PID ' + $id) } catch { $failed = $true; Write-Host ('[ERROR] Could not stop PID ' + $id + '. Run this window as Administrator and try again.') } }; if ($failed) { exit 1 }"
set "RESULT=%ERRORLEVEL%"

echo ===================================================
exit /b %RESULT%
