#!/bin/sh
# Usage: laptop/preview/run.sh [test|shots]
#   test   tries the desks and the screen without the game
#   shots  writes pictures of the screen to laptop/docs
set -e
cd "$(dirname "$0")/.."
JAVA="${JAVA:-java}"
[ -d preview/out/classes ] || preview/build.sh
case "${1:-test}" in
  test)  $JAVA -Djava.awt.headless=true -cp preview/out/classes com.dynacrown.dynalaptop.test.DeskTest ;;
  shots) $JAVA -Djava.awt.headless=true -cp preview/out/classes com.dynacrown.dynalaptop.preview.Shots docs ;;
  *) echo "unknown mode: $1" >&2; exit 2 ;;
esac
