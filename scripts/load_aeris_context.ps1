# ==============================================================================
# scripts/load_aeris_context.ps1
# Session Start Helper: Reconstructs Aeris project state from repository ground truth
# ==============================================================================

[CmdletBinding()]
param()

$ErrorActionPreference = "Stop"
[Console]::OutputEncoding = [System.Text.Encoding]::UTF8

Write-Host "======================================================================" -ForegroundColor Cyan
Write-Host " [AERIS PROJECT CONTINUITY] Reconstructing State from Repository Ground Truth " -ForegroundColor Cyan
Write-Host "======================================================================" -ForegroundColor Cyan

$RepoRoot = Resolve-Path "$PSScriptRoot\.."
$DocsAgent = Join-Path $RepoRoot "docs\agent"

$HistoryPath      = Join-Path $DocsAgent "PROJECT_HISTORY_SUMMARY.md"
$MetricsPath      = Join-Path $DocsAgent "METRIC_AUTHORITIES.md"
$ContractsPath    = Join-Path $DocsAgent "ARCHITECTURE_CONTRACTS.md"
$CurrentStatePath = Join-Path $DocsAgent "CURRENT_STATE.md"
$DecisionsPath    = Join-Path $DocsAgent "DECISIONS.md"
$NextTaskPath     = Join-Path $DocsAgent "NEXT_TASK.md"

# 1. Verify existence of all six continuity documents
$AllDocs = @($HistoryPath, $MetricsPath, $ContractsPath, $CurrentStatePath, $DecisionsPath, $NextTaskPath)
$MissingDocs = @()
foreach ($doc in $AllDocs) {
    if (-not (Test-Path $doc)) {
        $MissingDocs += $doc
    }
}

if ($MissingDocs.Count -gt 0) {
    Write-Host "[ERROR] Missing critical continuity documents:" -ForegroundColor Red
    $MissingDocs | ForEach-Object { Write-Host " - $_" -ForegroundColor Red }
    exit 1
}

Write-Host "`n[1/5] Verified 6 Continuity Documents in docs/agent/:" -ForegroundColor Green
$AllDocs | ForEach-Object { Write-Host " - $(Split-Path $_ -Leaf)" -ForegroundColor Gray }

# 2. Inspect Git Status
Write-Host "`n[2/5] Git Working Tree Status:" -ForegroundColor Yellow
$gitStatus = git status -s
if ([string]::IsNullOrWhiteSpace($gitStatus)) {
    Write-Host " Clean working directory (no uncommitted changes)." -ForegroundColor Gray
} else {
    $statusLines = $gitStatus -split "`r?`n"
    $count = $statusLines.Count
    Write-Host " $count modified/untracked files detected. Top 10 entries:" -ForegroundColor Gray
    $statusLines | Select-Object -First 10 | ForEach-Object { Write-Host "   $_" -ForegroundColor DarkGray }
}

# 3. Inspect Latest 5 Commits
Write-Host "`n[3/5] Latest 5 Commits:" -ForegroundColor Yellow
$gitCommits = git log -n 5 --oneline
$gitCommits | ForEach-Object { Write-Host "   $_" -ForegroundColor DarkGray }

# 4. Locate Latest Authoritative Report
Write-Host "`n[4/5] Latest Authoritative Report:" -ForegroundColor Yellow
$latestReport = Get-ChildItem -Path (Join-Path $RepoRoot "reports") -Recurse -Filter "*.md" -ErrorAction SilentlyContinue |
    Sort-Object LastWriteTime -Descending |
    Select-Object -First 1

if ($latestReport) {
    $relReport = $latestReport.FullName.Substring($RepoRoot.Path.Length + 1)
    Write-Host "   Path: $relReport (Modified: $($latestReport.LastWriteTime))" -ForegroundColor Gray
} else {
    Write-Host "   No reports found." -ForegroundColor DarkGray
}

# 5. Extract and Display Key Continuity Summaries
Write-Host "`n[5/5] Synthesized State Summary:" -ForegroundColor Green

$currentStateLines = Get-Content $CurrentStatePath

# Extract Section 1 (Phase & Status)
Write-Host "`n--- CURRENT PHASE & ACTIVE MILESTONE ---" -ForegroundColor Cyan
$inSection1 = $false
foreach ($line in $currentStateLines) {
    if ($line -match "^## 1\.") { $inSection1 = $true; continue }
    if ($line -match "^## 2\.") { $inSection1 = $false; break }
    if ($inSection1 -and (-not [string]::IsNullOrWhiteSpace($line))) {
        Write-Host " $line" -ForegroundColor White
    }
}

# Extract Frozen Invariants
Write-Host "`n--- FROZEN INVARIANTS & SYSTEM BOUNDARIES ---" -ForegroundColor Cyan
Write-Host " - Zero-network platform boundary (INTERNET permission strictly absent)" -ForegroundColor White
Write-Host " - Kotlin/JVM production runtime is sole ranking authority (Python is research-only)" -ForegroundColor White
Write-Host " - EDITOR_LAYOUT_MODE > LANGUAGE_BINDING > USER_LAYOUT_PREFERENCE (Phone/Number locked)" -ForegroundColor White
Write-Host " - Single unified AerisKeyboardSurface Canvas (no Compose key buttons; zero allocations)" -ForegroundColor White
Write-Host " - visualBounds != touchBounds (seamless touch tiling with zero dead zones)" -ForegroundColor White
Write-Host " - DOWN-based touch ownership (release drift <16dp locked to DOWN key; Centroid eliminated)" -ForegroundColor White
Write-Host " - Session-only in-memory personal vocabulary (zero disk persistence; resets on restart)" -ForegroundColor White
Write-Host " - Primary physical default geometry baseline: Google Gboard on Nothing Phone 3 (A024)" -ForegroundColor White

# Extract Section 2 (Open Blockers)
Write-Host "`n--- OPEN BLOCKERS & ACTIVE GATES ---" -ForegroundColor Cyan
$inSection2 = $false
foreach ($line in $currentStateLines) {
    if ($line -match "^## 2\.") { $inSection2 = $true; continue }
    if ($line -match "^## 3\.") { $inSection2 = $false; break }
    if ($inSection2 -and (-not [string]::IsNullOrWhiteSpace($line))) {
        Write-Host " $line" -ForegroundColor Yellow
    }
}

# Load Next Task
Write-Host "`n--- NEXT TASK (from docs/agent/NEXT_TASK.md) ---" -ForegroundColor Cyan
Get-Content $NextTaskPath | Select-Object -First 30 | ForEach-Object {
    Write-Host " $_" -ForegroundColor White
}

Write-Host "`n======================================================================" -ForegroundColor Green
Write-Host " STATE_RECOVERY_COMPLETE" -ForegroundColor Green
Write-Host "======================================================================" -ForegroundColor Green
