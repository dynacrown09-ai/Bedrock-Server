#!/bin/sh
# Usage: preview/run.sh [shots|serve] [port]
#   shots  writes a PNG of every screen to preview/out and updates docs/preview.png
#   serve  starts the interactive preview (default port 8080)
set -e
cd "$(dirname "$0")/.."
JAVA="${JAVA:-java}"
[ -d preview/out/classes ] || preview/build.sh
case "${1:-serve}" in
  shots)
    $JAVA -Djava.awt.headless=true -cp preview/out/classes com.dynacrown.pocketphone.preview.Shots preview/out
    mkdir -p docs && cp preview/out/overview.png docs/preview.png ;;
  serve)
    exec $JAVA -Djava.awt.headless=true -cp preview/out/classes com.dynacrown.pocketphone.preview.PreviewServer "${2:-8080}" ;;
  *) echo "unknown mode: $1" >&2; exit 2 ;;
esac
