#!/bin/bash
# 装 App → 截图 → 用遥控器按键走一遍 → 播放
mkdir -p shots
P=com.bonteh.dadtv
shot() { sleep "${2:-3}"; adb exec-out screencap -p > "shots/$1.png"; echo "[$1] $(adb shell dumpsys activity activities | grep -m1 -E 'mResumedActivity|mFocusedActivity')"; }
key() { for k in "$@"; do adb shell input keyevent "$k"; sleep 0.5; done; }
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb logcat -c
adb shell am start -W -n $P/.HomeActivity
shot 01-home 12
key 20; shot 02-row2
key 22 22 22; shot 03-row2-right
key 20; shot 04-row3
key 20; shot 05-row4
key 20 20; shot 06-row6
key 4; key 20 20 20; shot 07-drama
T0=$(date +%s%N); key 23; shot 08-episodes 1; echo "open episodes ms: $((($(date +%s%N)-T0)/1000000))"
key 4; shot 09-back
key 4; key 20 23; shot 10-internal-player 25
key 4; shot 11-after-internal
S=$(ls st/*.apk 2>/dev/null | head -1)
if [ -n "$S" ]; then
  adb install -r "$S"; adb shell pm list packages | grep -i -E 'smarttube|videomanager'
  key 23; shot 12-smarttube 30; shot 13-smarttube-later 15
  key 4; shot 14-back-from-smarttube 4; key 4; shot 15-back2 4
fi
adb shell am start -n $P/.HomeActivity; key 4; shot 16-home-continue 4
adb logcat -d | grep -E "FATAL|AndroidRuntime|ANR in" | head -40
adb logcat -d > shots/logcat.txt
true
