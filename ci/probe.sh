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
exit 0
