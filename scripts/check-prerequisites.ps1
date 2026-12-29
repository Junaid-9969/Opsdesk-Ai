<#
.SYNOPSIS
    Checks that your machine is ready to build and run OpsDesk AI.

.DESCRIPTION
    Read-only. It runs "<tool> --version", opens a few local ports for a moment to see whether they are free, and
    reads (but never prints) values from the .env file. It installs and changes nothing. Every problem it reports
    comes with the command that fixes it.

    Works in Windows PowerShell 5.1 and in PowerShell 7.

.EXAMPLE
    powershell -ExecutionPolicy Bypass -File .\scripts\check-prerequisites.ps1

.EXAMPLE
    pwsh -File ./scripts/check-prerequisites.ps1
#>
[CmdletBinding()]
param()

$script:Problems = 0
$script:Warnings = 0

function Write-Result {
    param([string]$Level, [string]$Message)
    $color = 'Gray'
    if ($Level -eq 'OK') { $color = 'Green' }
    elseif ($Level -eq 'WARN') { $color = 'Yellow'; $script:Warnings++ }
    elseif ($Level -eq 'FAIL') { $color = 'Red'; $script:Problems++ }
    Write-Host ('[{0,-4}] {1}' -f $Level, $Message) -ForegroundColor $color
}

function Write-Heading {
    param([string]$Text)
    Write-Host ''
    Write-Host $Text -ForegroundColor Cyan
}

# Runs a tool and returns everything it printed (stdout and stderr, as plain lines) or $null when it is not installed.
function Invoke-Tool {
    param([string]$Name, [string[]]$Arguments)
    $command = Get-Command $Name -ErrorAction SilentlyContinue | Select-Object -First 1
    if ($null -eq $command) { return $null }
    try {
        $lines = & $command.Source @Arguments 2>&1 | ForEach-Object { "$_" }
        return ($lines -join "`n")
    }
    catch {
        return $null
    }
}

function Test-PortFree {
    param([int]$Port)
    $listener = $null
    try {
        $listener = New-Object System.Net.Sockets.TcpListener([System.Net.IPAddress]::Loopback, $Port)
        $listener.Start()
        return $true
    }
    catch {
        return $false
    }
    finally {
        if ($null -ne $listener) { $listener.Stop() }
    }
}

# The execution policy that applies to a normal PowerShell window (the "Process" scope is ignored on purpose: it is
# what "-ExecutionPolicy Bypass" sets for this script only, and it would hide the problem you will meet later).
function Get-NormalExecutionPolicy {
    $onWindows = ($PSVersionTable.PSEdition -eq 'Desktop') -or ($IsWindows -eq $true)
    if (-not $onWindows) { return 'Unrestricted' }
    foreach ($entry in (Get-ExecutionPolicy -List)) {
        if ("$($entry.Scope)" -eq 'Process') { continue }
        if ("$($entry.ExecutionPolicy)" -ne 'Undefined') { return "$($entry.ExecutionPolicy)" }
    }
    return 'Restricted'
}

$root = Split-Path -Parent $PSScriptRoot
$jdkCommand = 'winget install --id EclipseAdoptium.Temurin.21.JDK -e'
$nodeCommand = 'winget install --id OpenJS.NodeJS.22 -e'
$dockerCommand = 'winget install --id Docker.DockerDesktop -e'
$gitCommand = 'winget install --id Git.Git -e'
$reopen = 'Then close this window and open a NEW PowerShell window, so that the new PATH is picked up.'

Write-Host 'OpsDesk AI - prerequisite check' -ForegroundColor White
Write-Host ('Project folder: ' + $root)

