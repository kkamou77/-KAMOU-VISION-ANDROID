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

tap_accessibility() {
  TARGET_DESC="$1"
  dump_ui
  BOUNDS=$(python - "$WINDOW_XML" "$TARGET_DESC" <<'PY'
import sys
import xml.etree.ElementTree as ET
root = ET.parse(sys.argv[1]).getroot()
for node in root.iter("node"):
    if node.attrib.get("content-desc") == sys.argv[2]:
        print(node.attrib.get("bounds", ""))
        break
PY
)
  if [ -z "$BOUNDS" ]; then
    echo "Cible GPS introuvable dans l'interface : $TARGET_DESC"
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
  FOUND=false
  for attempt in 1 2 3 4 5 6 7 8; do
    dump_ui
    if grep -Fq "$expected" "$WINDOW_XML"; then
      FOUND=true
      break
    fi
    # Défilement progressif : ne pas dépasser le titre recherché.
    if [ "$label" = "Offres" ]; then
      adb shell input swipe 540 1250 540 950 400
    fi
    sleep 1
  done
  if [ "$FOUND" != "true" ]; then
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

# Test GPS réel sur l'émulateur : permission, fournisseur activé, coordonnées injectées,
# demande depuis l'écran de recherche et confirmation visible dans l'interface.
adb shell pm grant com.kamouvision.app android.permission.ACCESS_COARSE_LOCATION
adb shell pm grant com.kamouvision.app android.permission.ACCESS_FINE_LOCATION
# Vérifie d'abord le cas fréquent où le service de localisation Android est désactivé.
adb shell cmd location set-location-enabled false >/dev/null 2>&1 || adb shell settings put secure location_mode 0
adb shell am force-stop com.kamouvision.app
adb shell am start -W -n com.kamouvision.app/.MainActivity
sleep 4
adb shell input swipe 520 1450 520 650 450
sleep 1
tap_accessibility "Découvrir ensemble. Employeurs et emplois au Sénégal."
tap_accessibility "Je cherche un emploi"
tap_accessibility "Utiliser ma position GPS"
dump_ui
if ! grep -q "Localisation désactivée" "$WINDOW_XML"; then
  echo "Le message d'activation de la localisation Android ne s'affiche pas lorsque le service est désactivé."
  dump_diagnostics
  exit 1
fi
echo "GPS : le cas localisation désactivée est correctement détecté."
adb shell input keyevent KEYCODE_BACK
adb shell cmd location set-location-enabled true >/dev/null 2>&1 || adb shell settings put secure location_mode 3
sleep 2
# Dakar : longitude puis latitude, format attendu par l'émulateur Android.
adb emu geo fix -17.4677 14.7167 0
tap_accessibility "Utiliser ma position GPS"
GPS_OK=false
for attempt in 1 2 3 4 5 6 7 8 9 10 11 12; do
  dump_ui
  if grep -q "Position GPS obtenue" "$WINDOW_XML"; then
    GPS_OK=true
    break
  fi
  sleep 2
done
if [ "$GPS_OK" != "true" ]; then
  echo "ÉCHEC GPS : aucune position actuelle n'a été affichée après l'injection d'une position de Dakar."
  dump_diagnostics
  exit 1
fi
echo "GPS OK : autorisations, fournisseurs Android et position de Dakar confirmés dans l'interface."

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
