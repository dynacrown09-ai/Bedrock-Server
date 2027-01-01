#!/bin/sh
# Compiles the laptop's desks and its screen (they need no Minecraft) with the preview and the tests
# into laptop/preview/out/classes. Needs a Java 25 compiler. Set JAVAC to choose one.
set -e
cd "$(dirname "$0")/.."
JAVAC="${JAVAC:-javac}"
rm -rf preview/out/classes preview/out/link
mkdir -p preview/out/classes
$JAVAC --release 25 -nowarn -d preview/out/classes \
  $(find src/main/java/com/dynacrown/dynalaptop/core src/client/java/com/dynacrown/dynalaptop/ui preview/src test -name '*.java')
cp preview/src/com/dynacrown/dynalaptop/preview/page.html preview/out/classes/com/dynacrown/dynalaptop/preview/
# The laptops beside the real phones (the Pocket Phone mod's classes, built by preview/build.sh in the root): only where those are there.
if [ -d ../preview/out/classes/com/dynacrown/pocketphone/core ]; then
  $JAVAC --release 25 -nowarn -cp preview/out/classes:../preview/out/classes -d preview/out/link $(find test-link -name '*.java')
fi
