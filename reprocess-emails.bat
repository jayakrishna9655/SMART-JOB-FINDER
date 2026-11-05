@echo off
:: Repairs jobs stored by the old LinkedIn email parser. Dry run unless -Apply -Confirm I-HAVE-A-BACKUP is given.
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0reprocess-emails.ps1" %*
exit /b %ERRORLEVEL%
