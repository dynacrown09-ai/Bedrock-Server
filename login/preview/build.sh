#!/bin/sh
# Compiles the sign-in screen (it needs no Minecraft) with the preview and the tests into login/preview/out/classes.
# Needs a Java 25 compiler. Set JAVAC to choose one, for example JAVAC="java -jar ecj.jar".
set -e
cd "$(dirname "$0")/.."
JAVAC="${JAVAC:-javac}"
rm -rf preview/out/classes
mkdir -p preview/out/classes
$JAVAC --release 25 -nowarn -d preview/out/classes \
  $(find src/main/java/com/dynacrown/realmlogin/core src/client/java/com/dynacrown/realmlogin/ui preview/src test -name '*.java')
cp preview/src/com/dynacrown/realmlogin/preview/page.html preview/out/classes/com/dynacrown/realmlogin/preview/
