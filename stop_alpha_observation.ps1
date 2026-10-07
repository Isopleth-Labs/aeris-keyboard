# FAST TRACK F1.3 - STOP HUMAN ALPHA OBSERVATION & PULL REPORT
Write-Host "Stopping Aeris Keyboard Human Alpha Observation..." -ForegroundColor Cyan
adb shell am broadcast -a com.aeris.keyboard.action.STOP_ALPHA_OBSERVATION
Start-Sleep -Milliseconds 500

$outFile = "reports\hindi_decoder_v2\aeris_alpha_observation_f1_3.json"
adb exec-out run-as com.aeris.keyboard cat files/aeris_alpha_observation_f1_3.json | Out-File -FilePath $outFile -Encoding utf8

Write-Host "Exported session data to: $outFile" -ForegroundColor Green
Get-Content $outFile