# ---------------------------------------------------------------------------------------------------------------
Write-Heading 'Project folder'
$wrapper = Join-Path (Join-Path $root 'backend') 'mvnw.cmd'
if (Test-Path -LiteralPath $wrapper) {
    Write-Result 'OK' 'backend\mvnw.cmd found (the Maven wrapper; you do not need to install Maven).'
}
else {
    Write-Result 'FAIL' 'backend\mvnw.cmd is missing. Run this script from an unzipped OpsDesk-AI folder: it lives in scripts\.'
}
if ($root -match 'OneDrive') {
    Write-Result 'WARN' 'The project is inside OneDrive. node_modules and target\ contain tens of thousands of files that OneDrive will try to sync. Move the folder to something like C:\dev\OpsDesk-AI.'
}
if ($root.Length -gt 70) {
    Write-Result 'WARN' ('The folder path is long (' + $root.Length + ' characters). Windows limits paths to 260 characters and node_modules is deeply nested. Move the project closer to the drive root, e.g. C:\dev\OpsDesk-AI.')
}

# ---------------------------------------------------------------------------------------------------------------
Write-Heading 'Backend: Java 21'
$javaText = Invoke-Tool 'java' @('-version')
if ($null -eq $javaText) {
    Write-Result 'FAIL' ('Java was not found. Install a JDK 21:  ' + $jdkCommand)
    Write-Host ('       ' + $reopen)
}
elseif ($javaText -match 'version "(\d+)(?:\.(\d+))?') {
    $javaMajor = [int]$Matches[1]
    if ($javaMajor -ge 21) {
        Write-Result 'OK' ('Java ' + $javaMajor + ' found.')
    }
    else {
        Write-Result 'FAIL' ('Java ' + $javaMajor + ' found, but OpsDesk AI needs 21 or newer. Install a JDK 21:  ' + $jdkCommand)
        Write-Host '       If you keep several JDKs, make sure JAVA_HOME and PATH point to the 21 one.'
    }
    $javacText = Invoke-Tool 'javac' @('-version')
    if ($null -eq $javacText) {
        Write-Result 'FAIL' 'java is installed but javac is not: this looks like a JRE. Maven needs a full JDK (javac). Install a JDK 21.'
    }
}
else {
    Write-Result 'WARN' 'java ran, but its version could not be read. Check it yourself with:  java -version'
}

# ---------------------------------------------------------------------------------------------------------------
Write-Heading 'Frontend: Node.js and npm'
$nodeText = Invoke-Tool 'node' @('--version')
if ($null -eq $nodeText) {
    Write-Result 'FAIL' ('Node.js was not found. Install Node.js 22 LTS:  ' + $nodeCommand)
    Write-Host ('       ' + $reopen)
}
elseif ($nodeText -match 'v?(\d+)\.(\d+)\.(\d+)') {
    $nodeMajor = [int]$Matches[1]
    $nodeVersion = New-Object System.Version ([int]$Matches[1]), ([int]$Matches[2]), ([int]$Matches[3])
    $nodeOk = $false
    if ($nodeMajor -eq 22) { $nodeOk = ($nodeVersion -ge (New-Object System.Version 22, 22, 3)) }
    elseif ($nodeMajor -eq 24) { $nodeOk = ($nodeVersion -ge (New-Object System.Version 24, 15, 0)) }
    elseif ($nodeMajor -ge 26) { $nodeOk = $true }
    if ($nodeOk) {
        Write-Result 'OK' ('Node.js ' + $nodeVersion + ' found.')
        if ($nodeMajor -ne 22) {
            Write-Result 'INFO' 'Angular 22 accepts this version, but Node.js 22 LTS is what the project was built with.'
        }
    }
    else {
        Write-Result 'FAIL' ('Node.js ' + $nodeVersion + ' is not supported by Angular 22 (needs 22.22.3 or newer, 24.15+ or 26+). Install Node.js 22 LTS:  ' + $nodeCommand)
    }
}
else {
    Write-Result 'WARN' 'node ran, but its version could not be read. Check it yourself with:  node --version'
}

