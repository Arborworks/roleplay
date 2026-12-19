# Changelog

## Unreleased

- Fixed: when a player in local chat lost the `roleplay.chat` permission, their next line went to the whole server. It is now not sent, and the player is told that they are back in server chat.
- Fixed: a local chat line with only invisible characters was dropped without a word; the sender is now told.
- `check.sh` also runs the unit tests.

## 0.1.0

First version, a port of the Medieval Roleplay Engine plugin (written from its documentation).

- Character cards (name, race, subculture, age, gender, religion): made on first join, shown by `/rp card`, `/rp who <player>` and right-click, edited by `/rp card set` or the `/rp card edit` dialog; name-change cooldown.
- Local roleplay chat switched with `/rp local` and `/rp global`; whisper, yell, emote and local out-of-character messages; hide and show; inline `*emotes*`; roleplay chat is logged to the server console.
- Dice `/rp roll` with bounds on count, size and modifier.
- Messenger birds `/rp bird`, one in flight per sender, with a clear result when the recipient leaves or the server stops.
- A bird takes at least 3 seconds; a character name cannot be another player's real name.
- Left out: placeholders, faction integration, `/title`, `/rpconfig`, OOC hide, data import.
