#!/usr/bin/env bash
# Proves roleplay on a real 26.3 server with the arbor agent and arbor's scripted client (join_bot.py).
#
#   JAVA_HOME=<jdk 25> MC_SERVER_JAR=<official server.jar> ARBOR_REPO=<arbor checkout> \
#     ARBOR_SERVER_DIR=<empty folder with the accepted eula.txt> scripts/run-roleplay-test.sh
#
# Server run 1: AliceBot joins (a card is made), sets her name, race and age, views her card, whispers (nobody
#   near), emotes, rolls dice, and tries a bird to a player who is not online. BobBot joins (his card is made).
#   AliceBot looks BobBot up, then changes her name again inside the cooldown (refused). The server is KILLED
#   (kill -9, its own PID): a crash.
# Server run 2 (same data): the cards survived; the card form (a game dialog) is answered like the game would.
# Not covered here (the scripted client has one command per session and no second player in range at once):
#   local chat with the channel switched, inline *emotes*, hide/show, a bird in flight, right-click card view.
#   Those need two real clients.
# Loopback only (127.0.0.1), offline mode; the server is stopped by its own PID every time.
set -euo pipefail
HERE="$(cd "$(dirname "$0")/.." && pwd)"
: "${JAVA_HOME:?set JAVA_HOME to a JDK 25}"
: "${MC_SERVER_JAR:?set MC_SERVER_JAR to the official server jar}"
: "${ARBOR_SERVER_DIR:?set ARBOR_SERVER_DIR to the test server folder}"
if [ -z "${ARBOR_REPO:-}" ]; then ARBOR_REPO="$HERE/../arbor"; [ -d "$ARBOR_REPO" ] || ARBOR_REPO="$HERE/../mc-arbor"; fi
ARBOR_REPO="$(cd "$ARBOR_REPO" && pwd)"
DIR="$ARBOR_SERVER_DIR"
PORT="${ARBOR_PORT:-25741}"
source "$ARBOR_REPO/scripts/test-server-lib.sh"

arbor_port_free "$PORT" || { echo "port $PORT is in use; set ARBOR_PORT" >&2; exit 1; }
arbor_prepare_dir "$DIR" "$PORT" 1
rm -f "$DIR"/mods/*.jar
cp "$HERE/build/libs/roleplay.jar" "$DIR/mods/"

export ARBOR_AGENT="$ARBOR_REPO/build/jars/arbor-agent.jar"
bot() { # name seconds "command": the bot joins, runs one command, leaves (output printed and kept)
  python3 -I "$ARBOR_REPO/scripts/join_bot.py" "$PORT" "$1" "$2" "--run=$3" > "bot-$1.log" 2>&1 || true
  echo "## $1: /$3"; cat "bot-$1.log"; sleep 5
}
cd "$DIR"
trap arbor_cleanup EXIT

echo "---- run 1"
start_server console.log
wait_for '1 mod(s) loaded' 60
wait_for 'loaded: /rp (card, who' 60
wait_for 'Done (' 240
bot AliceBot 9 "rp card"
expect 'got reply: .*Character card of AliceBot' bot-AliceBot.log "a card was made on join"
expect 'got reply: .*defaultName' bot-AliceBot.log "the default name"
wait_for 'made a character card for AliceBot' 10
bot AliceBot 9 "rp card set name Aldric"
expect 'got reply: .*Your name is set' bot-AliceBot.log "name set"
bot AliceBot 9 "rp card set race Human"
expect 'got reply: .*Your race is set' bot-AliceBot.log "race set"
bot AliceBot 9 "rp card set age abc"
expect 'got reply: .*age must be a whole number' bot-AliceBot.log "bad age refused"
bot AliceBot 9 "rp card set age 33"
expect 'got reply: .*Your age is set' bot-AliceBot.log "age set"
bot AliceBot 9 "rp card"
expect 'got reply: .*Name: Aldric' bot-AliceBot.log "name shown"
expect 'got reply: .*Age: 33' bot-AliceBot.log "age shown"
bot AliceBot 9 "rp whisper meet me at dawn"
expect 'got reply: .*0 other players heard you' bot-AliceBot.log "whisper heard by nobody"
wait_for '\[RP\] AliceBot as Aldric whispers: "meet me at dawn"' 10
bot AliceBot 9 "rp me bows deeply"
wait_for '\[RP\] AliceBot as Aldric bows deeply' 10
bot AliceBot 9 "rp roll 2d6+1"
expect 'got reply: .*Aldric rolled 2d6\+1: \[' bot-AliceBot.log "dice result"
bot AliceBot 9 "rp roll 101d6"
expect 'got reply: .*between 1 and 100 dice' bot-AliceBot.log "dice count bound"
bot AliceBot 9 "rp bird NobodyHere hello"
expect 'got reply: .*NobodyHere is not online' bot-AliceBot.log "bird to an offline player refused"
bot BobBot 9 "rp card"
expect 'got reply: .*Character card of BobBot' bot-BobBot.log "BobBot has a card"
bot AliceBot 9 "rp who bobbot"
expect 'got reply: .*Character card of bobbot' bot-AliceBot.log "lookup of an offline player"
bot AliceBot 9 "rp who Nobody"
expect 'got reply: .*No player called Nobody' bot-AliceBot.log "unknown player"
bot AliceBot 9 "rp card set name Aldwin"
expect 'got reply: .*change your name again in' bot-AliceBot.log "name cooldown"
bot AliceBot 9 "rp help"
expect 'got reply: .*Roleplay: everything starts with /rp' bot-AliceBot.log "help"
echo "kill -9 $PID (a crash, no clean save)"
kill -9 "$PID"; wait "$PID" 2>/dev/null || true
exec 3>&-; rm -f console.in; PID=""
find arbor-data -type f | sort

echo "---- run 2: same data after the crash"
start_server console2.log
wait_for 'Done (' 240
bot AliceBot 9 "rp card"
expect 'got reply: .*Name: Aldric' bot-AliceBot.log "the name survived the crash"
expect 'got reply: .*Race: Human' bot-AliceBot.log "the race survived the crash"
# The card form is the game's own dialog; the vanilla-protocol bot reads it and answers like the game would (button 0 = Save).
python3 -I "$ARBOR_REPO/scripts/join_bot.py" "$PORT" AliceBot 16 --dialog '--run=rp card edit' \
  '--answer-dialog=0:race=Elf;religion=Northism' > bot-AliceBot.log 2>&1 || true
cat bot-AliceBot.log
expect 'bot: dialog title=Character card' bot-AliceBot.log "the card form is shown as a dialog"
if [ "$(grep -c 'dialog: dropped an answer' console2.log)" != 0 ]; then echo "a dialog answer was dropped" >&2; exit 1; fi
stop_server
grep -E 'roleplay|\[RP\]' console2.log | grep -v hooked | head -30
trap - EXIT
