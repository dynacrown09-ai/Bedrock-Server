#!/bin/sh
# Tries Dyna's Core without a server: the folders, the mods in dyna_mod, their channels, the
# relay and the textures. Needs a Java 25 compiler. Set JAVAC and JAVA to choose them, for
# example JAVAC="java -jar ecj.jar".
set -e
cd "$(dirname "$0")/.."
JAVAC="${JAVAC:-javac}"
JAVA="${JAVA:-java}"
rm -rf test/out
mkdir -p test/out/main test/out/mod test/out/test
$JAVAC --release 25 -nowarn -d test/out/main $(find src/main/java/com/dynacrown/dynacore/api src/main/java/com/dynacrown/dynacore/core -name '*.java')
# The sample mod is compiled apart: the test puts it into a jar, and Dyna's Core has to find it there.
$JAVAC --release 25 -nowarn -cp test/out/main -d test/out/mod $(find test/mod -name '*.java')
$JAVAC --release 25 -nowarn -cp test/out/main -d test/out/test $(find test/src -name '*.java')
$JAVA -cp test/out/main:test/out/test com.dynacrown.dynacore.test.CoreTest test/out/mod
