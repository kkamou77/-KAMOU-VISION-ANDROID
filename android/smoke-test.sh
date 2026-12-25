#!/bin/sh
set -eu

APK="android/app/build/outputs/apk/debug/app-debug.apk"
WINDOW_XML="${RUNNER_TEMP:-/tmp}/kamou-window.xml"
JOBS_FILE="${RUNNER_TEMP:-/tmp}/kamou-jobscheduler.txt"
LOG_FILE="${RUNNER_TEMP:-/tmp}/kamou-logcat.txt"
ACTIVITY_FILE="${RUNNER_TEMP:-/tmp}/kamou-activity.txt"

dump_ui() {
  # Ne jamais laisser une lecture UI bloquée suspendre tout le workflow CI.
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

# Vérifier que le bandeau défilant est bien présent, pas seulement le titre du logo.
if ! grep -q "Informations défilantes KAMOU VISION" "$WINDOW_XML"; then
  echo "Le bandeau d'informations défilantes n'est pas accessible sur l'accueil."
  dump_diagnostics
  exit 1
fi

# La ligne technique de synchronisation est volontairement masquée sur l'accueil.
# La vérification porte sur l'écran, les cibles tactiles et le service planifié.
# Tester les cinq zones tactiles de la barre inférieure à partir de leurs
# limites réelles exposées par l'arbre d'accessibilité Android.
while IFS='|' read -r label target expected; do
  [ -n "$label" ] || continue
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
  BOUNDS=$(python - "$WINDOW_XML" "$target" <<'PY'
import sys
import xml.etree.ElementTree as ET
root = ET.parse(sys.argv[1]).getroot()
target = sys.argv[2]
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
  # L'écran Offres est une page longue : son titre FIL INTERNATIONAL se trouve
  # sous les bannières et raccourcis. Le faire défiler avant l'inspection UI,
  # sinon uiautomator omet les vues hors écran même si elles sont bien présentes.
  if [ "$label" = "Offres" ]; then
    adb shell input swipe 540 1450 540 400 500
    sleep 1
  fi
  dump_ui
  if ! grep -q "$expected" "$WINDOW_XML"; then
    echo "L'écran attendu n'a pas été affiché après le bouton $label."
    dump_diagnostics
    exit 1
  fi
done <<'DESTINATIONS'
Offres|Offres et recherche d'emploi|FIL INTERNATIONAL
Régions|Découvrir les régions du Sénégal et l'international|14 RÉGIONS
Hors-ligne|Favoris et contenus conservés hors connexion|MES FAVORIS
Suivi|Suivre mes candidatures|SUIVI PERSONNEL
Profil|Mon profil et mes paramètres|MON PROFIL PROFESSIONNEL
DESTINATIONS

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

echo "Smoke test réussi : installation, écran principal, cinq écrans dédiés et leurs zones tactiles, WorkManager et absence de crash/ANR."
