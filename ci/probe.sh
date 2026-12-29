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
# Who turns the keyboard's text input on and off, and how.
echo "@@@@ text input: classes that speak of it"
echo "$CP" | tr ':' '\n' | while read -r jar; do
  case "$jar" in *.jar) ;; *) continue ;; esac
  unzip -l "$jar" 2>/dev/null | grep -q ' net/minecraft/client/Minecraft.class' || continue
  echo "jar: $(basename "$jar")"
  tmp=$(mktemp -d)
  (cd "$tmp" && unzip -q "$jar" 'com/mojang/blaze3d/platform/*' 'net/minecraft/client/*.class' 'net/minecraft/client/gui/*' 'net/minecraft/client/input/*' 2>/dev/null)
  found=$(grep -rlE "StartTextInput|StopTextInput|SetTextInputArea|TextInputActive" "$tmp" | sed "s#^$tmp/##; s#\.class\$##" | sort)
  echo "$found"
  for f in $found; do
    c=$(echo "$f" | tr '/' '.')
    echo "---- $c"
    javap -p -cp "$CP" "$c" 2>&1 | head -150
    echo "---- $c: where"
    javap -p -c -cp "$CP" "$c" 2>&1 | grep -nE "^  [a-z].*\(|TextInput|Ime|ime" | grep -B1 -E "TextInput|Ime|ime" | head -120
  done
  echo "---- classes whose names speak of text input or IME"
  unzip -l "$jar" | grep -iE "textinput|/ime|preedit|composition" | awk '{print $4}' | head -40
  echo "---- who calls them"
  grep -rlE "startTextInput|stopTextInput|setTextInput|TextInputArea|textInput|TextInputManager|ImeManager|preedit" "$tmp" | sed "s#^$tmp/##" | sort | head -60
  rm -rf "$tmp"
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
