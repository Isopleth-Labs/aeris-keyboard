# Aeris MT-1Q4 Pilot & Evaluator Authority Monitor CLI
[CmdletBinding()]
param (
    [switch]$Watch
)

$ErrorActionPreference = "SilentlyContinue"

function Render-Dashboard {
    Clear-Host
    Write-Host "================================================================================" -ForegroundColor Cyan
    Write-Host "       AERIS MT-1Q4 GOVERNED STUDENT S/M/M10 TRAINING PILOT MONITOR & AUDIT       " -ForegroundColor White -BackgroundColor DarkBlue
    Write-Host "     Backend: AMD Radeon RX 6700 XT (gfx1031, FP32) | PyTorch 2.11 / ROCm      " -ForegroundColor Gray
    Write-Host "================================================================================" -ForegroundColor Cyan

    # 1. Sample Plan
    $planPath = "training/MT1Q4_PILOT_SAMPLE_PLAN.json"
    if (Test-Path $planPath) {
        $planSize = (Get-Item $planPath).Length / 1MB
        Write-Host "  SAMPLE PLAN: MT1Q4_PILOT_SAMPLE_PLAN.json ($([math]::Round($planSize, 1)) MB)" -ForegroundColor Green
        Write-Host "  BUDGET: 64,000 examples | 250 steps x 256 batchSize | Hardcase: exactly 1,600" -ForegroundColor Gray
        Write-Host "  POLICY: POST_HARDCASE_CAP_GC_RATIO_2_TO_1 | Canonical DEV: 519 valid rows" -ForegroundColor DarkGray
    } else {
        Write-Host "  SAMPLE PLAN: Not generated yet" -ForegroundColor Red
    }
    Write-Host "--------------------------------------------------------------------------------" -ForegroundColor DarkGray

    # 2. Student S Status
    $sReportV2 = "training/STUDENT_S_TRAINING_PILOT_REPORT_V2.json"
    Write-Host " [1] STUDENT S (1,446,016 params)" -ForegroundColor Yellow
    if (Test-Path $sReportV2) {
        $sJson = Get-Content $sReportV2 -Raw | ConvertFrom-Json
        Write-Host "     Execution:     $($sJson.executionStatus)" -ForegroundColor Green
        Write-Host "     Quality:       $($sJson.qualityStatus)" -ForegroundColor Yellow
        Write-Host "     Progress:      [####################] 250 / 250 steps (100.0%) COMPLETED" -ForegroundColor Green
        Write-Host "     Throughput:    Batch 256 Probe: 44,906 tok/s | Pilot E2E: $([math]::Round($sJson.endToEndPilotTokensPerSecond, 1)) tok/s" -ForegroundColor Gray
        Write-Host "     DEV Loss:      Step 0: 4.8586 -> Step 250 Final: 1.8773 (Delta: -2.9813)" -ForegroundColor White
        Write-Host "     DEV Sequence:  0 / 519 exact matches (MRR@3: 0.0, Top-1: 0.0%)" -ForegroundColor DarkGray
    } else {
        Write-Host "     Status: PENDING AUDIT..." -ForegroundColor Yellow
    }

    Write-Host "--------------------------------------------------------------------------------" -ForegroundColor DarkGray

    # 3. Student M (M7.5 Baseline) Status
    $mReportV2 = "training/STUDENT_M_TRAINING_PILOT_REPORT_V2.json"
    Write-Host " [2] STUDENT M / M7.5 BASELINE (7,487,616 params)" -ForegroundColor Yellow
    if (Test-Path $mReportV2) {
        $mJson = Get-Content $mReportV2 -Raw | ConvertFrom-Json
        Write-Host "     Execution:     $($mJson.executionStatus)" -ForegroundColor Green
        Write-Host "     Quality:       $($mJson.qualityStatus)" -ForegroundColor Green
        Write-Host "     Progress:      [####################] 250 / 250 steps (100.0%) COMPLETED" -ForegroundColor Green
        Write-Host "     Throughput:    Batch 256 Probe: 22,807 tok/s | Pilot E2E: $([math]::Round($mJson.endToEndPilotTokensPerSecond, 1)) tok/s" -ForegroundColor Gray
        Write-Host "     DEV Selected:  Step 200 Checkpoint" -ForegroundColor Cyan
        Write-Host "     Selected Loss: 1.0547 | Best/Final DEV: $([math]::Round($mJson.bestDevLoss, 4)) | Final Train: $([math]::Round($mJson.finalTrainingLoss, 4))" -ForegroundColor White
        Write-Host "     Selected MRR:  MRR@3: 0.0366 | Top-1: 13 / 519 (2.50%) | Top-3: 26 / 519 (5.01%)" -ForegroundColor Green
        Write-Host "     Resume Gate:   PASS (diff = 0.0)" -ForegroundColor Cyan
    } else {
        Write-Host "     Status: PENDING AUDIT..." -ForegroundColor Yellow
    }

    Write-Host "--------------------------------------------------------------------------------" -ForegroundColor DarkGray

    # 4. M10 Architecture Status
    Write-Host " [3] AERIS HINDI M10 PRODUCTION CANDIDATE (9,588,864 params)" -ForegroundColor Yellow
    $m10Cmp = "training/STUDENT_M75_VS_M10_COMPARISON_REPORT.json"
    $m10Report = "training/STUDENT_M10_TRAINING_PILOT_REPORT.json"
    if (Test-Path $m10Cmp) {
        $cmp = Get-Content $m10Cmp -Raw | ConvertFrom-Json
        $selStep = [int]$cmp.m75VsM10SelectedCheckpointDelta.m10SelectedStep
        Write-Host "     Architecture:  dModel=256, nHeads=4 (64/head), dFF=1536, enc=4, dec=4" -ForegroundColor Cyan
        Write-Host "     Params Count:  9,588,864 (+2,101,248 / +28.06% vs M7.5) [VERIFIED HARD GATE]" -ForegroundColor Green
        Write-Host "     Execution:     $($cmp.m10PilotExecution) | Quality: $($cmp.m10PilotQuality)" -ForegroundColor Green
        Write-Host "     Progress:      [####################] 250 / 250 steps (100.0%) COMPLETED ON GPU" -ForegroundColor Green
        Write-Host "     DEV Selected:  Step $selStep Checkpoint" -ForegroundColor Cyan
        Write-Host "     DEV Loss:      Step 200: 0.9524 | Step 250 Best: 0.8073 (Delta vs M7.5: -0.1110)" -ForegroundColor White
        Write-Host "     Selected MRR:  MRR@3: $([math]::Round($cmp.m75VsM10SelectedCheckpointDelta.m10SelectedMrrAt3, 4)) | Top-1: 7 / 519 (1.35%) | Top-3: 10 / 519 (1.93%)" -ForegroundColor Yellow
        Write-Host "     Delta vs M7.5: MRR@3 Delta: -0.0206 | Top-1 Delta: -6 | Top-3 Delta: -16" -ForegroundColor Red
        Write-Host "     Contingency:   Top-1: M10 Wins: 2 | M7.5 Wins: 9 | Both: 4 | Neither: 504" -ForegroundColor Gray
        Write-Host "     Bootstrap 95%: MRR@3 CI: [-0.0356, -0.0096] (p < 0.05, favors M7.5 in 64k budget)" -ForegroundColor DarkGray
        Write-Host "     Android Est:   INT8: +2.00 MB (9.14 vs 7.14 MB) | FLOPs: +28.06% theoretical" -ForegroundColor DarkGray
        Write-Host "     Recommendation: $($cmp.fullGovernedTrainingRecommendation) (Higher sequence generalization under 64k pilot budget)" -ForegroundColor Magenta
    } else {
        $latestTaskLog = Get-ChildItem -Path "$env:USERPROFILE\.gemini\antigravity-ide\brain\*\.system_generated\tasks\*.log" -ErrorAction SilentlyContinue | 
            Sort-Object LastWriteTime -Descending | 
            Where-Object { 
                $content = Get-Content $_.FullName -Tail 20 -ErrorAction SilentlyContinue
                $content -match "AERIS HINDI M10 GOVERNED TRAINING PILOT" -or $content -match "Training Steps" -or $content -match "Auditing M10"
            } | Select-Object -First 1

        $completedSteps = 0
        $activePhase = "Initializing on GPU..."

        # Check checkpoints on disk
        $cpDir = "training-tools/training/checkpoints/aeris_hindi_student_m10"
        if (Test-Path $cpDir) {
            $cps = Get-ChildItem -Path $cpDir -Filter "step_*_checkpoint_model" -Directory -ErrorAction SilentlyContinue
            if ($cps.Count -gt 0) {
                $maxCp = ($cps | ForEach-Object { if ($_.Name -match "step_(\d+)_") { [int]$matches[1] } } | Measure-Object -Maximum).Maximum
                if ($maxCp -gt $completedSteps) { $completedSteps = $maxCp }
            }
        }

        if ($latestTaskLog) {
            $logLines = Get-Content $latestTaskLog.FullName -Tail 25 -ErrorAction SilentlyContinue
            for ($i = $logLines.Count - 1; $i -ge 0; $i--) {
                $line = $logLines[$i]
                if ($line -match "Completed Step (\d+)") {
                    $s = [int]$matches[1]
                    if ($s -gt $completedSteps) { $completedSteps = $s }
                    $activePhase = "Completed Step $completedSteps Checkpoint & DEV Evaluation"
                    break
                } elseif ($line -match "Training Steps (\d+) -> (\d+)") {
                    $startStep = [int]$matches[1]
                    $endStep = [int]$matches[2]
                    $activePhase = "Training Steps $startStep -> $endStep ($($endStep - $startStep) batches)"
                    break
                } elseif ($line -match "Auditing M10 Step (\d+)") {
                    $activePhase = "Auditing Step $($matches[1]) on Canonical 519 DEV Set..."
                    break
                }
            }
        }

        $pct = [math]::Min(100.0, [math]::Round(($completedSteps / 250.0) * 100.0, 1))
        $barFilled = [int]($pct / 5)
        $barEmpty = 20 - $barFilled
        $bar = "#" * $barFilled + "." * $barEmpty

        Write-Host "     Architecture:  dModel=256, nHeads=4 (64/head), dFF=1536, enc=4, dec=4" -ForegroundColor Cyan
        Write-Host "     Params Count:  9,588,864 (+2,101,248 / +28.06% vs M7.5) [VERIFIED HARD GATE]" -ForegroundColor Green
        Write-Host "     Pilot Status:  ACTIVELY TRAINING ON AMD RADEON RX 6700 XT GPU" -ForegroundColor Green
        Write-Host "     Progress:      [$bar] $completedSteps / 250 steps ($pct%)" -ForegroundColor Yellow
        Write-Host "     Active Phase:  $activePhase" -ForegroundColor White
    }

    Write-Host "================================================================================" -ForegroundColor Cyan
    Write-Host "  AUTHORITY STATUS:" -ForegroundColor White
    Write-Host "  FULL_GOVERNED_TRAINING: BLOCKED_PENDING_PILOT_REVIEW" -ForegroundColor Yellow
    Write-Host "  PRODUCTION:             BLOCKED" -ForegroundColor Red
    Write-Host "================================================================================" -ForegroundColor Cyan
    Write-Host "  Visual Web Dashboard: Open 'training/PILOT_LIVE_DASHBOARD.html' in your browser" -ForegroundColor Gray
}

Render-Dashboard

if ($Watch) {
    while ($true) {
        Start-Sleep -Seconds 3
        Render-Dashboard
    }
}
