#!/usr/bin/env bash
# Temporary helper: prints the API of the Minecraft classes the mod talks to,
# so the code can be written against the exact game version.
set -u
CP=$(./gradlew -q printClientClasspath | grep '^CLIENT_CP=' | sed 's/^CLIENT_CP=//')
while IFS='|' read -r flags c p; do
  [ -z "$c" ] && continue
  echo "@@@@ $c"
  if [ -n "$p" ]; then javap -cp "$CP" $flags "$c" 2>&1 | grep -iE "$p"; else javap -cp "$CP" $flags "$c" 2>&1; fi
done < ci/probe.txt
# Events and classes of the rendering side that carry a name worth knowing.
echo "@@@@ rendering: classes by name"
echo "$CP" | tr ':' '\n' | while read -r jar; do
  case "$jar" in *.jar) ;; *) continue ;; esac
  unzip -l "$jar" 2>/dev/null | awk '{print $4}' | grep -E "RenderEvents|RenderCallback|HudElement|rendering/v1/[A-Za-z]*\.class|blaze3d/(systems|textures|pipeline)/[A-Za-z]*\.class|client/renderer/(GameRenderer|ScreenEffectRenderer|PanoramaRenderer|RenderPipelines)[A-Za-z$]*\.class|gui/render/[A-Za-z]*\.class" | sed "s#^#$(basename "$jar"): #" | head -150
done
# How the game itself describes a plain item.
echo "@@@@ resources"
echo "$CP" | tr ':' '\n' | while read -r jar; do
  case "$jar" in *.jar) ;; *) continue ;; esac
  if unzip -l "$jar" 2>/dev/null | grep -q 'assets/minecraft/items/clock.json'; then
    echo "jar: $(basename "$jar")"
    for f in assets/minecraft/items/stick.json assets/minecraft/models/item/stick.json; do echo "-- $f"; unzip -p "$jar" "$f"; echo; done
    unzip -l "$jar" | grep -E 'assets/minecraft/(items|models/item|textures/item)/stick' 
    unzip -l "$jar" | grep -E 'pack.mcmeta|version.json'
    unzip -p "$jar" version.json 2>/dev/null | head -20
  fi
done
echo "$CP" | tr ':' '\n' | sed 's#.*/##' | grep -i 'fabric' | sort | head -80
exit 0
