#!/usr/bin/env bash
# Starts a real Minecraft server with Fabric, with Fabric API and ONE more jar in its mods folder:
# Dyna's Device Mod. Then it looks whether the phone and the laptop are both there.
#
#     device/smoke.sh <the device jar> <minecraft version> <fabric api version> [folder for the report]
#
# It needs the internet (the server and Fabric are fetched) and Java 25.
set -u
JAR="$1"; MC="$2"; FAPI="$3"; OUT="${4:-$(pwd)/device/build/smoke}"
HERE="$(cd "$(dirname "$0")" && pwd)"
LOADER="$(grep '^loader_version=' "$HERE/../gradle.properties" | cut -d= -f2)"
RUN="$(mktemp -d)"
mkdir -p "$OUT" "$RUN/mods"
REPORT="$OUT/device-test.txt"
: > "$REPORT"
failed=0
ok()   { echo "ok   $1" | tee -a "$REPORT"; }
fail() { echo "FAIL $1" | tee -a "$REPORT"; failed=$((failed + 1)); }
finish() {
	if [ "$failed" = 0 ]; then echo "all passed" | tee -a "$REPORT"; else echo "$failed failed" | tee -a "$REPORT"; fi
	cp "$RUN/server.log" "$OUT/device-server.log" 2>/dev/null || true
	[ "$failed" = 0 ]
	exit $?
}

fetch() { curl -fsSL --retry 4 --retry-delay 3 -o "$2" "$1"; }

# Fabric's own server starter for this version of the game and this loader.
INSTALLER="$(curl -fsSL --retry 4 https://meta.fabricmc.net/v2/versions/installer | python3 -c 'import json,sys; print(json.load(sys.stdin)[0]["version"])' 2>/dev/null || true)"
START=""
if [ -n "$INSTALLER" ] && fetch "https://meta.fabricmc.net/v2/versions/loader/$MC/$LOADER/$INSTALLER/server/jar" "$RUN/fabric-server.jar"; then
	START="fabric-server.jar"
elif [ -n "$INSTALLER" ] && fetch "https://maven.fabricmc.net/net/fabricmc/fabric-installer/$INSTALLER/fabric-installer-$INSTALLER.jar" "$RUN/installer.jar" \
		&& (cd "$RUN" && java -jar installer.jar server -mcversion "$MC" -loader "$LOADER" -downloadMinecraft -dir . >> "$RUN/install.log" 2>&1); then
	START="fabric-server-launch.jar"
fi
if [ -z "$START" ]; then
	cat "$RUN/install.log" 2>/dev/null | tail -n 20
	fail "Fabric's server for Minecraft $MC could not be fetched (installer \"$INSTALLER\", loader $LOADER)"
	finish
fi
if ! fetch "https://maven.fabricmc.net/net/fabricmc/fabric-api/fabric-api/$FAPI/fabric-api-$FAPI.jar" "$RUN/mods/fabric-api-$FAPI.jar"; then
	fail "Fabric API $FAPI could not be fetched"
	finish
fi
cp "$JAR" "$RUN/mods/"
echo "     in the mods folder: $(ls "$RUN/mods" | tr '\n' ' ')" | tee -a "$REPORT"

cd "$RUN"
echo "eula=true" > eula.txt
cat > server.properties <<'PROPS'
online-mode=false
server-port=25611
level-type=minecraft\:flat
generate-structures=false
view-distance=4
simulation-distance=4
max-tick-time=-1
sync-chunk-writes=false
PROPS
mkfifo console
java -Xmx2G -jar "$START" nogui < console > server.log 2>&1 &
SERVER=$!
exec 3> console

started=0
for i in $(seq 1 240); do
	if grep -q 'Done (' server.log; then started=1; break; fi
	if ! kill -0 "$SERVER" 2>/dev/null; then break; fi
	sleep 2
done
if [ "$started" = 1 ]; then
	ok "a real server with Fabric starts with the one jar ($(grep -o 'Done ([^)]*)' server.log | head -n 1))"
else
	tail -n 60 server.log
	fail "the server did not start with the one jar"
	exec 3>&-
	kill "$SERVER" 2>/dev/null
	finish
fi

# What Fabric says it loaded.
for mod in dynadevice pocketphone dynalaptop; do
	line="$(grep -m 1 -E -- "- $mod " server.log | sed 's/^.*- //')"
	if [ -n "$line" ]; then ok "Fabric loaded $line"; else fail "Fabric did not load $mod"; fi
done

# Does the game know their things? "clear" reads the item's name before it looks for players:
# a name the game does not know is refused with the name in the answer, a known one is not.
before=$(wc -l < server.log)
echo "clear @a dynadevice:nothing" >&3
echo "clear @a pocketphone:phone" >&3
echo "clear @a dynalaptop:laptop" >&3
echo "clear @a dynalaptop:router" >&3
sleep 6
echo "stop" >&3
exec 3>&-
for i in $(seq 1 60); do kill -0 "$SERVER" 2>/dev/null || break; sleep 2; done
kill "$SERVER" 2>/dev/null && fail "the server did not stop when told" || ok "the server stops when told"
tail -n +"$((before + 1))" server.log > answers.log
sed 's/^/     | /' answers.log | head -n 30
if grep -q 'dynadevice:nothing' answers.log; then
	ok "the game refuses an item that is not there (so this check can fail)"
else
	fail "the game did not refuse \"dynadevice:nothing\": this check proves nothing"
fi
for item in pocketphone:phone dynalaptop:laptop dynalaptop:router; do
	if grep -q "$item" answers.log; then fail "the game does not know $item"; else ok "the game knows $item"; fi
done
finish
