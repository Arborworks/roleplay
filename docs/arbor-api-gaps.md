# Gaps and notes

## Left out of 0.1.0

- Placeholders (the plugin exposed card fields to other plugins): no placeholder service exists in Arbor. A mod-to-mod service (`RoleplayApi`) could replace it later.
- Faction integration: the nations mod offers no service to other mods yet.
- `/title` (renaming a book and quill), `/rpconfig` (use the config file and Arbor's reload), card force-save and force-load (every change is saved at once).
- Hiding of local out-of-character chat (`/lo hide`), the colour options for alert messages, `debugMode`, and the plugin's usage reporting.
- Data import from the plugin.

## Local chat: how it works with Arbor's chat hooks (docs/hooks.md, "Chat")

`Events.onBeforeChat` runs at the entry of `ServerGamePacketListenerImpl.broadcastChatMessage`, after the game has decoded the packet, checked the signature chain
and filtered the text. A cancel returns before the message is broadcast, so nobody (the sender included) receives it, `onChat` does not fire and
the server does not log it. The chain state was already updated, so the next message of that client is accepted normally.

- Signed chat: no conflict. The signature is checked before the hook, a cancel does not disturb the chain, and Roleplay sends its own lines with
  `Player.sendMessage`, which are system messages. The cost: those lines carry no signature, so they cannot be reported through the client's chat report
  and no "message from X" styling or `Disguised`/player-chat formatting applies. There is no API to deliver a signed message to a chosen set of players.
- Other mods that cancel chat: `Cancellable` says every listener runs and a cancel is sticky. Roleplay returns at once when `isCancelled()` is already true
  (another mod dropped the message), so it never resurrects one. A mod that listens after Roleplay and does not check `isCancelled()` will still act on a
  message Roleplay already took; one that listens earlier and also sends chat itself sees the message before Roleplay does.
- Ordering: listeners run in mod load order, and among mods that are ready the smallest id goes first (docs/mod-metadata.md), so `roleplay` runs after
  ids that sort before it and before ids that sort after it. There is no priority setting, so two chat-routing mods cannot be ordered other than by id.
- Console log: because `onChat` does not fire for a cancelled message, Roleplay logs the lines it delivers itself (`[RP] ... (n heard)`). A hidden sender's
  message is dropped with a notice to the sender and is not logged; so is a line with no readable text, and the line of a player who has lost
  `roleplay.chat` while in local chat (they are then back in server chat).
- What cannot be done: change the recipients of the original chat message (the hook is cancel or nothing), or reformat it. Roleplay therefore cancels
  and re-sends only for players who have switched to local chat; everyone else's chat is not touched.

## Other API limits met

- `onEntityInteract` (observe only) carries no hand, so a right-click on a player arrives once per hand; the 2 second per-viewer cooldown absorbs this.
  The click cannot be cancelled with it (`onBeforeEntityInteract` could, but a card view should not block a held item's use).
- `Server.playerId(name)` is the only name lookup for offline players, so `/rp who` shows the name as typed.
- Per-player channel state is in memory; Arbor has no per-session data store.
