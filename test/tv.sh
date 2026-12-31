#!/bin/bash
# 装 App → 截图 → 用遥控器按键走一遍 → 内置播放 → SmartTube 播放
mkdir -p shots
P=com.bonteh.dadtv
now() { adb shell dumpsys activity activities | grep -m1 -E 'mResumedActivity' | grep -o 'u0 [^ ]*'; }
shot() { sleep "${2:-3}"; adb exec-out screencap -p > "shots/$1.png"; echo "[$1] $(now)"; }
key() { for k in "$@"; do adb shell input keyevent "$k"; sleep 0.6; done; }
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb logcat -c
adb shell am start -W -n $P/.HomeActivity
shot 01-home 15
key 20; shot 02-ai-row
key 22 22; shot 03-ai-right
key 20 20; shot 04-drama
key 23; shot 05-episodes 2
key 4; sleep 2; key 20; shot 06-stories
key 20 20 20; shot 07-songs
key 4; sleep 1; key 20 23; shot 08-internal-player 25
key 4; shot 09-home-recent
key 20 20 20 20 20 20 20 20 20 20; shot 09b-bottom; key 23; shot 09c-apps; key 4 4; sleep 1; key 20
S=$(ls st/*.apk | head -1); adb install -r "$S"
key 23; echo "after OK: $(now)"; shot 10-smarttube 20; shot 11-smarttube-later 25
key 4 4; sleep 2; echo "back: $(now)"; shot 12-back 2
# 送到 SmartTube：打开清单 → 长按 → 加到侧边栏
texts() { adb shell uiautomator dump /sdcard/u.xml >/dev/null 2>&1; adb shell cat /sdcard/u.xml | grep -o 'text="[^"]\{2,\}"' | head -40 | tr '\n' ' '; echo; }
adb shell am start -W -n $P/.SendToSmartTubeActivity; shot 20-send 5
key 22 22; key 23; shot 21-list 20; echo "list: $(now)"; texts
# 真的按住 1.5 秒（adb 的 --longpress 太短，会被当成短按）
adb emu event send EV_KEY:KEY_ENTER:1; sleep 1.5; adb emu event send EV_KEY:KEY_ENTER:0
shot 22-menu 4; texts
if ! adb shell cat /sdcard/u.xml | grep -q 'playlist to the sidebar'; then key 4; sleep 2; echo "menu key: $(now)"; key 82; shot 22b-menu 4; texts; fi
XY=$(adb shell cat /sdcard/u.xml | grep -o 'text="Add playlist to the sidebar"[^>]*' | grep -o 'bounds="[^"]*"' | grep -o '[0-9]*' | tr '\n' ' ')
echo "pin at: $XY"
if [ -n "$XY" ]; then set -- $XY; adb shell input tap $((($1+$3)/2)) $((($2+$4)/2)); fi
shot 23-pinned 3
key 4 4; shot 24-back 3; echo "back2: $(now)"
adb shell am force-stop org.smarttube.stable
adb shell monkey -p org.smarttube.stable -c android.intent.category.LEANBACK_LAUNCHER 1 >/dev/null; shot 25-smarttube-home 15
key 21; shot 26-sidebar 3; key 20 20 20 20 20 20; shot 27-sidebar-down 4; texts
adb logcat -d | grep -E "E AndroidRuntime|ANR in" | head -40
adb logcat -d > shots/logcat.txt
true
