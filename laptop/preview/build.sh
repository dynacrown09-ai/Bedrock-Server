#!/bin/sh
# Compiles the laptop's desks and its screen (they need no Minecraft) with the preview and the tests
# into laptop/preview/out/classes. Needs a Java 25 compiler. Set JAVAC to choose one.
set -e
cd "$(dirname "$0")/.."
JAVAC="${JAVAC:-javac}"
rm -rf preview/out/classes
mkdir -p preview/out/classes
$JAVAC --release 25 -nowarn -d preview/out/classes \
  $(find src/main/java/com/dynacrown/dynalaptop/core src/client/java/com/dynacrown/dynalaptop/ui preview/src test -name '*.java')
cp preview/src/com/dynacrown/dynalaptop/preview/page.html preview/out/classes/com/dynacrown/dynalaptop/preview/
