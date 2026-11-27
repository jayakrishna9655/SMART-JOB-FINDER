# Checks the database migrations on real MySQL without touching your real database:
# copies it into a throwaway database, starts the new jar against the copy with scans switched off,
# checks the migration results and row counts, then deletes the copy.

param(
    [string]$JarPath = ''
)

$ErrorActionPreference = 'Stop'
Set-Location -LiteralPath $PSScriptRoot

$testDb = 'smart_job_finder_migration_test'
$port = 18080

# Settings from .env, the same file the app reads
$settings = @{}
if (Test-Path -LiteralPath '.env') {
    foreach ($line in Get-Content -LiteralPath '.env') {
        if ($line -match '^\s*([A-Z_]+)\s*=(.*)$') { $settings[$Matches[1]] = $Matches[2].Trim() }
    }
}
$user = if ($settings['DB_USERNAME']) { $settings['DB_USERNAME'] } else { 'root' }
$password = if ($settings.ContainsKey('DB_PASSWORD')) { $settings['DB_PASSWORD'] } else { 'root' }
$dbUrl = if ($settings['DB_URL']) { $settings['DB_URL'] } else { 'jdbc:mysql://localhost:3306/smart_job_finder' }
if ($dbUrl -notmatch '^jdbc:mysql://([^:/]+)(?::(\d+))?/([^?]+)') { throw "Cannot read DB_URL: $dbUrl" }
$dbHost = $Matches[1]
$dbPort = if ($Matches[2]) { $Matches[2] } else { '3306' }
$sourceDb = $Matches[3]
if ($sourceDb -eq $testDb) { throw "DB_URL already points at the test database $testDb." }

$bin = Get-ChildItem 'C:\Program Files\MySQL' -Directory -Filter 'MySQL Server*' -ErrorAction SilentlyContinue |
    Sort-Object Name -Descending | ForEach-Object { Join-Path $_.FullName 'bin' } |
    Where-Object { Test-Path (Join-Path $_ 'mysqldump.exe') } | Select-Object -First 1
if (-not $bin) { throw 'mysql.exe and mysqldump.exe were not found under C:\Program Files\MySQL.' }

$jar = if ($JarPath) {
    Get-Item -LiteralPath $JarPath -ErrorAction SilentlyContinue
} else {
    Get-ChildItem -LiteralPath 'target' -Filter 'smart-job-finder-*.jar' -ErrorAction SilentlyContinue |
        Where-Object { $_.Name -notlike '*-candidate.jar' -and $_.Name -notlike '*.original' } |
        Select-Object -First 1
}
if (-not $jar) { throw 'Candidate or smart-job-finder JAR was not found.' }
$java = if ($env:JAVA_HOME -and (Test-Path "$env:JAVA_HOME\bin\java.exe")) { "$env:JAVA_HOME\bin\java.exe" } else { 'java.exe' }

