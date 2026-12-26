#!/data/data/com.termux/files/usr/bin/bash
set -euo pipefail

# KAMOU VISION — environnement de compilation Android sur Termux.
# Basé sur Termux Studio (outil communautaire) : https://github.com/poordevcode/termux-android-studio
# Ne modifie pas les versions Gradle/AGP du projet.

if [ "$(uname -m)" != "aarch64" ]; then
  echo "Ce script nécessite Termux sur Android ARM64."
  exit 1
fi

pkg update -y
pkg install -y git curl wget unzip

TOOL_DIR="$HOME/termux-studio"
if [ -d "$TOOL_DIR/.git" ]; then
  git -C "$TOOL_DIR" pull --ff-only
else
  git clone https://github.com/poordevcode/termux-android-studio.git "$TOOL_DIR"
fi

bash "$TOOL_DIR/install.sh" -y
hash -r

if ! command -v studio >/dev/null 2>&1; then
  echo "Installation terminée mais la commande studio n'est pas dans le PATH."
  echo "Recharge le shell Termux puis relance ce script."
  exit 1
fi

studio doctor

echo
echo "Environnement Termux Studio installé et vérifié."
echo "Projet KAMOU VISION : ~/KAMOU_VISION"
echo "Depuis la racine du projet, lance : studio build"
