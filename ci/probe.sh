#!/usr/bin/env bash
# Temporary helper: prints the public API of the Minecraft classes the mod talks to,
# so the code can be written against the exact game version.
set -u
CP=$(./gradlew -q printClientClasspath | grep '^CLIENT_CP=' | sed 's/^CLIENT_CP=//')
echo "classpath entries: $(echo "$CP" | tr ':' '\n' | wc -l)"
echo "$CP" | tr ':' '\n' | grep -i minecraft
full() { echo "@@@@ $1"; javap -cp "$CP" -public "$1" 2>&1; }
part() { echo "@@@@ $1 (filtered: $2)"; javap -cp "$CP" -public "$1" 2>&1 | grep -iE "$2"; }
for c in $(cat ci/probe-full.txt); do full "$c"; done
while IFS='|' read -r c p; do [ -n "$c" ] && part "$c" "$p"; done < ci/probe-part.txt
MCJ=$(echo "$CP" | tr ':' '\n' | grep -i minecraft | grep -iv "fabric" )
for j in $MCJ; do
  for f in data/minecraft/recipe/clock.json assets/minecraft/items/stick.json assets/minecraft/models/item/stick.json; do
    if unzip -l "$j" "$f" >/dev/null 2>&1; then echo "@@@@ $f"; unzip -p "$j" "$f"; echo; fi
  done
done
exit 0
