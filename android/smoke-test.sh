#!/bin/sh
set -eu

APK="android/app/build/outputs/apk/debug/app-debug.apk"
WINDOW_XML="${RUNNER_TEMP:-/tmp}/kamou-window.xml"
JOBS_FILE="${RUNNER_TEMP:-/tmp}/kamou-jobscheduler.txt"

dump_ui() {
  adb shell uiautomator dump /sdcard/kamou-window.xml >/dev/null 2>&1
  adb pull /sdcard/kamou-window.xml "$WINDOW_XML" >/dev/null 2>&1
}

adb install -r "$APK"
adb shell pm grant com.kamouvision.app android.permission.POST_NOTIFICATIONS || true
adb shell am start -n com.kamouvision.app/.MainActivity
sleep 5

# Vérifier d'abord que l'application a bien ouvert son écran principal.
dump_ui
if ! grep -q "KAMOU VISION" "$WINDOW_XML"; then
  echo "L'écran principal KAMOU VISION ne s'affiche pas."
  cat "$WINDOW_XML"
  exit 1
fi

# Le libellé de synchronisation se trouve plus bas dans le contenu défilant.
# L'ancien test ne faisait qu'une capture en haut de l'écran et échouait donc
# même lorsque l'application fonctionnait correctement.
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

# uiautomator lance lui-même une JVM AndroidRuntime ; ne pas confondre son
# démarrage/arrêt normal avec un crash de l'application testée.
if adb logcat -d -t 5000 | grep -E "FATAL EXCEPTION|Process: com\\.kamouvision\\.app, PID:"; then
  echo "Une exception fatale de KAMOU VISION a été détectée."
  exit 1
fi

echo "Smoke test réussi : installation, écran principal, état de synchronisation, WorkManager et absence de crash."
