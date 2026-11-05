@echo off
setlocal

echo ===================================================
echo Starting Smart Job Finder
echo ===================================================

cd /d "%~dp0"

set "APP_PORT=%PORT%"
if "%APP_PORT%"=="" if exist ".env" for /f "usebackq tokens=1,* delims==" %%a in (".env") do if /i "%%a"=="PORT" set "APP_PORT=%%b"
if "%APP_PORT%"=="" set "APP_PORT=8080"

:: Do not start a second copy from this folder. An app started as Administrator hides its command line, so also ask the port.
powershell -NoProfile -Command "$running = Get-CimInstance Win32_Process -Filter \"Name='java.exe'\" | Where-Object { $_.CommandLine -like ('*' + (Get-Location).Path + '\target\smart-job-finder-*') }; if (-not $running) { try { $running = (Invoke-RestMethod -TimeoutSec 3 ('http://127.0.0.1:' + $env:APP_PORT + '/api/health')).application -eq 'Smart Job Finder' } catch {} }; if ($running) { exit 0 } else { exit 1 }"
if %ERRORLEVEL%==0 (
    echo [INFO] Smart Job Finder is already running.
    echo Dashboard available at: http://localhost:%APP_PORT%/dashboard
    exit /b 0
)

:: Detect Java 17
set "JAVA_EXE=java.exe"
if exist "C:\Program Files\Java\jdk-17\bin\java.exe" set "JAVA_EXE=C:\Program Files\Java\jdk-17\bin\java.exe"
if defined JAVA_HOME if exist "%JAVA_HOME%\bin\java.exe" set "JAVA_EXE=%JAVA_HOME%\bin\java.exe"

:: Ensure logs and credentials directories exist
if not exist "logs" mkdir "logs"
if not exist "credentials" mkdir "credentials"
if not exist "data\resume" mkdir "data\resume"
if not exist "output" mkdir "output"

:: Check if JAR exists, if not build it
set "JAR_FILE="
for /f "delims=" %%i in ('dir /b /s /a-d target\smart-job-finder-*.jar 2^>nul') do set "JAR_FILE=%%i"
if not defined JAR_FILE (
    echo Building Smart Job Finder application package...
    call mvn package -DskipTests
    for /f "delims=" %%i in ('dir /b /s /a-d target\smart-job-finder-*.jar 2^>nul') do set "JAR_FILE=%%i"
)

if not defined JAR_FILE (
    echo [ERROR] Application JAR file not found. Build failed. Is Maven installed and on PATH?
    exit /b 1
)

echo Using JAR: %JAR_FILE%
echo Starting Smart Job Finder in background...

echo Waiting for the application to be ready...
:: Application logs go to logs\application.log through logback; this captures JVM output only
:: Asks 127.0.0.1 directly: the app listens only there, and Windows spends 2 seconds trying localhost on IPv6 first
powershell -NoProfile -Command "$app = Start-Process -PassThru -FilePath $env:JAVA_EXE -ArgumentList ('-Djavax.net.ssl.trustStoreType=Windows-ROOT -jar ' + [char]34 + $env:JAR_FILE + [char]34) -WindowStyle Hidden -RedirectStandardOutput 'logs\startup.log' -RedirectStandardError 'logs\startup-error.log'; for ($i = 0; $i -lt 60; $i++) { try { Invoke-WebRequest -UseBasicParsing -TimeoutSec 5 ('http://127.0.0.1:' + $env:APP_PORT + '/api/health') | Out-Null; exit 0 } catch { if ($app.HasExited) { exit 2 }; Start-Sleep -Seconds 2 } }; exit 1"
if %ERRORLEVEL%==2 (
    echo [ERROR] Smart Job Finder stopped while starting. The reason is in logs\startup.log.
    exit /b 1
)
if not %ERRORLEVEL%==0 (
    echo [ERROR] Smart Job Finder did not become ready. Check logs\startup.log and logs\startup-error.log.
    exit /b 1
)

echo [SUCCESS] Smart Job Finder is running.
echo Dashboard available at: http://localhost:%APP_PORT%/dashboard
echo Health check available at: http://localhost:%APP_PORT%/api/health
echo Logs written to: logs\application.log
echo ===================================================
exit /b 0
