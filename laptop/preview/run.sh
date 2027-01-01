#!/bin/sh
# Usage: laptop/preview/run.sh [serve [port]|test|link|shots]
#   serve  DynaOS in a browser, on port 8110 unless another is given
#   test   tries the desks and the screen without the game
#   link   tries the laptops beside the real Pocket Phone server (build the phone's preview first)
#   shots  writes pictures of the screen to laptop/docs
set -e
cd "$(dirname "$0")/.."
JAVA="${JAVA:-java}"
[ -d preview/out/classes ] || preview/build.sh
case "${1:-serve}" in
  serve) exec $JAVA -Djava.awt.headless=true -cp preview/out/classes com.dynacrown.dynalaptop.preview.PreviewServer "${2:-8110}" ;;
  test)  $JAVA -Djava.awt.headless=true -cp preview/out/classes com.dynacrown.dynalaptop.test.DeskTest ;;
  link)  [ -d preview/out/link ] || { echo "Build the Pocket Phone's classes first: preview/build.sh in the repository's root, then laptop/preview/build.sh" >&2; exit 2; }
         $JAVA -cp preview/out/classes:preview/out/link:../preview/out/classes com.dynacrown.dynalaptop.test.LinkTest ;;
  shots) $JAVA -Djava.awt.headless=true -cp preview/out/classes com.dynacrown.dynalaptop.preview.Shots docs ;;
  *) echo "unknown mode: $1" >&2; exit 2 ;;
esac
