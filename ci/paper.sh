#!/bin/bash
# Tries Dyna's Core, the phone and the sign-in on a real Paper server, with the real game as the player.
#
#   ci/paper.sh <minecraft version> <folder for logs>
#
# 1. Downloads Paper for that version and starts it with nothing but the plugin Dyna's Core.
# 2. Looks whether the first start made the folder dynacore/dyna_mod.
# 3. Puts the phone's jar into dyna_mod while the server runs, and waits until it is taken in.
# 4. Starts the game with the phone mod (the client game test), which joins the server and uses the phone.
# 5. Puts the sign-in's jar into dyna_mod beside the phone's, and waits until it is taken in.
# 6. Starts the game with the sign-in mod, which joins, is held, and signs in: with the mod's screen,
#    and as a game without the mod (the game's own dialog, and /login).
#
# The tests in the game type into the server's console by writing files into <server>/console.
set -u
MC="$1"
OUT="$2"
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
SERVER="$ROOT/paper-server"
AGENT="dynacrown-ci/1.0 (https://github.com/${GITHUB_REPOSITORY:-dynacrown09-ai/Bedrock-Server})"
mkdir -p "$OUT" "$SERVER/plugins" "$SERVER/console"
say() { echo "[paper] $*" | tee -a "$OUT/paper.log"; }

# ---------------------------------------------------------------- the server's jar
url=""
if curl -fsSL -A "$AGENT" "https://fill.papermc.io/v3/projects/paper/versions/$MC/builds" -o "$OUT/paper-builds.json"; then
	url="$(python3 - "$OUT/paper-builds.json" <<'PY'
import json, sys
builds = json.load(open(sys.argv[1]))
if isinstance(builds, dict):
    builds = builds.get("builds", [])
def link(b):
    d = (b.get("downloads") or {}).get("server:default") or {}
    return d.get("url", "")
stable = [b for b in builds if str(b.get("channel", "")).upper() == "STABLE" and link(b)]
pick = sorted(stable or [b for b in builds if link(b)], key=lambda b: b.get("id", b.get("build", 0)))
print(link(pick[-1]) if pick else "")
PY
)"
fi
if [ -z "$url" ] && curl -fsSL -A "$AGENT" "https://api.papermc.io/v2/projects/paper/versions/$MC/builds" -o "$OUT/paper-builds.json"; then
	url="$(python3 - "$OUT/paper-builds.json" "$MC" <<'PY'
import json, sys
builds = json.load(open(sys.argv[1])).get("builds", [])
if builds:
    b = builds[-1]
    print("https://api.papermc.io/v2/projects/paper/versions/%s/builds/%s/downloads/%s" % (sys.argv[2], b["build"], b["downloads"]["application"]["name"]))
PY
)"
fi
if [ -z "$url" ]; then
	say "No Paper for Minecraft $MC could be found to download."
	exit 3
fi
say "Paper: $url"
curl -fsSL -A "$AGENT" "$url" -o "$SERVER/paper.jar" || { say "Paper could not be downloaded."; exit 3; }

# ---------------------------------------------------------------- the server
PLUGIN="$(ls "$ROOT"/dynacore/build/libs/DynaCore-*.jar | head -n 1)"
MOD="$(ls "$ROOT"/build/libs/pocketphone-*+mc"$MC".jar | grep -v sources | head -n 1)"
LOGIN="$(ls "$ROOT"/login/build/libs/dynarealm-login-*+mc"$MC".jar | grep -v sources | head -n 1)"
say "plugin: $PLUGIN"
say "mod: $MOD"
say "sign-in: $LOGIN"
[ -f "$PLUGIN" ] && [ -f "$MOD" ] && [ -f "$LOGIN" ] || { say "The jars are not built."; exit 3; }
cp "$PLUGIN" "$SERVER/plugins/"
echo "eula=true" > "$SERVER/eula.txt"
cat > "$SERVER/server.properties" <<'PROPS'
online-mode=false
white-list=false
enforce-whitelist=false
server-port=25565
server-ip=127.0.0.1
level-type=minecraft\:flat
generate-structures=false
difficulty=peaceful
spawn-protection=0
view-distance=4
simulation-distance=4
max-players=4
enforce-secure-profile=false
motd=Dyna's Core test
PROPS

