#!/usr/bin/env bash
# Temporary helper: prints the API of the Minecraft classes the mods talk to, and a few of the
# game's own resource files, so the code can be written against the exact game version.
set -u
CP=$(./gradlew -q printClientClasspath | grep '^CLIENT_CP=' | sed 's/^CLIENT_CP=//')
while IFS='|' read -r flags c p; do
  [ -z "$c" ] && continue
  echo "@@@@ $c $flags"
  javap -cp "$CP" $flags "$c" 2>&1 | grep -E "$p" | cut -c1-400
done < ci/probe.txt
for f in assets/minecraft/items/light.json assets/minecraft/items/white_bed.json assets/minecraft/items/filled_map.json data/minecraft/loot_table/blocks/bee_nest.json \
  data/minecraft/loot_table/blocks/white_shulker_box.json data/minecraft/loot_table/blocks/player_head.json data/minecraft/recipe/red_bed.json data/minecraft/recipe/dye_red_bed.json \
  data/minecraft/recipe/writable_book.json data/minecraft/recipe/red_banner.json data/minecraft/recipe/suspicious_stew_from_poppy.json data/minecraft/recipe/firework_rocket_simple.json \
  assets/minecraft/blockstates/redstone_lamp.json assets/minecraft/blockstates/lever.json; do
  echo "@@@@ $f"
  echo "$CP" | tr ':' '\n' | while read -r jar; do
    case "$jar" in *.jar) unzip -p "$jar" "$f" 2>/dev/null | head -c 5000 ;; esac
  done
  echo
done
echo "@@@@ folders"
echo "$CP" | tr ':' '\n' | while read -r jar; do
  case "$jar" in *.jar) unzip -l "$jar" 2>/dev/null | awk '{print $4}' | grep -E "^(net/minecraft/.*(Weather|WorldClock|MoonPhase|MapItem|MapId|Filterable|CustomData)[A-Za-z$]*\.class|data/minecraft/recipe/.*(dye_|suspicious|_from_).*bed.*\.json)" ;; esac
done | sort -u | head -80
exit 0
