# One-command setup. Connect the phone with USB debugging on, unlock it, then run:
#   powershell -ExecutionPolicy Bypass -File setup.ps1 [-Pack language.mtz] [-Fonts folder with your own .ttf files]
# The phone asks twice: to install the app, and to always allow its key. Nothing else to do.
param([string]$Pack, [string]$Adb = 'adb', [string]$Fonts)
$ErrorActionPreference = 'Continue'; $p = 'vn.toiuuxiaomi'; $d = '/data/local/tmp/toiuuxiaomi'
function Shell($c) { & $Adb shell $c }
function Bridge($m, $a) { Shell "content call --uri content://$p.bridge --method $m --arg '$a'" }
if (-not (& $Adb devices | Select-String '\sdevice$')) { throw 'No phone found. Turn on USB debugging and accept this computer.' }

Write-Host '1/5 Installing. Tap Install on the phone.'
$o = & $Adb install -r "$PSScriptRoot\ToiUuXiaomi.apk" | Out-String
if ($o -notmatch 'Success') { throw "Install failed: $o" }

Write-Host '2/5 Granting permissions'
Shell "pm grant $p android.permission.WRITE_SECURE_SETTINGS" | Out-Null
if (-not ((Shell "dumpsys package $p") -match 'WRITE_SECURE_SETTINGS: granted=true')) {
    throw 'Turn on "USB debugging (Security settings)" in Developer options, then run this again.' }
foreach ($op in '10008', '10017', '10021', '10022', '10053', 'RUN_ANY_IN_BACKGROUND', 'SYSTEM_ALERT_WINDOW') { Shell "cmd appops set $p $op allow" | Out-Null }
Shell "dumpsys deviceidle whitelist +$p" | Out-Null
Shell "am start -n $p/.MainActivity" | Out-Null

Write-Host '3/5 Phone key. Tick "Always allow" and tap Allow on the phone.'
& $Adb tcpip 5555 | Out-Null; Start-Sleep 4; & $Adb wait-for-usb-device
$k = Bridge 'authorize' '5555' | Out-String
& $Adb usb | Out-Null; Start-Sleep 4; & $Adb wait-for-usb-device
if ($k -notmatch 'result=ok') { throw "The key was not accepted: $k" }

Write-Host '4/5 Turning features on'
$start = "CLASSPATH=`$(pm path $p | cut -d: -f2) setsid nohup app_process /system/bin --nice-name=toiuuxiaomid $p.Daemon >/dev/null 2>&1 </dev/null &"
Shell "mkdir -p $d; $start sleep 5"
Bridge 'set' 'nav=1 power=1 fcm=1' | Out-Null
Bridge 'repair' 'all' | Out-Null
# Not in step 2: HyperOS sets the app's permissions again right after the installation and would take this one back.
Shell "pm grant $p android.permission.POST_NOTIFICATIONS" | Out-Null
if ($Pack) {
    Write-Host '5/5 Applying the language pack. Keep the phone unlocked.'
    & $Adb push $Pack "$d/language.mtz" | Out-Null
    $r = Shell "CLASSPATH=`$(pm path $p | cut -d: -f2) app_process /system/bin $p.Daemon merge" | Out-String
    if ($r.Trim() -ne 'ok') { throw "Language pack: $r" }
}
# The app lists these beside its own fonts. They stay on this phone.
if ($Fonts -and (Test-Path $Fonts)) {
    Shell "mkdir -p $d/fonts" | Out-Null
    Get-ChildItem $Fonts -Filter *.ttf | ForEach-Object { & $Adb push $_.FullName "$d/fonts/" | Out-Null }
    Shell "chmod 755 $d/fonts; chmod 644 $d/fonts/*.ttf" | Out-Null
}
Write-Host 'Done. You may now turn Developer options off.'