# Roleplay

Character cards, local roleplay chat, emotes, dice and messenger birds for [Arbor](https://github.com/Arborworks/arbor) (Minecraft 26.3).
A port of the Medieval Roleplay Engine plugin by Daniel Stephenson and the Dan's Plugins contributors (<https://github.com/Dans-Plugins/Medieval-Roleplay-Engine>),
written from that plugin's documentation only. Players need no mod: every feature works by command on an unmodified client.

## Install

1. Install Arbor 0.8.0 or newer on the server.
2. Put `roleplay.jar` in the server's `mods/` folder and start the server.

No data from the old plugin is imported in this version; cards start from the defaults.

## Commands

Everything is under `/rp`. A command without arguments (`/rp`, `/rp help`) lists them.

| Command | What it does |
|---|---|
| `/rp card` | Shows your character card (name, race, subculture, age, gender, religion). A card is made on first join. |
| `/rp card set <field> <value>` | Sets one field. Names cannot be changed more often than `changeNameCooldown`, and cannot be the real name of another player who has joined this server; the age is a whole number from 0 to 10000. |
| `/rp card edit` | Opens the card as a game dialog (form) with all six fields. |
| `/rp who <player>` | Shows another player's card; the player may be offline if they have joined before. |
| Right-click a player | Shows their card, at most once every 2 seconds per viewer (config `rightClickToViewCard`). |
| `/rp local` / `/rp global` | Normal chat becomes local roleplay chat / goes back to server chat. |
| `/rp hide` / `/rp show` | Hides or shows incoming roleplay chat (whispers, yells, emotes, dice and bird notices too). Hidden players cannot talk in local chat. |
| `/rp whisper <text>` | One whisper (radius 2); tells you how many others heard it. |
| `/rp yell <text>` | One yell (radius 50). |
| `/rp me <action>` | One emote (radius 25). |
| `/rp ooc <text>` | One local out-of-character message (radius 25, not hidden by `/rp hide`). |
| `/rp roll [dice]` | Dice: `20`, `d20`, `2d6`, `1d20+5`, `3d8-2`; no argument rolls a d20. Up to 100 dice, d10000, modifier of at most 10000. Shown within 25 blocks. |
| `/rp bird <player> <text>` | A messenger bird: one in flight per sender, both players online in the same dimension, takes distance / `birdSpeed` seconds, at least 3. A bird already in the air still lands when its sender leaves; it is lost when the recipient leaves or the server stops. Players near the recipient are told a bird landed, not what it said. |

While in local chat, text between asterisks is sent as an emote: `*draws his sword* Stand back!` is delivered as `Name: "Stand back!"`
(local radius) and then `Name draws his sword` (emote radius). Only the first pair counts; a later identical pair is removed too.

Until a character name is set, roleplay lines use the player's own name.

Radii only count players in the same dimension. Roleplay chat that is delivered to nearby players is also written to the server log
(`[RP]`, and `[OOC]` for out-of-character), when `logChat` is on. That includes whispers and the text of delivered birds, so server staff can read them.

Permission nodes (default: everyone; set them in `config/arbor-permissions.properties`): `roleplay.card.lookup`, `roleplay.card.edit`,
`roleplay.chat`, `roleplay.roll`, `roleplay.bird`.

## Config

`config/roleplay.properties`, written with defaults on first start; a change is picked up when Arbor reloads the config.

| Key | Default | Meaning |
|---|---|---|
| `localChatRadius` | 25 | Local roleplay chat, blocks (1 to 1000, as all radii) |
| `whisperChatRadius` | 2 | Whispers |
| `yellChatRadius` | 50 | Yells |
| `emoteRadius` | 25 | Emotes, also inline `*emotes*` |
| `localOOCChatRadius` | 25 | `/rp ooc` |
| `changeNameCooldown` | 300 | Seconds between name changes (0 to 86400) |
| `rightClickToViewCard` | true | Right-click a player to see their card |
| `chatFeaturesEnabled` | true | false: the chat commands refuse, and normal chat is no longer rerouted; `/rp roll` and `/rp bird` keep working |
| `birdSpeed` | 20 | Blocks per second (at most 10000); below 1 no bird can be sent |
| `logChat` | true | Write delivered roleplay chat to the server log |
| `maxMessageLength` | 256 | Longest chat, bird or emote text (1 to 1000); longer text is cut |
| `localChatColor`, `whisperChatColor`, `yellChatColor`, `emoteColor`, `localOOCChatColor` | gray, blue, red, gray, gray | The 16 game colour names or `#rrggbb`; anything else means the default |

## Local chat, signed chat and other mods

Local chat cancels the player's message in Arbor's `onBeforeChat` and sends it by hand to the players in range (see `docs/arbor-api-gaps.md`
for the details and the limits). In short: signed chat is no problem (the game checks the signature before the cancel, and the lines are
system messages), but local lines are not signed or reportable as chat; a message another mod already cancelled is left alone; and a mod that
runs after this one and does not check `isCancelled()` still sees the message. A player who loses `roleplay.chat` while in local chat is put back in
server chat; the line they were sending is not sent to anybody, and they are told so.

## What differs from the plugin

- One command root, `/rp`, with subcommands; the plugin's separate commands and aliases (`/card`, `/local`, `/me`, `/roll`, `/bird` and so on) do not exist.
- Left out for now: placeholders, Medieval Factions integration, the `/title` book command, `/rpconfig` (use the config file), card force-save and force-load,
  hiding of out-of-character chat, usage reporting (the mod sends nothing anywhere).
- A bird cannot be sent to yourself. Channel and hide state are kept in memory only and reset when a player leaves.
- Permission nodes are `roleplay.*`, not `rp.*`, and fewer.
- No data is imported from the plugin.

## Data and removal

Cards are kept in Arbor's per-player side files (`arbor-data/roleplay/`), never in the world. Every card has a version key; a card that cannot be
read, or has a version this mod does not know, is kept as it is and never overwritten. Back up `arbor-data/` together with the world. To remove the mod,
delete `roleplay.jar`; the world is untouched and `arbor-data/roleplay/` can be deleted or kept.

## Build and check

`JAVA_HOME=<jdk 25> scripts/unit-test.sh` runs the plain tests; `JAVA_HOME=<jdk 25> ./check.sh` builds the jar, runs those tests and proves the mod on a real test server
(`scripts/run-roleplay-test.sh`, default port 25741).

Licence: see `LICENSE`.
