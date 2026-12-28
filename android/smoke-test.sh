#!/bin/sh
set -eu

APK="android/app/build/outputs/apk/debug/app-debug.apk"
WINDOW_XML="${RUNNER_TEMP:-/tmp}/kamou-window.xml"
JOBS_FILE="${RUNNER_TEMP:-/tmp}/kamou-jobscheduler.txt"
LOG_FILE="${RUNNER_TEMP:-/tmp}/kamou-logcat.txt"
ACTIVITY_FILE="${RUNNER_TEMP:-/tmp}/kamou-activity.txt"

dump_ui() {
  # Éviter qu'un blocage de l'arbre d'accessibilité suspende indéfiniment la CI.
  timeout 25s adb shell uiautomator dump /sdcard/kamou-window.xml >/dev/null 2>&1
  timeout 15s adb pull /sdcard/kamou-window.xml "$WINDOW_XML" >/dev/null 2>&1
  test -s "$WINDOW_XML"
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


tap_text() {
  TARGET_TEXT="$1"
  dump_ui
  COORDS=$(python - "$WINDOW_XML" "$TARGET_TEXT" <<'PY'
import re
import sys
import xml.etree.ElementTree as ET
root = ET.parse(sys.argv[1]).getroot()
target = sys.argv[2]
for node in root.iter("node"):
    if node.attrib.get("text") == target or node.attrib.get("content-desc") == target:
        match = re.fullmatch(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]", node.attrib.get("bounds", ""))
        if match:
            x1, y1, x2, y2 = map(int, match.groups())
            print((x1 + x2) // 2, (y1 + y2) // 2)
            break
PY
)
  if [ -z "$COORDS" ]; then
    echo "Cible introuvable dans l'interface : $TARGET_TEXT"
    dump_diagnostics
    exit 1
  fi
  set -- $COORDS
  adb shell input tap "$1" "$2"
}

scroll_to_text() {
  TARGET_TEXT="$1"
  for attempt in 1 2 3 4 5 6 7 8; do
    dump_ui
    if python - "$WINDOW_XML" "$TARGET_TEXT" <<'PY'
import sys
import xml.etree.ElementTree as ET
root = ET.parse(sys.argv[1]).getroot()
target = sys.argv[2]
raise SystemExit(0 if any(n.attrib.get("text") == target or n.attrib.get("content-desc") == target for n in root.iter("node")) else 1)
PY
    then
      return 0
    fi
    adb shell input swipe 540 1400 540 500 450
    sleep 1
  done
  echo "Cible introuvable après défilement : $TARGET_TEXT"
  dump_diagnostics
  exit 1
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

# Vérifier les permissions de localisation : précise et approximative, jamais en arrière-plan.
# Android SDK installe aapt dans build-tools sans nécessairement l ajouter au PATH.
ANDROID_SDK="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-/usr/local/lib/android/sdk}}"
AAPT="$(find "$ANDROID_SDK/build-tools" -maxdepth 2 -type f -name aapt -print -quit)"
if [ -z "$AAPT" ] || [ ! -x "$AAPT" ]; then
  echo "Outil Android aapt introuvable dans $ANDROID_SDK/build-tools."
  exit 1
fi
PERMISSIONS=$("$AAPT" dump permissions "$APK")
echo "$PERMISSIONS" | grep -q "android.permission.ACCESS_COARSE_LOCATION"
echo "$PERMISSIONS" | grep -q "android.permission.ACCESS_FINE_LOCATION"
if echo "$PERMISSIONS" | grep -q "android.permission.ACCESS_BACKGROUND_LOCATION"; then
  echo "La permission de localisation en arrière-plan ne doit pas être déclarée."
  exit 1
fi

# Injecter une position connue au Sénégal puis parcourir le vrai parcours GPS de l'application.
adb shell pm grant com.kamouvision.app android.permission.ACCESS_COARSE_LOCATION
adb shell pm grant com.kamouvision.app android.permission.ACCESS_FINE_LOCATION
adb emu geo fix -17.39 14.75
adb shell am force-stop com.kamouvision.app
adb shell am start -W -n com.kamouvision.app/.MainActivity
sleep 4
scroll_to_text "Découvrir les emplois au Sénégal"
tap_text "Découvrir les emplois au Sénégal"
sleep 2
tap_text "Je cherche un emploi"
sleep 2
tap_text "Utiliser ma position GPS"

GPS_OK=false
for attempt in 1 2 3 4 5 6 7 8 9 10 11 12 13 14 15 16 17 18 19 20; do
  sleep 1
  dump_ui
  if grep -q "Position obtenue" "$WINDOW_XML"; then
    GPS_OK=true
    break
  fi
  if grep -q "Position GPS indisponible" "$WINDOW_XML"; then
    break
  fi
done
if [ "$GPS_OK" != "true" ]; then
  echo "Le parcours GPS n'a pas obtenu la position simulée sur l'émulateur."
  dump_diagnostics
  exit 1
fi

# La ligne technique de synchronisation est volontairement masquée sur l'accueil.
# La vérification porte sur l'écran, les cibles tactiles et le service planifié.
# Tester les cinq zones tactiles de la barre inférieure à partir de leurs
# limites réelles exposées par l'arbre d'accessibilité Android.
for label in "Accueil" "Vidéos" "Groupes" "Alertes" "Menu"; do
  # Chaque onglet est testé depuis un écran d'accueil propre. Ne pas envoyer
  # BACK après le clic : sur Accueil, BACK quitte normalement l'application.
  adb shell am force-stop com.kamouvision.app
  adb shell am start -W -n com.kamouvision.app/.MainActivity
  sleep 3
  adb shell dumpsys activity activities > "$ACTIVITY_FILE"
  if ! grep -q "com.kamouvision.app/.MainActivity" "$ACTIVITY_FILE"; then
    echo "MainActivity ne s'ouvre pas avant le test du bouton $label."
    dump_diagnostics
    exit 1
  fi
  dump_ui
  BOUNDS=$(python - "$WINDOW_XML" "$label" <<'PY'
import sys
import xml.etree.ElementTree as ET
root = ET.parse(sys.argv[1]).getroot()
target = "Navigation: " + sys.argv[2]
for node in root.iter("node"):
    if node.attrib.get("content-desc") == target:
        print(node.attrib.get("bounds", ""))
        break
PY
)
  if [ -z "$BOUNDS" ]; then
    echo "Cible tactile introuvable dans la barre inférieure : $label"
    dump_diagnostics
    exit 1
  fi
  set -- $(python - "$BOUNDS" <<'PY'
import re, sys
m = re.fullmatch(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]", sys.argv[1])
if not m:
    raise SystemExit("Bounds UI invalides: " + sys.argv[1])
x1,y1,x2,y2 = map(int,m.groups())
print((x1+x2)//2, (y1+y2)//2)
PY
)
  adb shell input tap "$1" "$2"
  sleep 2
  adb shell dumpsys activity activities > "$ACTIVITY_FILE"
  if ! grep -q "com.kamouvision.app/.MainActivity" "$ACTIVITY_FILE"; then
    echo "Le bouton $label a quitté ou fait planter l'application."
    dump_diagnostics
    exit 1
  fi
done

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

echo "Smoke test réussi : installation, écran principal, cinq zones tactiles de navigation, WorkManager et absence de crash/ANR."
