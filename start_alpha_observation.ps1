# FAST TRACK F1.3 - START HUMAN ALPHA OBSERVATION
Write-Host "Starting Aeris Keyboard Human Alpha Observation on connected Nothing Phone 3..." -ForegroundColor Cyan
adb shell am broadcast -a com.aeris.keyboard.action.START_ALPHA_OBSERVATION
adb logcat -d -s AerisAlphaReceiver AerisAlphaRecorder | Select-Object -Last 5
Write-Host "Observation active! Start typing naturally in chat, search, notes, or email." -ForegroundColor Green
