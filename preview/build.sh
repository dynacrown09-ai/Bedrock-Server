#!/bin/sh
# Compiles the phone UI (it needs no Minecraft) together with the preview tools into preview/out/classes.
# Needs a Java 25 compiler. Set JAVAC to choose one, for example JAVAC="java -jar ecj.jar".
set -e
cd "$(dirname "$0")/.."
JAVAC="${JAVAC:-javac}"
rm -rf preview/out/classes
mkdir -p preview/out/classes
$JAVAC --release 25 -nowarn -d preview/out/classes \
  $(find src/main/java/com/dynacrown/pocketphone/core src/client/java/com/dynacrown/pocketphone/phone preview/src -name '*.java')
cp preview/src/com/dynacrown/pocketphone/preview/page.html preview/out/classes/com/dynacrown/pocketphone/preview/