mkfifo "$SERVER/stdin"
( cd "$SERVER" && exec java -Xmx2G -Dcom.mojang.eula.agree=true -jar paper.jar nogui < stdin > "$OUT/paper-console.txt" 2>&1 ) &
SERVER_PID=$!
(
	exec 3> "$SERVER/stdin"
	while kill -0 "$SERVER_PID" 2>/dev/null; do
		for f in $(ls "$SERVER"/console/*.cmd 2>/dev/null | sort); do
			cat "$f" >&3
			rm -f "$f"
		done
		sleep 0.5
	done
) > /dev/null 2>&1 &
FEED_PID=$!

finish() {
	echo "stop" > "$SERVER/console/9999.cmd"
	for i in $(seq 1 60); do
		kill -0 "$SERVER_PID" 2>/dev/null || break
		sleep 1
	done
	kill -9 "$SERVER_PID" 2>/dev/null
	kill "$FEED_PID" 2>/dev/null
	cp "$SERVER/logs/latest.log" "$OUT/paper-server.log" 2>/dev/null
	cp "$SERVER/server.properties" "$OUT/paper-server.properties" 2>/dev/null
	( cd "$SERVER" && find dynacore -maxdepth 4 | sort ) > "$OUT/paper-folder.txt" 2>/dev/null
	cp "$SERVER/dynacore/config.properties" "$SERVER/dynacore/README.txt" "$OUT/" 2>/dev/null
	cp "$SERVER/dynacore/data/pocketphone/about.txt" "$OUT/paper-about.txt" 2>/dev/null
	cp "$SERVER/dynacore/data/realmlogin/settings.properties" "$OUT/paper-login-settings.properties" 2>/dev/null
}

waitlog() {
	# waitlog <seconds> <pattern>
	for i in $(seq 1 "$1"); do
		grep -Eq "$2" "$SERVER/logs/latest.log" 2>/dev/null && return 0
		kill -0 "$SERVER_PID" 2>/dev/null || return 1
		sleep 1
	done
	return 1
}

if ! waitlog 420 'Done \('; then
	say "The Paper server did not start."
	tail -n 60 "$OUT/paper-console.txt"
	finish
	exit 4
fi
say "The Paper server is up."
if [ -d "$SERVER/dynacore/dyna_mod" ]; then
	say "ok   the first start made the folder dynacore/dyna_mod"
else
	say "FAIL the first start made the folder dynacore/dyna_mod"
	tail -n 60 "$OUT/paper-console.txt"
	finish
	exit 5
fi

# A mod is put in while the server runs, the way its owner would.
cp "$MOD" "$SERVER/dynacore/dyna_mod/"
if waitlog 90 'Pocket Phone .*is running'; then
	say "ok   a jar put into dyna_mod while the server runs is taken in without a restart"
else
	say "FAIL a jar put into dyna_mod while the server runs is taken in without a restart"
	grep -i "dyna\|pocket" "$SERVER/logs/latest.log" | tail -n 40
	finish
	exit 6
fi
grep -i "dyna\|pocket" "$SERVER/logs/latest.log" | tail -n 30

# Anybody may come in: the game of the test has no account.
echo "whitelist off" > "$SERVER/console/0000.cmd"
sleep 3

# ---------------------------------------------------------------- the game
export POCKETPHONE_PAPER="127.0.0.1:25565"
export POCKETPHONE_PAPER_DIR="$SERVER"
cd "$ROOT"
./gradlew runClientGameTest --stacktrace > "$OUT/game.log" 2>&1
GAME=$?
[ "$GAME" = 0 ] || tail -n 80 "$OUT/game.log"
{
	grep '^\[paper\] \(ok\|FAIL\)' "$OUT/paper.log" | sed 's/^\[paper\] //'
	cat "$ROOT/build/run/clientGameTest/paper-test.txt" 2>/dev/null || echo "FAIL the game did not get as far as the test"
} > "$OUT/paper-test.txt"
cat "$OUT/paper-test.txt"

# ---------------------------------------------------------------- the sign-in, beside the phone
# A second mod is put in while the server runs. From here on everybody who joins is asked for a password.
LOGIN_GAME=1
if ! kill -0 "$SERVER_PID" 2>/dev/null; then
	say "FAIL the server was still up for the sign-in"
else
	cp "$LOGIN" "$SERVER/dynacore/dyna_mod/"
	if waitlog 90 'Dyna Realm sign-in .*is running'; then
		say "ok   the sign-in's jar, put into dyna_mod beside the phone's, is taken in without a restart"
		sleep 3
		export REALMLOGIN_PAPER="127.0.0.1:25565"
		export REALMLOGIN_PAPER_DIR="$SERVER"
		./gradlew -p login runClientGameTest --stacktrace > "$OUT/login-game.log" 2>&1
		LOGIN_GAME=$?
		[ "$LOGIN_GAME" = 0 ] || tail -n 80 "$OUT/login-game.log"
	else
		say "FAIL the sign-in's jar, put into dyna_mod beside the phone's, is taken in without a restart"
		grep -i "dyna\|realm" "$SERVER/logs/latest.log" | tail -n 40
	fi
fi
finish
{
	grep '^\[paper\] \(ok\|FAIL\).*sign-in' "$OUT/paper.log" | sed 's/^\[paper\] //'
	cat "$ROOT/login/build/run/clientGameTest/paper-login-test.txt" 2>/dev/null || echo "FAIL the game did not get as far as the sign-in's test"
} > "$OUT/paper-login-test.txt"
cat "$OUT/paper-login-test.txt"
grep -i "dyna\|pocket\|realm" "$OUT/paper-server.log" | tail -n 80
[ "$GAME" = 0 ] && [ "$LOGIN_GAME" = 0 ] && ! grep -q '^FAIL' "$OUT/paper-test.txt" && ! grep -q '^FAIL' "$OUT/paper-login-test.txt"
