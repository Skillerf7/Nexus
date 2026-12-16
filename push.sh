#!/usr/bin/env bash
# NEXUS -> GitHub in einem Befehl (Termux).
# Nutzung:   ./push.sh                      (Standard-Repo unten)
#            ./push.sh <repo-url>           (anderes Repo)
#            ./push.sh <repo-url> force     (Remote überschreiben, z.B. wenn es schon einen Initial-Commit hat)
# Der Push auf "main" startet automatisch den Workflow "Build NEXUS Debug APK".
set -euo pipefail
cd "$(dirname "$0")"

REPO="${1:-https://github.com/Skillerf7/Nexus.git}"
FORCE="${2:-}"

command -v git >/dev/null || { echo "git fehlt:  pkg install git"; exit 1; }

# Repo anlegen, falls noch keins da ist
if [ ! -d .git ]; then
  git init -q
fi
git checkout -q -B main

# Commit-Identität nur lokal setzen, falls noch nichts konfiguriert ist
git config user.name  >/dev/null || git config user.name  "Skillerf7"
git config user.email >/dev/null || git config user.email "skillerf7@users.noreply.github.com"

chmod +x gradlew
git add -A
git update-index --chmod=+x gradlew

if git diff --cached --quiet; then
  echo "Keine Änderungen zum Committen."
else
  git commit -q -m "NEXUS: Update $(date '+%Y-%m-%d %H:%M')"
fi

git remote remove origin 2>/dev/null || true
git remote add origin "$REPO"

if [ "$FORCE" = "force" ]; then
  git push -u --force origin main
else
  git push -u origin main || {
    echo
    echo "Push fehlgeschlagen. Häufige Gründe:"
    echo " - Repo existiert nicht -> erst auf github.com leer anlegen"
    echo " - Login: Benutzername + Personal Access Token (statt Passwort) verwenden"
    echo " - Repo hat schon Commits -> ./push.sh $REPO force"
    exit 1
  }
fi

BASE="${REPO%.git}"
echo
echo "Hochgeladen. Build läuft hier: $BASE/actions"
