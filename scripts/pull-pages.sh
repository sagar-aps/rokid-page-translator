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
        # Not "adb pull": the glasses' firmware closes adb's file-sync connection.
        "${adb[@]}" exec-out cat "$dir/$f" </dev/null >"pages/$f.part"
        size=$("${adb[@]}" shell stat -c %s "$dir/$f" </dev/null | tr -d '\r')
        if [ "$(stat -c %s "pages/$f.part")" != "$size" ]; then
            echo "incomplete copy of $f, run again" >&2
            exit 1
        fi
        mv "pages/$f.part" "pages/$f"
        new=$((new + 1))
    done
done
echo "$new new files, $(find pages -name 'page_*.jpg' | wc -l) photos in pages/"
