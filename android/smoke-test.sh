#!/bin/sh
set -eu

APK="android/app/build/outputs/apk/debug/app-debug.apk"
WINDOW_XML="${RUNNER_TEMP:-/tmp}/kamou-window.xml"
JOBS_FILE="${RUNNER_TEMP:-/tmp}/kamou-jobscheduler.txt"

adb install -r "$APK"
adb shell pm grant com.kamouvision.app android.permission.POST_NOTIFICATIONS || true
adb shell am start -n com.kamouvision.app/.MainActivity

# Le statut réseau se trouve sous les cartes du tableau de bord :
# faire défiler l'accueil pour le rendre accessible à uiautomator.
scroll=1
while [ "$scroll" -le 8 ]; do
  adb shell input swipe 540 1600 540 420 250 >/dev/null 2>&1 || true
  sleep 1
  scroll=$((scroll + 1))
done

connected=false
attempt=1
while [ "$attempt" -le 60 ]; do
  adb shell uiautomator dump /sdcard/kamou-window.xml >/dev/null 2>&1 || true
  adb pull /sdcard/kamou-window.xml "$WINDOW_XML" >/dev/null 2>&1 || true
  if grep -q "Serveur connecté" "$WINDOW_XML" 2>/dev/null; then
    connected=true
    break
  fi
  if grep -q "Connexion impossible" "$WINDOW_XML" 2>/dev/null; then
    break
  fi
  sleep 2
  attempt=$((attempt + 1))
done

if [ "$connected" != "true" ]; then
  echo "L'application n'a pas confirmé la connexion à l'API après le délai de contrôle."
  cat "$WINDOW_XML" 2>/dev/null || true
  adb logcat -d -t 5000 | grep -E "FATAL EXCEPTION|AndroidRuntime|kamouvision" || true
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

echo "Smoke test réussi : application installée, connexion API confirmée et synchronisation planifiée."
