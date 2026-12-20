#!/bin/sh
set -eu

APK="android/app/build/outputs/apk/debug/app-debug.apk"
WINDOW_XML="${RUNNER_TEMP:-/tmp}/kamou-window.xml"
JOBS_FILE="${RUNNER_TEMP:-/tmp}/kamou-jobscheduler.txt"
LOG_FILE="${RUNNER_TEMP:-/tmp}/kamou-logcat.txt"
ACTIVITY_FILE="${RUNNER_TEMP:-/tmp}/kamou-activity.txt"

dump_ui() {
  adb shell uiautomator dump /sdcard/kamou-window.xml >/dev/null 2>&1
  adb pull /sdcard/kamou-window.xml "$WINDOW_XML" >/dev/null 2>&1
}

dump_diagnostics() {
  adb logcat -d -t 3000 > "$LOG_FILE" || true
  adb shell dumpsys activity activities > "$ACTIVITY_FILE" || true
  echo "--- Activity state ---"
  cat "$ACTIVITY_FILE"
  echo "--- Relevant app/system logcat ---"
  grep -E "com\\.kamouvision\\.app|ANR in|FATAL EXCEPTION|AndroidRuntime" "$LOG_FILE" | tail -n 100 || true
  if [ -f "$WINDOW_XML" ]; then
    echo "--- Current UI hierarchy ---"
    cat "$WINDOW_XML"
  fi
}

# Laisser le lanceur système terminer son initialisation avant le test.
adb shell input keyevent HOME
sleep 10

adb install -r "$APK"
adb shell pm grant com.kamouvision.app android.permission.POST_NOTIFICATIONS || true
adb shell am force-stop com.kamouvision.app
adb shell am start -W -n com.kamouvision.app/.MainActivity

# Attendre l'activité réelle, sans confondre une boîte de dialogue du lanceur
# Android avec un écran ou un crash de KAMOU VISION.
APP_RESUMED=false
for attempt in 1 2 3 4 5 6 7 8 9 10; do
  adb shell dumpsys activity activities > "$ACTIVITY_FILE"
  if grep -q "com.kamouvision.app/.MainActivity" "$ACTIVITY_FILE"; then
    APP_RESUMED=true
    break
  fi
  sleep 2
done

if [ "$APP_RESUMED" != "true" ]; then
  echo "MainActivity n'est pas devenue l'activité active."
  dump_diagnostics
  exit 1
fi

# Attendre le rendu initial de l'interface, puis vérifier le texte de marque.
sleep 4
dump_ui
if ! grep -q "KAMOU VISION" "$WINDOW_XML"; then
  echo "L'écran principal KAMOU VISION ne s'affiche pas."
  dump_diagnostics
  exit 1
fi

SYNC_FOUND=false
for attempt in 1 2 3 4 5 6 7 8 9 10; do
  dump_ui
  if grep -Eq "Serveur connecté|Connexion impossible|Actualisation impossible|Données enregistrées sur l'appareil" "$WINDOW_XML"; then
    SYNC_FOUND=true
    break
  fi
  adb shell input swipe 540 1580 540 480 450
  sleep 2
done

if [ "$SYNC_FOUND" != "true" ]; then
  echo "Aucun état final de synchronisation n'est visible après défilement."
  dump_diagnostics
  exit 1
fi

adb shell input keyevent KEYCODE_HOME
sleep 2
adb shell dumpsys jobscheduler > "$JOBS_FILE"
if ! grep -q "com.kamouvision.app" "$JOBS_FILE"; then
  echo "La synchronisation WorkManager n'apparaît pas dans JobScheduler."
  dump_diagnostics
  cat "$JOBS_FILE"
  exit 1
fi

adb logcat -d -t 5000 > "$LOG_FILE"
if grep -E "FATAL EXCEPTION|ANR in com\\.kamouvision\\.app|Process: com\\.kamouvision\\.app, PID:" "$LOG_FILE"; then
  echo "Un crash ou un ANR de KAMOU VISION a été détecté."
  exit 1
fi

echo "Smoke test réussi : installation, MainActivity, écran principal, état de synchronisation, WorkManager et absence de crash/ANR."
