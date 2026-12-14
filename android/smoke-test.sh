#!/bin/sh
set -eu

APK="android/app/build/outputs/apk/debug/app-debug.apk"
WINDOW_XML="${RUNNER_TEMP:-/tmp}/kamou-window.xml"
JOBS_FILE="${RUNNER_TEMP:-/tmp}/kamou-jobscheduler.txt"

dump_ui() {
  attempt=1
  while [ "$attempt" -le 4 ]; do
    if timeout 30s adb shell uiautomator dump /sdcard/kamou-window.xml 2>&1 &&
       timeout 20s adb pull /sdcard/kamou-window.xml "$WINDOW_XML" 2>&1 &&
       [ -s "$WINDOW_XML" ]; then
      return 0
    fi
    echo "Lecture de l'interface Android impossible (tentative $attempt/4); nouvelle tentative."
    attempt=$((attempt + 1))
    sleep 2
  done
  echo "Échec définitif de la lecture de l'interface Android."
  adb devices -l
  adb logcat -d -t 300 | tail -n 100
  return 1
}

# Le premier lancement présente désormais un questionnaire facultatif.
# Le test automatisé le ferme proprement pour contrôler ensuite l'accueil.
dismiss_quick_setup_if_present() {
  dump_ui
  COORDS=$(python3 - "$WINDOW_XML" <<'PY'
import re
import sys
import xml.etree.ElementTree as ET

root = ET.parse(sys.argv[1]).getroot()
for node in root.iter():
    if node.attrib.get("text", "").strip().upper() == "PLUS TARD":
        match = re.fullmatch(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]", node.attrib.get("bounds", ""))
        if match:
            left, top, right, bottom = map(int, match.groups())
            print((left + right) // 2, (top + bottom) // 2)
            break
PY
)
  if [ -z "$COORDS" ]; then
    echo "Le questionnaire de premier lancement est affiché mais son bouton Plus tard est introuvable."
    cat "$WINDOW_XML"
    exit 1
  fi
  # shellcheck disable=SC2086
  timeout 20s adb shell input tap $COORDS
  sleep 2
  dump_ui
  if grep -q "Commençons par votre projet" "$WINDOW_XML"; then
    echo "Le questionnaire initial est toujours affiché après le clic sur Plus tard."
    cat "$WINDOW_XML"
    exit 1
  fi
}

adb install -r "$APK"
adb shell pm grant com.kamouvision.app android.permission.POST_NOTIFICATIONS || true
adb shell am start -n com.kamouvision.app/.MainActivity
sleep 5

dismiss_quick_setup_if_present

# Capturer l'accueil réel de l'émulateur pour une vérification visuelle.
timeout 20s adb shell screencap -p /sdcard/kamou-home.png
adb pull /sdcard/kamou-home.png "${RUNNER_TEMP:-/tmp}/kamou-home.png" >/dev/null

# Vérifier l'écran d'accueil après fermeture éventuelle du questionnaire.
dump_ui
if ! grep -q "KAMOU VISION" "$WINDOW_XML"; then
  echo "L'écran principal KAMOU VISION ne s'affiche pas après le premier lancement."
  cat "$WINDOW_XML"
  exit 1
fi

# Le libellé de synchronisation se trouve plus bas dans le contenu défilant.
SYNC_FOUND=false
for attempt in 1 2 3 4 5 6 7 8 9 10; do
  dump_ui
  if grep -Eq "Serveur connecté|Connexion impossible|Actualisation impossible|Impossible de charger les informations|Données enregistrées sur l'appareil|Les informations publiques sont affichées|Aucune nouvelle information" "$WINDOW_XML"; then
    SYNC_FOUND=true
    break
  fi
  adb shell input swipe 540 1580 540 480 450
  sleep 2
done

if [ "$SYNC_FOUND" != "true" ]; then
  echo "Aucun état de synchronisation ou message d'information n'est visible après défilement."
  cat "$WINDOW_XML"
  exit 1
fi

# Capturer aussi le fil d'informations après défilement.
timeout 20s adb shell screencap -p /sdcard/kamou-feed.png
adb pull /sdcard/kamou-feed.png "${RUNNER_TEMP:-/tmp}/kamou-feed.png" >/dev/null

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

echo "Smoke test réussi : installation, questionnaire initial, accueil, synchronisation, WorkManager et absence de crash."
