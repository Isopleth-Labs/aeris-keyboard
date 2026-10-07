# FAST TRACK F1.3 - CHECK OBSERVATION STATUS
adb shell am broadcast -a com.aeris.keyboard.action.STATUS_ALPHA_OBSERVATION
Start-Sleep -Milliseconds 300
adb logcat -d -s AerisAlphaReceiver AerisAlphaRecorder | Select-Object -Last 5
