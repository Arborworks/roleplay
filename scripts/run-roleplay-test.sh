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
# Server run 2 (same data): the cards survived; the card form (a game dialog) is answered like the game would and saved.
#   Then both bots are online at once (scripts/rp_bot.py): local chat with an inline *emote*, out of range, yell, hide and
#   show, back to server chat, a right-click on a player, a bird in flight, and a bird whose recipient leaves.
# Not covered here: how any of it looks on a real client's screen.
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
APID=""; BPID=""
on_exit() { # a failed run: keep the logs in ARBOR_FAIL_DIR (if set), then stop the server and WAIT, so nothing writes while the folder is deleted
  local rc=$?
  trap - EXIT
  if [ "$rc" != 0 ]; then
    if [ -n "$PID" ]; then  sleep 1; fi
    for f in bot*.log; do [ -f "$f" ] && { echo "---- $f (end)"; grep -v 'chat component' "$f" | tail -40; }; done >&2
    if [ -n "${ARBOR_FAIL_DIR:-}" ]; then mkdir -p "$ARBOR_FAIL_DIR" && cp -- *.log "$ARBOR_FAIL_DIR/" || true; fi
  fi
  local server="$PID"
  for p in "$APID" "$BPID"; do [ -z "$p" ] || kill "$p" 2>/dev/null || true; done
  arbor_cleanup
  [ -z "$server" ] || wait "$server" 2>/dev/null || true
  exit "$rc"
}
trap on_exit EXIT

echo "---- run 1"
start_server console.log
wait_for '1 mod(s) loaded' 60
wait_for 'loaded: /rp (card, who' 60
wait_for 'Done (' 240
bot AliceBot 9 "rp card"
expect 'chat component: .*"text": "Character card of AliceBot"' bot-AliceBot.log "a card was made on join"
expect 'chat component: .*"text": "defaultName"\}\], "text": "Name: "' bot-AliceBot.log "the default name"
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
expect 'chat component: .*"text": "Aldric"\}\], "text": "Name: "' bot-AliceBot.log "name shown"
expect 'chat component: .*"text": "33"\}\], "text": "Age: "' bot-AliceBot.log "age shown"
bot AliceBot 9 "rp whisper meet me at dawn"
expect 'got reply: .*0 other players heard you' bot-AliceBot.log "whisper heard by nobody"
wait_for '\[RP\] AliceBot as Aldric whispers: "meet me at dawn"' 10
bot AliceBot 9 "rp me bows deeply"
wait_for '\[RP\] AliceBot as Aldric bows deeply' 10
bot AliceBot 9 "rp roll 2d6+1"
expect 'chat component: .*"text": "Aldric rolled 2d6\+1: \[' bot-AliceBot.log "dice result"
bot AliceBot 9 "rp roll 101d6"
expect 'got reply: .*between 1 and 100 dice' bot-AliceBot.log "dice count bound"
bot AliceBot 9 "rp bird NobodyHere hello"
expect 'got reply: .*NobodyHere is not online' bot-AliceBot.log "bird to an offline player refused"
bot BobBot 9 "rp card"
expect 'chat component: .*"text": "Character card of BobBot"' bot-BobBot.log "BobBot has a card"
bot AliceBot 9 "rp who bobbot"
expect 'chat component: .*"text": "Character card of bobbot"' bot-AliceBot.log "lookup of an offline player"
bot AliceBot 9 "rp card set name BobBot"
expect 'got reply: .*That name belongs to another player' bot-AliceBot.log "another player's real name is refused as a character name"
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
expect 'chat component: .*"text": "Aldric"\}\], "text": "Name: "' bot-AliceBot.log "the name survived the crash"
expect 'chat component: .*"text": "Human"\}\], "text": "Race: "' bot-AliceBot.log "the race survived the crash"
# The card form is the game's own dialog; the vanilla-protocol bot reads it and answers like the game would (button 0 = Save).
python3 -I "$ARBOR_REPO/scripts/join_bot.py" "$PORT" AliceBot "$(bot_stay 16)" --dialog '--run=rp card edit' \
  '--answer-dialog=0:name=Aldric;race=Elf;subculture=Wood;age=34;gender=male;religion=Northism' > bot-AliceBot.log 2>&1 || true
cat bot-AliceBot.log
expect 'bot: dialog title=Character card' bot-AliceBot.log "the card form is shown as a dialog"
if [ "$(grep -c 'dialog: dropped an answer' console2.log)" != 0 ]; then echo "a dialog answer was dropped" >&2; exit 1; fi
wait_for 'AliceBot saved the card form' 10
bot AliceBot 9 "rp card"
expect 'chat component: .*"text": "Elf"\}\], "text": "Race: "' bot-AliceBot.log "the form's race was saved"
expect 'chat component: .*"text": "34"\}\], "text": "Age: "' bot-AliceBot.log "the form's age was saved"