# The password goes in a temporary option file, never on the command line
$cnf = Join-Path $env:TEMP ('sjf-' + [guid]::NewGuid().ToString('N') + '.cnf')
$dump = Join-Path $env:TEMP ('sjf-' + [guid]::NewGuid().ToString('N') + '.sql')
$escaped = $password.Replace('\', '\\').Replace('"', '\"')
[IO.File]::WriteAllText($cnf, "[client]`r`nuser=$user`r`npassword=`"$escaped`"`r`nhost=$dbHost`r`nport=$dbPort`r`n")

function Invoke-Sql([string]$query, [string]$database) {
    $sqlArgs = @("--defaults-extra-file=$cnf", '-N', '-B', '-e', $query)
    if ($database) { $sqlArgs += $database }
    $out = & "$bin\mysql.exe" @sqlArgs
    if ($LASTEXITCODE -ne 0) { throw "MySQL query failed: $query" }
    return $out
}

$app = $null
$passed = $false
try {
    Write-Host "Copying $sourceDb into the throwaway database $testDb ..."
    Invoke-Sql "DROP DATABASE IF EXISTS $testDb; CREATE DATABASE $testDb;" $null | Out-Null
    & "$bin\mysqldump.exe" "--defaults-extra-file=$cnf" '--single-transaction' '--no-tablespaces' "--result-file=$dump" $sourceDb
    if ($LASTEXITCODE -ne 0) { throw 'mysqldump failed.' }
    Invoke-Sql ("source " + $dump.Replace('\', '/')) $testDb | Out-Null

    $jobsBefore = [int](Invoke-Sql 'SELECT COUNT(*) FROM job_postings' $testDb)
    $emailsBefore = [int](Invoke-Sql 'SELECT COUNT(*) FROM processed_emails' $testDb)
    $versionsBefore = (Invoke-Sql 'SELECT version FROM flyway_schema_history WHERE success = 1 ORDER BY installed_rank' $testDb) -join ', '
    Write-Host "Before: $jobsBefore jobs, $emailsBefore processed emails, migrations $versionsBefore"
    $hadV6 = (Invoke-Sql 'SELECT version FROM flyway_schema_history WHERE success = 1' $testDb) -contains '6'
    $urlColumns = "SELECT CONCAT(column_name, ' ', column_type, IF(is_nullable = 'YES', ' NULL', ' NOT NULL')) FROM information_schema.columns WHERE table_schema = '$testDb' AND table_name = 'job_postings' AND column_name IN ('original_url', 'normalized_url', 'description_source_url', 'normalized_url_hash') ORDER BY column_name"
    $indexes = "SELECT CONCAT(index_name, ' (', GROUP_CONCAT(column_name ORDER BY seq_in_index), ')', IF(non_unique = 0, ' UNIQUE', '')) FROM information_schema.statistics WHERE table_schema = '$testDb' AND table_name = 'job_postings' GROUP BY index_name, non_unique ORDER BY index_name"
    # A fingerprint of every job's URLs and description, to prove the migration changes none of them
    $fingerprint = "SELECT CONCAT(COUNT(*), '/', IFNULL(BIT_XOR(CRC32(CONCAT_WS('|', id, original_url, normalized_url, IFNULL(job_description, '')))), 0)) FROM job_postings"
    Write-Host 'URL columns before:'
    Invoke-Sql $urlColumns $testDb | ForEach-Object { Write-Host "  $_" }
    Write-Host 'Indexes on job_postings before:'
    Invoke-Sql $indexes $testDb | ForEach-Object { Write-Host "  $_" }
    $fingerprintBefore = Invoke-Sql $fingerprint $testDb

    Write-Host 'Starting the new jar against the copy (scans off) ...'
    if (-not (Test-Path 'logs')) { New-Item -ItemType Directory 'logs' | Out-Null }
    $url = "jdbc:mysql://${dbHost}:$dbPort/${testDb}?useSSL=false&serverTimezone=Asia/Kolkata&allowPublicKeyRetrieval=true"
    $javaArgs = @('-Djavax.net.ssl.trustStoreType=Windows-ROOT', '-jar', $jar.FullName,
        "--spring.datasource.url=$url", "--server.port=$port",
        '--jobfinder.schedule.enabled=false', '--jobfinder.schedule.catch-up-hours=0',
        '--logging.file.name=logs/migration-test.log') | ForEach-Object { '"' + $_ + '"' }
    $app = Start-Process -FilePath $java -ArgumentList $javaArgs -PassThru -WindowStyle Hidden `
        -RedirectStandardOutput 'logs\migration-test-out.log' -RedirectStandardError 'logs\migration-test-err.log'

    $ready = $false
    for ($i = 0; $i -lt 60 -and -not $app.HasExited; $i++) {
        try { Invoke-WebRequest -UseBasicParsing -TimeoutSec 5 "http://127.0.0.1:$port/api/health" | Out-Null; $ready = $true; break }
        catch { Start-Sleep -Seconds 2 }
    }

    $history = Invoke-Sql 'SELECT CONCAT(version, '' '', description, '' success='', success) FROM flyway_schema_history ORDER BY installed_rank' $testDb
    $failed = [int](Invoke-Sql 'SELECT COUNT(*) FROM flyway_schema_history WHERE success = 0' $testDb)
    $jobsAfter = [int](Invoke-Sql 'SELECT COUNT(*) FROM job_postings' $testDb)
    $emailsAfter = [int](Invoke-Sql 'SELECT COUNT(*) FROM processed_emails' $testDb)
    $hasLatest = [int](Invoke-Sql "SELECT COUNT(*) FROM flyway_schema_history WHERE version = '10' AND success = 1" $testDb)
    $heartbeatCol = [int](Invoke-Sql "SELECT COUNT(*) FROM information_schema.columns WHERE table_schema = '$testDb' AND table_name = 'scan_runs' AND column_name = 'last_heartbeat_at'" $testDb)
    $inProgressScans = [int](Invoke-Sql "SELECT COUNT(*) FROM scan_runs WHERE status = 'IN_PROGRESS'" $testDb)
    $scan16Count = [int](Invoke-Sql "SELECT COUNT(*) FROM scan_runs WHERE id = 16" $testDb)
    $scan16Ok = if ($scan16Count -eq 1) { [int](Invoke-Sql "SELECT COUNT(*) FROM scan_runs WHERE id = 16 AND status = 'INTERRUPTED' AND completed_at IS NOT NULL" $testDb) } else { 1 }
    $healthJson = $null
    try { $healthJson = Invoke-RestMethod -TimeoutSec 5 "http://127.0.0.1:$port/api/health" } catch {}
    $healthOk = ($null -ne $healthJson -and $healthJson.status -eq 'UP' -and [int]$healthJson.inProgressScansInDb -eq 0)
    # Only when V6 runs in this test: every email record from before V6 must become PROCESSED
    $emailsNotProcessed = if ($hadV6) { 0 } else { [int](Invoke-Sql "SELECT COUNT(*) FROM processed_emails WHERE status <> 'PROCESSED'" $testDb) }
    $fingerprintAfter = Invoke-Sql $fingerprint $testDb
    $badHashes = [int](Invoke-Sql 'SELECT COUNT(*) FROM job_postings WHERE normalized_url_hash IS NULL OR normalized_url_hash <> SHA2(normalized_url, 256)' $testDb)

    # MySQL behaviour checks, only in the throwaway copy: store URLs of growing length and read them back
    $longUrlFailures = 0
    foreach ($length in 255, 512, 2048, 8000) {
        $title = "migration-test-$length"
        $value = "CONCAT('https://example.com/jobs/', REPEAT('x', $length - 25))"
        Invoke-Sql "INSERT INTO job_postings (title, company, original_url, normalized_url, normalized_url_hash, source, description_source_url) VALUES ('$title', 'Migration Test', $value, $value, SHA2($value, 256), 'MANUAL', $value)" $testDb | Out-Null
        $stored = [int](Invoke-Sql "SELECT COUNT(*) FROM job_postings WHERE title = '$title' AND CHAR_LENGTH(original_url) = $length AND CHAR_LENGTH(normalized_url) = $length AND CHAR_LENGTH(description_source_url) = $length" $testDb)
        Write-Host ("  URL of $length characters: " + $(if ($stored -eq 1) { 'stored complete' } else { 'FAILED' }))
        if ($stored -ne 1) { $longUrlFailures++ }
    }
    $hashIndexUsed = ((Invoke-Sql "EXPLAIN SELECT id FROM job_postings WHERE normalized_url_hash = SHA2('https://example.com/a', 256)" $testDb) -join ' ') -match 'idx_job_postings_normalized_url_hash'

    Write-Host ''
    Write-Host 'Migration history:'
    $history | ForEach-Object { Write-Host "  $_" }
    Write-Host 'Description status after:'
    Invoke-Sql 'SELECT CONCAT(description_status, '': '', COUNT(*)) FROM job_postings GROUP BY description_status' $testDb | ForEach-Object { Write-Host "  $_" }
    Write-Host 'Posting date source after:'
    Invoke-Sql 'SELECT CONCAT(IFNULL(posted_at_source, ''none''), '': '', COUNT(*)) FROM job_postings GROUP BY posted_at_source' $testDb | ForEach-Object { Write-Host "  $_" }
    Write-Host 'URL columns after:'
    Invoke-Sql $urlColumns $testDb | ForEach-Object { Write-Host "  $_" }
    Write-Host 'Indexes on job_postings after:'
    Invoke-Sql $indexes $testDb | ForEach-Object { Write-Host "  $_" }
    Write-Host "After: $jobsAfter jobs, $emailsAfter processed emails, IN_PROGRESS scans: $inProgressScans, Scan 16 ok: $($scan16Ok -eq 1)"
    Write-Host "Job URL and description fingerprint: before $fingerprintBefore, after $fingerprintAfter"
    Write-Host "Jobs with a missing or wrong URL hash: $badHashes; hash index used for look-ups: $hashIndexUsed"
    Write-Host ''

    # Every email record that existed before V6 was written after its jobs were saved, so all must be PROCESSED
    $passed = $ready -and $failed -eq 0 -and $hasLatest -eq 1 -and $heartbeatCol -eq 1 -and $inProgressScans -eq 0 -and $scan16Ok -eq 1 -and $healthOk `
        -and $jobsAfter -eq $jobsBefore -and $emailsAfter -eq $emailsBefore `
        -and $emailsNotProcessed -eq 0 -and $fingerprintAfter -eq $fingerprintBefore -and $badHashes -eq 0 -and $longUrlFailures -eq 0 -and $hashIndexUsed
    if ($passed) {
        Write-Host '[PASS] All migrations (V1-V10) ran on MySQL, Scan 16 repaired cleanly, the app started, no job, URL or email record was lost or changed, and long URLs are stored complete.'
    } else {
        Write-Host "[FAIL] app ready=$ready, healthOk=$healthOk, failed migrations=$failed, V10 applied=$hasLatest, heartbeatCol=$heartbeatCol, inProgressScans=$inProgressScans, scan16Ok=$scan16Ok, jobs $jobsBefore -> $jobsAfter, emails $emailsBefore -> $emailsAfter, emails not PROCESSED=$emailsNotProcessed, fingerprint same=$($fingerprintAfter -eq $fingerprintBefore), bad hashes=$badHashes, long URL failures=$longUrlFailures, hash index used=$hashIndexUsed"
        Write-Host '       See logs\migration-test.log and logs\migration-test-out.log.'
    }
}
finally {
    if ($app -and -not $app.HasExited) { Stop-Process -Id $app.Id -Force }
    try { Invoke-Sql "DROP DATABASE IF EXISTS $testDb;" $null | Out-Null } catch { Write-Host "Could not delete $testDb; delete it yourself." }
    Remove-Item -LiteralPath $cnf, $dump -Force -ErrorAction SilentlyContinue
}
if (-not $passed) { exit 1 }
