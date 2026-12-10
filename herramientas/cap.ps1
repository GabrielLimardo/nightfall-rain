param([string]$name, [string]$taps = "")
$adb = "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe"
$S = Join-Path $PSScriptRoot "shots"; New-Item -ItemType Directory -Force $S | Out-Null
if ($taps) { & $adb -s R5CY13LSNTE shell $taps; Start-Sleep -Milliseconds 900 }
$focus = & $adb -s R5CY13LSNTE shell "dumpsys window | grep mCurrentFocus"
if ($focus -notmatch "com.lluvia.nocturna") { "NOT OUR APP: $focus"; exit 1 }
& $adb -s R5CY13LSNTE shell screencap -p /sdcard/en_cap.png
& $adb -s R5CY13LSNTE pull /sdcard/en_cap.png "$S\$name.png" | Out-Null
& $adb -s R5CY13LSNTE shell rm /sdcard/en_cap.png
python -c "from PIL import Image; im=Image.open(r'$S\$name.png'); im.resize((360,780)).save(r'$S\$name-small.png')"
"ok $name"
