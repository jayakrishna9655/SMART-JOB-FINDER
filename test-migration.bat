@echo off
:: Tests the database migrations on a throwaway copy of your MySQL database. Your real database is not changed.
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0test-migration.ps1"
exit /b %ERRORLEVEL%
