#!/bin/sh
set -eu

APK="android/app/build/outputs/apk/debug/app-debug.apk"
WINDOW_XML="${RUNNER_TEMP:-/tmp}/kamou-window.xml"
JOBS_FILE="${RUNNER_TEMP:-/tmp}/kamou-jobscheduler.txt"
LOG_FILE="${RUNNER_TEMP:-/tmp}/kamou-logcat.txt"
ACTIVITY_FILE="${RUNNER_TEMP:-/tmp}/kamou-activity.txt"

dump_ui() {
  # Android peut répondre trop tôt après un démarrage à froid. Réessayer
  # la capture sans masquer l'échec final ni perdre les diagnostics.
  attempt=1
  while [ "$attempt" -le 3 ]; do
    if timeout 25s adb shell uiautomator dump /sdcard/kamou-window.xml >/dev/null 2>&1 &&
       timeout 15s adb pull /sdcard/kamou-window.xml "$WINDOW_XML" >/dev/null 2>&1 &&
       test -s "$WINDOW_XML"; then
      return 0
    fi
    sleep 2
    attempt=$((attempt + 1))
  done
  return 1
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
if ! dump_ui; then
  echo "Impossible de lire l'écran Android après le démarrage de KAMOU VISION."
  dump_diagnostics
  exit 1
fi
if ! grep -q "KAMOU VISION" "$WINDOW_XML"; then
  echo "L'écran principal KAMOU VISION ne s'affiche pas."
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
  if ! dump_ui; then
    echo "Impossible de lire l'écran avant le test du bouton $label."
    dump_diagnostics
    exit 1
  fi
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

# Vérifier le parcours guidé qui était bloqué sur le téléphone :
# métier -> pays -> fermeture du dialogue et retour au fil.
adb shell am force-stop com.kamouvision.app
adb shell am start -W -n com.kamouvision.app/.MainActivity
sleep 4
if ! dump_ui; then
  echo "Impossible de lire l'accueil avant le test de recherche guidée."
  dump_diagnostics
  exit 1
fi

tap_text() {
  TARGET_TEXT="$1"
  # Toujours relire l'arbre après l'action précédente : une boîte de dialogue
  # peut se fermer entre deux taps et rendre l'ancien XML obsolète.
  sleep 1
  if ! dump_ui; then
    echo "Impossible d'actualiser l'écran avant le clic : $TARGET_TEXT"
    dump_diagnostics
    exit 1
  fi
  BOUNDS=$(python - "$WINDOW_XML" "$TARGET_TEXT" <<'PY'
import sys
import xml.etree.ElementTree as ET
root = ET.parse(sys.argv[1]).getroot()
target = sys.argv[2]
for node in root.iter("node"):
    if target.startswith("android:id/"):
        matches = node.attrib.get("resource-id") == target
    else:
        matches = (node.attrib.get("text", "").casefold() == target.casefold() or
                   node.attrib.get("content-desc", "").casefold() == target.casefold())
    if matches:
        print(node.attrib.get("bounds", ""))
        break
PY
)
  if [ -z "$BOUNDS" ]; then
    echo "Élément introuvable dans l'écran : $TARGET_TEXT"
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
  echo "Tap UI: $TARGET_TEXT at $1,$2"
  adb shell input tap "$1" "$2"
}

# La grille de raccourcis est sous le grand visuel d'accueil : la faire défiler
# avant de chercher le bouton, comme le ferait un utilisateur sur téléphone.
adb shell input swipe 540 1450 540 500 500
sleep 1
if ! dump_ui; then
  echo "Impossible de lire les raccourcis après défilement de l'accueil."
  dump_diagnostics
  exit 1
fi
tap_text "Emploi & métiers"
sleep 1
if ! dump_ui || ! grep -q "1 sur 2" "$WINDOW_XML"; then
  echo "Le premier écran de recherche guidée ne s'ouvre pas."
  dump_diagnostics
  exit 1
fi
tap_text "Bâtiment / maçonnerie"
sleep 1
if ! dump_ui || ! grep -q "2 sur 2" "$WINDOW_XML"; then
  echo "Le choix du métier n'ouvre pas l'écran de sélection du pays."
  dump_diagnostics
  exit 1
fi
tap_text "Tous les pays"
sleep 1
if ! dump_ui || ! grep -q "Recherche prête" "$WINDOW_XML" || ! grep -q "Rechercher" "$WINDOW_XML"; then
  echo "Le choix du pays ne présente pas de confirmation avec un bouton Rechercher."
  dump_diagnostics
  exit 1
fi
# Aucun filtre ne doit être appliqué avant l'action explicite de l'utilisateur.
sleep 1
tap_text "android:id/button1"
sleep 5
if ! dump_ui; then
  echo "L'interface ne répond plus après confirmation de la recherche."
  dump_diagnostics
  exit 1
fi
if grep -q "Recherche prête" "$WINDOW_XML" || grep -q "2 sur 2" "$WINDOW_XML"; then
  echo "Le dialogue de recherche reste ouvert après confirmation."
  dump_diagnostics
  exit 1
fi

# Vérifier la recherche d'emplois au Sénégal contre le vrai endpoint de production.
tap_text "Navigation: Accueil"
sleep 1
tap_text "Navigation: Menu"
sleep 1
if ! dump_ui || ! grep -q "Découvrir ensemble — Sénégal" "$WINDOW_XML"; then
  echo "Le menu inférieur n'a pas ouvert la liste; tentative via l'icône supérieure."
  adb logcat -d -s KAMOU_NAV:D KAMOU_MENU:D
  tap_text "Ouvrir le menu principal"
  sleep 1
fi
if ! dump_ui || ! grep -q "Découvrir ensemble — Sénégal" "$WINDOW_XML"; then
  echo "Le menu principal ne s'ouvre ni depuis la barre basse ni depuis l'icône supérieure."
  adb logcat -d -s KAMOU_NAV:D KAMOU_MENU:D
  dump_diagnostics
  exit 1
fi
tap_text "Découvrir ensemble — Sénégal"
sleep 1
if ! dump_ui || ! grep -q "DÉCOUVRIR ENSEMBLE" "$WINDOW_XML"; then
  echo "Le panneau Découvrir ensemble ne s'ouvre pas."
  dump_diagnostics
  exit 1
fi
tap_text "Je cherche un emploi"
sleep 1
if ! dump_ui || ! grep -q "Emplois dans tout le Sénégal" "$WINDOW_XML"; then
  echo "Le formulaire de recherche nationale ne s'ouvre pas."
  dump_diagnostics
  exit 1
fi
tap_text "android:id/button1"
sleep 4
if ! dump_ui || ! grep -Eq "Résultats au Sénégal|Annonces publiées" "$WINDOW_XML"; then
  echo "La recherche nationale n'a pas obtenu de réponse exploitable du serveur."
  dump_diagnostics
  exit 1
fi
# Fermer explicitement le résultat réseau (bouton positif), puis le panneau
# parent (bouton négatif). Le libellé seul peut sélectionner une autre fenêtre.
tap_text "android:id/button1"
sleep 1
if ! dump_ui || grep -Eq "Résultats au Sénégal|Annonces publiées" "$WINDOW_XML"; then
  echo "Le dialogue des résultats Sénégal reste ouvert après fermeture."
  dump_diagnostics
  exit 1
fi
if grep -q "DÉCOUVRIR ENSEMBLE" "$WINDOW_XML"; then
  tap_text "android:id/button2"
  sleep 1
fi
if ! dump_ui || grep -q "DÉCOUVRIR ENSEMBLE" "$WINDOW_XML"; then
  echo "Le panneau Découvrir ensemble reste ouvert après fermeture."
  dump_diagnostics
  exit 1
fi

# Vérifier le centre de formation et le filtre du catalogue.
tap_text "Navigation: Menu"
sleep 1
tap_text "Formation et informations"
sleep 1
if ! dump_ui || ! grep -q "Centre d'information KAMOU VISION" "$WINDOW_XML"; then
  echo "Le centre d'information ne s'ouvre pas."
  dump_diagnostics
  exit 1
fi
tap_text "7. Trouver une formation ou un apprentissage"
sleep 1
if ! dump_ui || ! grep -q "VOIR LES FORMATIONS" "$WINDOW_XML"; then
  echo "La fiche formation ne présente pas l'accès au catalogue."
  dump_diagnostics
  exit 1
fi
# Fermer la fiche une seule fois, puis attendre son retrait de l'arbre UI.
# Le dialogue peut se fermer avec un délai : ne jamais retaper un bouton disparu.
training_closed=0
if dump_ui && grep -q "7. Trouver une formation ou un apprentissage" "$WINDOW_XML"; then
  tap_text "android:id/button2"
fi
for attempt in 1 2 3 4 5 6; do
  sleep 1
  if dump_ui && ! grep -q "7. Trouver une formation ou un apprentissage" "$WINDOW_XML"; then
    training_closed=1
    break
  fi
done
if [ "$training_closed" -ne 1 ]; then
  adb shell input keyevent KEYCODE_BACK
  for attempt in 1 2 3 4 5 6; do
    sleep 1
    if dump_ui && ! grep -q "7. Trouver une formation ou un apprentissage" "$WINDOW_XML"; then
      training_closed=1
      break
    fi
  done
fi
if [ "$training_closed" -ne 1 ] || ! grep -q "Navigation: Menu" "$WINDOW_XML"; then
  echo "La fiche formation ne se ferme pas ou la navigation principale ne réapparaît pas."
  dump_diagnostics
  exit 1
fi

# Vérifier les guides par pays sans ouvrir de navigateur externe.
tap_text "Navigation: Menu"
sleep 1
tap_text "Mobilité et visas"
sleep 1
if ! dump_ui || ! grep -q "Guides officiels par pays" "$WINDOW_XML"; then
  echo "Les guides de mobilité ne s'ouvrent pas."
  dump_diagnostics
  exit 1
fi
tap_text "Rechercher un pays ou une région…"
adb shell input text "France"
sleep 1
# Le champ EditText contient aussi « France » : cibler uniquement la ligne
# de résultat Android, et non le premier texte identique dans la hiérarchie.
tap_text "android:id/text1"
sleep 1
if ! dump_ui || ! grep -q "Guide — France" "$WINDOW_XML"; then
  echo "La fiche officielle France ne s'ouvre pas depuis le catalogue."
  dump_diagnostics
  exit 1
fi
tap_text "Fermer"

# Vérifier l'outil de pré-vérification d'une offre.
tap_text "Navigation: Menu"
sleep 1
tap_text "Plus…"
sleep 1
tap_text "Vérifier une offre"
sleep 1
if ! dump_ui || ! grep -q "Pré-vérifier une offre" "$WINDOW_XML"; then
  echo "L'outil de pré-vérification d'offre ne s'ouvre pas."
  dump_diagnostics
  exit 1
fi
tap_text "Annuler"

# Vérifier les contrôles de confidentialité, de sauvegarde et les candidatures hors ligne.
tap_text "Navigation: Menu"
sleep 1
tap_text "Plus…"
sleep 1
tap_text "Confidentialité"
sleep 1
if ! dump_ui || ! grep -q "Confidentialité et données" "$WINDOW_XML"; then
  echo "Les informations de confidentialité ne s'ouvrent pas."
  dump_diagnostics
  exit 1
fi
tap_text "Fermer"
tap_text "Navigation: Menu"
sleep 1
tap_text "Plus…"
sleep 1
tap_text "Sauvegarde des données"
sleep 1
if ! dump_ui || ! grep -q "Sauvegarde locale" "$WINDOW_XML"; then
  echo "Les options de sauvegarde ne s'ouvrent pas."
  dump_diagnostics
  exit 1
fi
tap_text "Annuler"
tap_text "Navigation: Menu"
sleep 1
tap_text "Plus…"
sleep 1
tap_text "Candidatures préparées hors ligne"
sleep 1
if ! dump_ui || ! grep -q "Candidatures préparées hors ligne" "$WINDOW_XML"; then
  echo "L'espace des candidatures hors ligne ne s'ouvre pas."
  dump_diagnostics
  exit 1
fi
tap_text "Fermer"

# Vérifier les fonctions communautaires qui existent localement et leur transparence.
tap_text "Navigation: Groupes"
sleep 1
if ! dump_ui || ! grep -q "GROUPES COMMUNAUTAIRES" "$WINDOW_XML"; then
  echo "La navigation vers les groupes communautaires ne fonctionne pas."
  dump_diagnostics
  exit 1
fi
tap_text "Découvrir les groupes"
sleep 1
if ! dump_ui || ! grep -qi "adhésion publique" "$WINDOW_XML"; then
  echo "L'écran des groupes ne précise pas que l'adhésion en ligne n'est pas encore connectée."
  dump_diagnostics
  exit 1
fi
tap_text "Suivre ce groupe"
sleep 1
if ! dump_ui || ! grep -q "Suivi sur cet appareil" "$WINDOW_XML"; then
  echo "Le suivi local d'un groupe ne fonctionne pas."
  dump_diagnostics
  exit 1
fi
# Le bouton Fermer peut être hors de la zone visible du dialogue défilant.
adb shell input keyevent KEYCODE_BACK
sleep 1
if ! dump_ui || grep -q "Groupes KAMOU VISION" "$WINDOW_XML" || ! grep -q "Navigation: Vidéos" "$WINDOW_XML"; then
  echo "Le dialogue des groupes reste ouvert après Retour Android."
  dump_diagnostics
  exit 1
fi

# Vérifier que l'espace vidéo annonce clairement son état réel au lieu de simuler une lecture.
tap_text "Navigation: Vidéos"
sleep 1
if ! dump_ui || ! grep -q "ESPACE VIDÉOS" "$WINDOW_XML"; then
  echo "La navigation vers l'espace vidéos ne fonctionne pas."
  dump_diagnostics
  exit 1
fi
tap_text "Comprendre l'espace vidéos"
sleep 1
if ! dump_ui || ! grep -qi "service média" "$WINDOW_XML"; then
  echo "L'espace vidéos ne signale pas que le service média reste à connecter."
  dump_diagnostics
  exit 1
fi
tap_text "D'accord"

# Vérifier le centre de notifications.
tap_text "Navigation: Alertes"
sleep 1
if ! dump_ui || ! grep -q "Centre de notifications" "$WINDOW_XML"; then
  echo "Le centre de notifications ne s'ouvre pas."
  dump_diagnostics
  exit 1
fi
tap_text "Fermer"

# Vérifier la sauvegarde locale du profil après recréation de l'activité.
tap_text "Navigation: Menu"
sleep 1
if ! dump_ui || ! grep -q "Mon profil" "$WINDOW_XML"; then
  echo "Le menu principal ne présente pas l'accès au profil."
  dump_diagnostics
  exit 1
fi
tap_text "Mon profil"
sleep 1
if ! dump_ui || ! grep -q "Mon profil professionnel" "$WINDOW_XML"; then
  echo "L'éditeur de profil ne s'ouvre pas."
  dump_diagnostics
  exit 1
fi
tap_text "Nom et prénom"
adb shell input text "KAMOU_QA"
adb shell input keyevent KEYCODE_BACK
sleep 1
tap_text "android:id/button1"
sleep 3
tap_text "Navigation: Menu"
sleep 1
tap_text "Mon profil"
sleep 1
if ! dump_ui || ! grep -q "KAMOU_QA" "$WINDOW_XML"; then
  echo "Le profil enregistré n'est pas restauré après recréation de l'activité."
  dump_diagnostics
  exit 1
fi
tap_text "android:id/button2"

# Vérifier l'enregistrement et la relecture d'un brouillon employeur local.
tap_text "Navigation: Accueil"
sleep 1
adb shell input swipe 540 1450 540 500 500
sleep 1
if ! dump_ui; then
  echo "Impossible de lire les raccourcis avant le test des brouillons employeur."
  dump_diagnostics
  exit 1
fi
tap_text "Espace employeur"
sleep 1
if ! dump_ui || ! grep -q "Espace employeur" "$WINDOW_XML"; then
  echo "L'espace employeur ne s'ouvre pas."
  dump_diagnostics
  exit 1
fi
tap_text "Mes brouillons locaux"
sleep 1
if ! dump_ui; then
  echo "Le formulaire de brouillon employeur ne s'ouvre pas."
  dump_diagnostics
  exit 1
fi
tap_text "Nom de l'entreprise / employeur"
adb shell input text "KAMOU_TEST"
tap_text "Poste à pourvoir"
adb shell input text "Macon_test"
tap_text "Ville ou commune"
adb shell input text "Dakar"
adb shell input keyevent KEYCODE_BACK
sleep 1
tap_text "android:id/button1"
sleep 1
tap_text "Espace employeur"
sleep 1
tap_text "Mes brouillons locaux"
sleep 1
tap_text "Mes brouillons"
sleep 1
if ! dump_ui || ! grep -q "Macon_test" "$WINDOW_XML"; then
  echo "Le brouillon employeur enregistré n'est pas retrouvé."
  dump_diagnostics
  exit 1
fi
tap_text "Fermer"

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
