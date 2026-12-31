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
S=$(ls st/*.apk | head -1); adb install -r "$S"
key 23; echo "after OK: $(now)"; shot 10-smarttube 20; shot 11-smarttube-later 25
key 4; shot 12-back 4; echo "back: $(now)"
key 4 4; sleep 2; adb shell am start -n $P/.HomeActivity; key 4; key 20 22 22 23
for i in $(seq 1 22); do sleep 10; echo "t$((i*10)) $(now)"; done; shot 13-auto-next 1
adb logcat -d | grep -E "E AndroidRuntime|ANR in" | head -40
adb logcat -d > shots/logcat.txt
true