echo "---- two players at once"
A=two-AliceBot.log; B=two-BobBot.log
say_console() { echo "$*" >&3; }
cue() { echo "## $1: ${*:2}"; say_console "tellraw $1 \"arbor-cue ${*:2}\""; }
await() { # regex file seconds what
  for _ in $(seq 1 $(( $3 * ${ARBOR_WAIT_SCALE:-3} ))); do grep -qE -- "$1" "$2" && return 0; sleep 1; done
  echo "missing: $4" >&2; tail -30 "$2" >&2; exit 1
}
never() { # regex file what (call it after a later message has arrived)
  if grep -qE -- "$1" "$2"; then echo "must not happen: $3" >&2; grep -E -- "$1" "$2" >&2; exit 1; fi
}
TWO=$(bot_stay 200)
ARBOR_REPO="$ARBOR_REPO" python3 -I "$HERE/scripts/rp_bot.py" "$PORT" AliceBot "$TWO" --events > "$A" 2>&1 & APID=$!
await 'bot: spawned' "$A" 30 "AliceBot is in the world"
ARBOR_REPO="$ARBOR_REPO" python3 -I "$HERE/scripts/rp_bot.py" "$PORT" BobBot "$TWO" --events > "$B" 2>&1 & BPID=$!
await 'bot: spawned' "$B" 30 "BobBot is in the world"
say_console "tp AliceBot 0 -60 0"; say_console "tp BobBot 5 -60 0"
await 'teleported to 5\.' "$B" 10 "BobBot stands 5 blocks away"

cue AliceBot cmd rp local
await 'now local roleplay chat' "$A" 10 "local channel on"
cue AliceBot say 'Hail *waves slowly* friend'
await 'chat component: .*"text": "Aldric: .{1,2}Hail friend.{1,2}"' "$B" 10 "BobBot hears local chat with the emote taken out"
await 'chat component: .*"text": "Aldric waves slowly"' "$B" 10 "BobBot sees the inline emote"
never 'player chat.*Hail' "$B" "the local line also went out as normal chat"

say_console "tp BobBot 40 -60 0"
await 'teleported to 40\.' "$B" 10 "BobBot stands 40 blocks away"
cue AliceBot say 'farawaywords'
await 'chat component: .*"text": "Aldric: .{1,2}farawaywords.{1,2}"' "$A" 10 "AliceBot sees their own line"
cue AliceBot cmd rp yell overhere
await 'chat component: .*"text": "Aldric yells: .{1,2}overhere.{1,2}"' "$B" 10 "a yell carries 40 blocks"
never 'farawaywords' "$B" "local chat heard 40 blocks away"

cue BobBot cmd rp hide
await 'Roleplay chat is hidden' "$B" 10 "BobBot hides roleplay chat"
cue AliceBot cmd rp yell hiddenwords
await 'chat component: .*"text": "Aldric yells: .{1,2}hiddenwords.{1,2}"' "$A" 10 "AliceBot yells to a hidden player"
cue BobBot cmd rp show
await 'Roleplay chat is shown again' "$B" 10 "BobBot shows roleplay chat"
cue AliceBot cmd rp yell shownwords
await 'chat component: .*"text": "Aldric yells: .{1,2}shownwords.{1,2}"' "$B" 10 "BobBot hears again"
never 'hiddenwords' "$B" "a hidden player got roleplay chat"

cue AliceBot cmd rp global
await 'server chat again' "$A" 10 "local channel off"
cue AliceBot say 'plainwords'
await 'player chat: .*plainwords' "$B" 10 "normal chat reaches everybody again"

say_console "tp BobBot 3 -60 0"
await 'teleported to 3\.' "$B" 10 "BobBot stands next to AliceBot"
sleep 3
cue BobBot click AliceBot
await 'chat component: .*"text": "Character card of AliceBot"' "$B" 10 "a right-click shows the card"
await 'chat component: .*"text": "Elf"\}\], "text": "Race: "' "$B" 10 "the clicked card has AliceBot's race"
never '"text": "\[Edit\]"' "$B" "the edit button on another player's card"

say_console "tp BobBot 200 -60 0"
await 'teleported to 200\.' "$B" 10 "BobBot stands 200 blocks away"
cue AliceBot cmd rp bird BobBot birdwords
await 'A bird takes your message to BobBot' "$A" 10 "the bird leaves"
cue AliceBot cmd rp bird BobBot secondbird
await 'still in the air' "$A" 10 "a second bird is refused"
never 'birdwords' "$B" "the bird arrived at once"
await 'chat component: .*birdwords.*"text": "A bird lands with a message from Aldric: "' "$B" 30 "the bird arrives"
await 'Your bird reached BobBot' "$A" 10 "AliceBot is told"
never 'secondbird' "$B" "the refused bird was delivered"

cue AliceBot cmd rp bird BobBot lostbird
for _ in $(seq 1 30); do [ "$(grep -c 'A bird takes your message' "$A")" -ge 2 ] && break; sleep 1; done
cue BobBot leave
await 'BobBot left the server. The message was not delivered' "$A" 20 "AliceBot is told the bird was lost"
never 'lostbird' "$B" "a lost bird was delivered"
cue AliceBot leave
wait "$APID" "$BPID" 2>/dev/null || true
stop_server
if grep -E 'threw|Exception' console2.log; then echo "an error is in the server log" >&2; exit 1; fi
grep -E 'roleplay|\[RP\]' console2.log | grep -v hooked | head -30
trap - EXIT
