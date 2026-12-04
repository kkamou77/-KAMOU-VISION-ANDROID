#!/bin/sh
set -eu

APK="android/app/build/outputs/apk/debug/app-debug.apk"
WINDOW_XML="${RUNNER_TEMP:-/tmp}/kamou-window.xml"
JOBS_FILE="${RUNNER_TEMP:-/tmp}/kamou-jobscheduler.txt"

adb install -r "$APK"
adb shell pm grant com.kamouvision.app android.permission.POST_NOTIFICATIONS || true
adb shell am start -n com.kamouvision.app/.MainActivity
sleep 5

# Le réseau de certains émulateurs CI ne résout pas les DNS externes.
# La disponibilité HTTP est contrôlée séparément depuis le runner ; ici on
# vérifie le démarrage, l'écran principal, l'état réseau explicite et l'absence de crash.
adb shell uiautomator dump /sdcard/kamou-window.xml >/dev/null 2>&1
adb pull /sdcard/kamou-window.xml "$WINDOW_XML" >/dev/null 2>&1
if ! grep -q "KAMOU VISION" "$WINDOW_XML"; then
  echo "L'écran principal KAMOU VISION ne s'affiche pas."
  cat "$WINDOW_XML"
  exit 1
fi
if ! grep -Eq "Serveur connecté|Connexion impossible|Actualisation impossible" "$WINDOW_XML"; then
  echo "L'application n'affiche aucun état de synchronisation compréhensible."
  cat "$WINDOW_XML"
  exit 1
fi

adb shell input keyevent KEYCODE_HOME
sleep 2
adb shell dumpsys jobscheduler > "$JOBS_FILE"
if ! grep -q "com.kamouvision.app" "$JOBS_FILE"; then
  echo "La synchronisation WorkManager n'apparaît pas dans JobScheduler."
  cat "$JOBS_FILE"
  exit 1
fi

if adb logcat -d -t 5000 | grep -E "FATAL EXCEPTION|AndroidRuntime"; then
  echo "Une exception Android fatale a été détectée."
  exit 1
fi

echo "Smoke test réussi : installation, écran principal, état de synchronisation, WorkManager et absence de crash."
