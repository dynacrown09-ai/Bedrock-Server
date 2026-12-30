#!/bin/sh
# Usage: login/preview/run.sh [serve|shots|test] [port]
#   serve  the sign-in screen in a browser (default port 8090)
#   shots  writes pictures of the screen to login/docs
#   test   tries the gate and the screen without the game
set -e
cd "$(dirname "$0")/.."
JAVA="${JAVA:-java}"
[ -d preview/out/classes ] || preview/build.sh
case "${1:-serve}" in
  serve) exec $JAVA -Djava.awt.headless=true -cp preview/out/classes com.dynacrown.realmlogin.preview.PreviewServer "${2:-8090}" src/client/resources/assets/realmlogin/textures/gui/background.png ;;
  shots) $JAVA -Djava.awt.headless=true -cp preview/out/classes com.dynacrown.realmlogin.preview.Shots src/client/resources/assets/realmlogin/textures/gui/background.png docs ;;
  test)  $JAVA -Djava.awt.headless=true -cp preview/out/classes com.dynacrown.realmlogin.test.CoreTest ;;
  *) echo "unknown mode: $1" >&2; exit 2 ;;
esac