$npmText = Invoke-Tool 'npm.cmd' @('--version')
if ($null -eq $npmText) { $npmText = Invoke-Tool 'npm' @('--version') }
if ($null -eq $npmText) {
    Write-Result 'FAIL' 'npm was not found. It is installed together with Node.js.'
}
elseif ($npmText -match '(\d+)\.(\d+)\.(\d+)') {
    if ([int]$Matches[1] -ge 10) { Write-Result 'OK' ('npm ' + $Matches[0] + ' found.') }
    else { Write-Result 'WARN' ('npm ' + $Matches[0] + ' found; npm 10 or newer is recommended (it comes with Node.js 22).') }
}
else {
    Write-Result 'WARN' 'npm ran, but its version could not be read.'
}

$policy = Get-NormalExecutionPolicy
if ($policy -eq 'Restricted' -or $policy -eq 'AllSigned') {
    Write-Result 'WARN' ('PowerShell execution policy is ' + $policy + ': a normal window will refuse to run npm ("npm.ps1 cannot be loaded because running scripts is disabled"). Fix once, for your user only:')
    Write-Host '       Set-ExecutionPolicy -Scope CurrentUser -ExecutionPolicy RemoteSigned'
}
else {
    Write-Result 'OK' ('PowerShell execution policy (' + $policy + ') lets npm run.')
}

# ---------------------------------------------------------------------------------------------------------------
Write-Heading 'Database: Docker Desktop (recommended) or a native PostgreSQL 16'
$dockerText = Invoke-Tool 'docker' @('--version')
$dockerReady = $false
if ($null -eq $dockerText) {
    Write-Result 'WARN' ('Docker was not found. It is the easiest way to get the database, and it is needed for the full-stack run and the backend integration tests:  ' + $dockerCommand)
    Write-Host '       Without Docker, install PostgreSQL 16 yourself instead (docs/development.md, "Database").'
}
else {
    Write-Result 'OK' ($dockerText.Trim() + ' found.')
    $null = Invoke-Tool 'docker' @('info', '--format', '{{.ServerVersion}}')
    if ($LASTEXITCODE -eq 0) {
        $dockerReady = $true
        Write-Result 'OK' 'The Docker engine is running.'
        $null = Invoke-Tool 'docker' @('compose', 'version')
        if ($LASTEXITCODE -ne 0) {
            Write-Result 'FAIL' '"docker compose" (the Compose v2 plugin) is missing. Update Docker Desktop.'
        }
    }
    else {
        Write-Result 'WARN' 'Docker is installed but its engine is not running. Start Docker Desktop and wait until it says "Engine running".'
    }
}
$psqlText = Invoke-Tool 'psql' @('--version')
if ($null -ne $psqlText) {
    Write-Result 'INFO' ($psqlText.Trim() + ' found (only needed when you do not use Docker for the database).')
}

# ---------------------------------------------------------------------------------------------------------------
Write-Heading 'Tools you will want'
$gitText = Invoke-Tool 'git' @('--version')
if ($null -eq $gitText) {
    Write-Result 'WARN' ('Git was not found (you need it to keep your changes under version control and for GitHub):  ' + $gitCommand)
}
else {
    Write-Result 'OK' ($gitText.Trim() + ' found.')
}
if ($null -ne (Get-Command 'code' -ErrorAction SilentlyContinue)) {
    Write-Result 'OK' 'Visual Studio Code found (the "code" command works).'
}
else {
    Write-Result 'INFO' 'The "code" command was not found. Visual Studio Code is optional but recommended: winget install --id Microsoft.VisualStudioCode -e'
}

