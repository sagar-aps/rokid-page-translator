#!/usr/bin/env bash
# Copies new page photos and their reading records from the connected glasses into pages/ (ignored by git).
# Usage: scripts/pull-pages.sh [adb serial, e.g. 192.168.1.50:41234]
set -euo pipefail
cd "$(dirname "$0")/.."
adb=(adb); [ $# -gt 0 ] && adb=(adb -s "$1")
"${adb[@]}" get-state >/dev/null
mkdir -p pages
new=0
for dir in /sdcard/DCIM/Camera /sdcard/Android/data/com.sagar.pagetranslator/files/pages; do
    files=$("${adb[@]}" shell "ls $dir" | tr -d '\r' | grep '^page_' || true)
    for f in $files; do
        [ -e "pages/$f" ] && continue
        "${adb[@]}" pull -q "$dir/$f" "pages/$f" </dev/null
        new=$((new + 1))
    done
done
echo "$new new files, $(find pages -name 'page_*.jpg' | wc -l) photos in pages/"
