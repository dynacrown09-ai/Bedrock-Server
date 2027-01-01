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
for f in assets/minecraft/blockstates/lectern.json assets/minecraft/blockstates/anvil.json assets/minecraft/blockstates/oak_trapdoor.json \
  assets/minecraft/models/block/lectern.json assets/minecraft/models/block/anvil.json assets/minecraft/models/block/block.json \
  assets/minecraft/models/block/template_trapdoor_open.json assets/minecraft/models/block/thin_block.json \
  assets/minecraft/items/lectern.json assets/minecraft/items/anvil.json assets/minecraft/models/item/lectern.json \
  data/minecraft/loot_table/blocks/lectern.json data/minecraft/loot_table/blocks/anvil.json data/minecraft/recipe/lectern.json data/minecraft/recipe/anvil.json \
  data/minecraft/recipe/comparator.json data/minecraft/advancement/recipes/redstone/lectern.json data/minecraft/tags/block/mineable/pickaxe.json; do
  echo "@@@@ $f"
  echo "$CP" | tr ':' '\n' | while read -r jar; do
    case "$jar" in *.jar) unzip -p "$jar" "$f" 2>/dev/null | head -c 6000 ;; esac
  done
  echo
done
echo "@@@@ folders"
echo "$CP" | tr ':' '\n' | while read -r jar; do
  case "$jar" in *.jar) unzip -l "$jar" 2>/dev/null | awk '{print $4}' | grep -E "^(data/minecraft/(tags/block/mineable|loot_table/blocks/lec|recipe/lec|advancement/recipes/redstone/lec)|assets/minecraft/(items|blockstates|models/block)/lec)" ;; esac
done | sort -u
exit 0
