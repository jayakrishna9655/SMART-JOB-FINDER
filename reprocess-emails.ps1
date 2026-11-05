# Re-reads processed LinkedIn alert emails with the corrected parser and repairs the stored jobs' title,
# company and location. The app must be running (start.bat).
#
#   Dry run (default, changes nothing):  reprocess-emails.bat
#   Apply (after a database backup):     reprocess-emails.bat -Apply -Confirm I-HAVE-A-BACKUP
#
# Each batch reads up to 100 emails at the Gmail rate limit (about 2 minutes). Every batch writes a CSV in output\.

param(
    [switch]$Apply,
    [string]$Confirm = '',
    [int]$Limit = 100
)

$ErrorActionPreference = 'Stop'
Set-Location -LiteralPath $PSScriptRoot

$port = '8080'
if (Test-Path -LiteralPath '.env') {
    foreach ($line in Get-Content -LiteralPath '.env') {
        if ($line -match '^\s*PORT\s*=\s*(\d+)\s*$') { $port = $Matches[1] }
    }
}
$base = "http://127.0.0.1:$port/api/admin"
$mode = if ($Apply) { 'apply' } else { 'dry-run' }
if ($Apply -and $Confirm -ne 'I-HAVE-A-BACKUP') {
    Write-Host '[STOP] Back up the database first, then run: reprocess-emails.bat -Apply -Confirm I-HAVE-A-BACKUP'
    exit 1
}

function Show-Quality([string]$label) {
    $q = Invoke-RestMethod -Uri "$base/extraction-quality" -TimeoutSec 60
    Write-Host "$label LinkedIn jobs: $($q.linkedInJobs); company read: $($q.jobsWithCompany), Unknown Company: $($q.jobsWithUnknownCompany); titles separated: $($q.jobsWithSeparatedTitle), merged: $($q.jobsWithMergedCardTitle); location read: $($q.jobsWithLocation)"
}

try {
    Show-Quality 'Before:'
} catch {
    Write-Host "[ERROR] Smart Job Finder is not answering on port $port. Run start.bat first."
    exit 1
}

$afterId = 0
$totals = [ordered]@{ emailsRead = 0; jobsParsed = 0; existingRecordsMatched = 0; recordsCorrected = 0; fieldsChanged = 0;
    matchStatusChanges = 0; conflicts = 0; jobsNotInDatabase = 0; failures = 0; duplicateRecordsPrevented = 0 }
$files = @()
while ($true) {
    $uri = "$base/reprocess-emails?mode=$mode&limit=$Limit&afterId=$afterId"
    if ($Apply) { $uri += "&confirm=$Confirm" }
    try {
        $resp = Invoke-RestMethod -Uri $uri -Method Post -TimeoutSec 1800
    } catch {
        Write-Host "[ERROR] Batch after email record $afterId failed: $($_.Exception.Message)"
        Write-Host "        Run again later; it continues from email record $afterId."
        break
    }
    $r = $resp.report
    foreach ($key in @($totals.Keys)) { $totals[$key] += [int]$r.$key }
    if ($r.reportFile) { $files += $r.reportFile }
    Write-Host ("Batch after record {0}: {1} emails, {2} jobs, {3} corrected, {4} conflicts, {5} failures" -f $afterId, $r.emailsRead, $r.jobsParsed, $r.recordsCorrected, $r.conflicts, $r.failures)
    if ($r.stoppedReason) {
        Write-Host "[PAUSED] $($r.stoppedReason)"
        Write-Host "         Continue later with the same command; it starts again from email record $($r.nextAfterId)."
        break
    }
    if ($r.finished) { break }
    $afterId = $r.nextAfterId
}

Write-Host ''
Write-Host ("[{0}] Totals:" -f $mode.ToUpper())
$totals.GetEnumerator() | ForEach-Object { Write-Host ("  {0}: {1}" -f $_.Key, $_.Value) }
Write-Host 'Reports (one CSV per batch):'
$files | ForEach-Object { Write-Host "  $_" }
Show-Quality 'After: '
if (-not $Apply) { Write-Host 'This was a dry run: nothing in the database was changed.' }