# ---------------------------------------------------------------------------------------------------------------
Write-Heading 'Local ports'
if (Test-PortFree 8080) { Write-Result 'OK' 'Port 8080 is free (backend, or the web UI of the Docker stack).' }
else { Write-Result 'WARN' 'Port 8080 is in use. Stop whatever uses it, or the backend cannot start. Find it with:  Get-NetTCPConnection -LocalPort 8080 | Select-Object OwningProcess' }
if (Test-PortFree 4200) { Write-Result 'OK' 'Port 4200 is free (the Angular development server).' }
else { Write-Result 'WARN' 'Port 4200 is in use. Is "npm start" already running in another window?' }
if (Test-PortFree 5432) { Write-Result 'OK' 'Port 5432 is free (PostgreSQL).' }
else { Write-Result 'INFO' 'Port 5432 is in use: a PostgreSQL (or the Docker database of this project) is probably already running. If it is not yours, change OPSDESK_DB_PORT in .env.' }

# ---------------------------------------------------------------------------------------------------------------
Write-Heading 'Configuration file (.env)'
$envFile = Join-Path $root '.env'
if (-not (Test-Path -LiteralPath $envFile)) {
    Write-Result 'WARN' '.env does not exist yet. Create it, then fill in the blank values:  Copy-Item .env.example .env'
}
else {
    $values = @{}
    foreach ($line in (Get-Content -LiteralPath $envFile)) {
        if ($line -match '^([A-Za-z_][A-Za-z0-9_]*)=(.*)$') { $values[$Matches[1]] = $Matches[2] }
    }
    $badChars = '[\$"''\\#\s]'

    $dbPassword = $values['OPSDESK_DB_PASSWORD']
    if ([string]::IsNullOrEmpty($dbPassword)) {
        Write-Result 'FAIL' '.env: OPSDESK_DB_PASSWORD is empty. Choose a password for the local database (letters and digits are safest).'
    }
    elseif ($dbPassword -match $badChars) {
        Write-Result 'FAIL' '.env: OPSDESK_DB_PASSWORD contains a character that Docker Compose or Spring Boot would misread (a dollar sign, quote, backslash, # or a space). Use letters and digits.'
    }
    else {
        Write-Result 'OK' '.env: OPSDESK_DB_PASSWORD is set.'
    }

    $seed = $values['OPSDESK_SEED_PASSWORD']
    if ([string]::IsNullOrEmpty($seed)) {
        Write-Result 'INFO' '.env: OPSDESK_SEED_PASSWORD is empty, so the demo accounts will NOT be created. Set it to get admin@demo.example, emma@demo.example and the others.'
    }
    elseif ($seed -match $badChars) {
        Write-Result 'FAIL' '.env: OPSDESK_SEED_PASSWORD contains a character that Docker Compose or Spring Boot would misread (a dollar sign, quote, backslash, # or a space).'
    }
    elseif ($seed.Length -lt 10 -or $seed -notmatch '[A-Za-z]' -or $seed -notmatch '[0-9]') {
        Write-Result 'FAIL' '.env: OPSDESK_SEED_PASSWORD must have at least 10 characters, a letter and a digit, otherwise the demo data is skipped.'
    }
    elseif ($seed -match '(?i)admin') {
        Write-Result 'FAIL' '.env: OPSDESK_SEED_PASSWORD must not contain the word "admin" (it is the name of the demo administrator account, which the password rules forbid).'
    }
    else {
        Write-Result 'OK' '.env: OPSDESK_SEED_PASSWORD is set and meets the password rules.'
    }
}

# ---------------------------------------------------------------------------------------------------------------
Write-Host ''
if ($script:Problems -gt 0) {
    Write-Host ('{0} problem(s) to fix before you start, {1} warning(s).' -f $script:Problems, $script:Warnings) -ForegroundColor Red
    Write-Host 'Fix the [FAIL] lines, open a NEW PowerShell window and run this script again.'
    exit 1
}
if ($script:Warnings -gt 0) {
    Write-Host ('No blocking problems. {0} warning(s) above are worth a look.' -f $script:Warnings) -ForegroundColor Yellow
}
else {
    Write-Host 'Everything needed is in place.' -ForegroundColor Green
}
Write-Host 'Next: docs/development.md (run the database, the backend and the frontend).'
exit 0
