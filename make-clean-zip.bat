@echo off
setlocal

:: Creates a shareable source zip without build output, logs, personal data or secrets
cd /d "%~dp0"

if not exist "dist" mkdir "dist"
if exist "dist\smart-job-finder-source.zip" del "dist\smart-job-finder-source.zip"

tar -a -cf "dist\smart-job-finder-source.zip" --exclude=./target --exclude=./logs --exclude=./dist --exclude=./output --exclude=./data --exclude=./credentials --exclude=./.env --exclude=*.zip --exclude=app.pid .
if not %ERRORLEVEL%==0 (
    echo [ERROR] Could not create the zip.
    exit /b 1
)

echo [SUCCESS] Created dist\smart-job-finder-source.zip
exit /b 0
