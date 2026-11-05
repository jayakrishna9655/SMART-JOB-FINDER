@echo off
setlocal

echo ===================================================
echo Triggering Smart Job Finder Manual Scan
echo ===================================================

cd /d "%~dp0"

set "APP_PORT=%PORT%"
if "%APP_PORT%"=="" if exist ".env" for /f "usebackq tokens=1,* delims==" %%a in (".env") do if /i "%%a"=="PORT" set "APP_PORT=%%b"
if "%APP_PORT%"=="" set "APP_PORT=8080"

powershell -NoProfile -Command ^
    "try { " ^
    "    $resp = Invoke-RestMethod -Uri ('http://127.0.0.1:' + $env:APP_PORT + '/api/scan/run') -Method Post -TimeoutSec 900; " ^
    "    if ($resp.success) { Write-Host '[SUCCESS]' $resp.message } else { Write-Host '[ERROR]' $resp.message }; " ^
    "    Write-Host 'Gmail IDs listed:' $resp.gmailIdsDiscovered '/ skipped (already done):' $resp.gmailMessagesSkipped; " ^
    "    Write-Host 'Gmail emails fetched:' $resp.gmailMessagesFetched '/ processed:' $resp.gmailMessagesProcessed '/ still to do:' $resp.gmailMessagesPending; " ^
    "    Write-Host 'Non-job alert emails ignored:' $resp.emailsIgnoredNonJob; " ^
    "    Write-Host 'Jobs with company read:' $resp.jobsWithCompany '/ Unknown Company:' $resp.jobsUnknownCompany '/ titles separated:' $resp.jobsTitleSeparated '/ locations read:' $resp.jobsWithLocation; " ^
    "    Write-Host 'Gmail full requests:' $resp.gmailFullRequests '(about' $resp.gmailQuotaUnits 'quota units) / rate limit errors:' $resp.gmailRateLimitErrors; " ^
    "    Write-Host 'Jobs discovered in this scan:' $resp.jobsDiscoveredThisScan; " ^
    "    Write-Host 'Total jobs stored:' $resp.totalJobsStored; " ^
    "    Write-Host 'Total jobs awaiting descriptions:' $resp.totalJobsAwaitingDescription; " ^
    "    Write-Host 'Newly pending in this scan:' $resp.jobsNewlyPending; " ^
    "    Write-Host 'Failed job saves (emails retried next scan):' $resp.failedJobSaves; " ^
    "    Write-Host 'Descriptions from Greenhouse:' $resp.enrichedGreenhouse '/ Lever:' $resp.enrichedLever '/ SmartRecruiters:' $resp.enrichedSmartRecruiters; " ^
    "    Write-Host 'Previously pending jobs recovered:' $resp.recovered; " ^
    "    Write-Host 'Qualified (>=90%%) in this scan:' $resp.qualified; " ^
    "    Write-Host 'Near Misses:' $resp.nearMiss; " ^
    "    Write-Host 'Manual Review:' $resp.manualReview; " ^
    "    Write-Host 'Rejected:' $resp.rejected; " ^
    "    Write-Host 'Duplicates skipped:' $resp.duplicatesSkipped; " ^
    "    if ($resp.warnings) { Write-Host 'Problems:' $resp.warnings }; " ^
    "    if (-not $resp.success) { exit 1 }; " ^
    "} catch { " ^
    "    Write-Host '[ERROR] Failed to trigger scan. Is Smart Job Finder running? Details:' $_.Exception.Message; " ^
    "    exit 1; " ^
    "}"
set "RESULT=%ERRORLEVEL%"

echo ===================================================
exit /b %RESULT%
