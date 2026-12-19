package dev.danielstephenson.arbor.roleplay;

import dev.danielstephenson.arbor.api.ArborMod;
import dev.danielstephenson.arbor.api.ArgType;
import dev.danielstephenson.arbor.api.CancellableChat;
import dev.danielstephenson.arbor.api.CommandSender;
import dev.danielstephenson.arbor.api.DialogSpec;
import dev.danielstephenson.arbor.api.EntityInteract;
import dev.danielstephenson.arbor.api.Location;
import dev.danielstephenson.arbor.api.ModContext;
import dev.danielstephenson.arbor.api.ModLogger;
import dev.danielstephenson.arbor.api.Player;
import dev.danielstephenson.arbor.api.Text;
import dev.danielstephenson.arbor.roleplay.CardStore.Field;
import dev.danielstephenson.arbor.roleplay.CardStore.Loaded;
import dev.danielstephenson.arbor.roleplay.CardStore.Outcome;
import dev.danielstephenson.arbor.roleplay.CardStore.State;
import dev.danielstephenson.arbor.roleplay.Flights.Flight;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/**
 * {@code /rp}: character cards, local roleplay chat, emotes, dice and messenger birds. Everything works by command;
 * the card editor is also a game dialog (Player.showDialog), so clients without Arbor can use it. Data lives in
 * arbor's per-player side files, never in the world. Roleplay chat that is sent to nearby players is also written
 * to the server log (config {@code logChat}).
 */
public final class Roleplay implements ArborMod {
    static final int DICE_RADIUS = 25;
    static final long VIEW_COOLDOWN_MILLIS = 2000;
    /** A bird never lands sooner than this, so birds to a player standing next to the sender cannot flood them. */
    static final long MIN_FLIGHT_TICKS = 60;

    private ModContext context;
    private ModLogger log;
    private CardStore cards;
    private volatile Settings settings;
    private final Set<UUID> inLocal = ConcurrentHashMap.newKeySet();
    private final Set<UUID> hidden = ConcurrentHashMap.newKeySet();
    private final Cooldowns viewCooldown = new Cooldowns();
    private final Flights flights = new Flights();
    private final Random rng = new Random();

    @Override
    public String id() {
        return "roleplay";
    }

    @Override
    public String name() {
        return "Roleplay";
    }

    @Override
    public String version() {
        return "0.1.0";
    }

    @Override
    public void onLoad(ModContext ctx) {
        this.context = ctx;
        this.log = ctx.logger();
        this.cards = new CardStore(ctx::playerData);
        this.settings = Settings.read(ctx.config());
        try {
            ctx.config().onReload(c -> {
                settings = Settings.read(c);
                log.info("config reloaded");
            });
        } catch (UnsupportedOperationException e) {
            log.info("config reload is not available: " + e.getMessage());
        }

        ctx.commands().command("rp")
                .literal("card", c -> c
                        .literal("set", s -> s.argument("field", ArgType.choice("name", "race", "subculture", "age", "gender", "religion"))
                                .argument("value", ArgType.TEXT)
                                .executes(x -> player(x, me -> setField(me, x.args().string("field"), x.args().string("value")))))
                        .literal("edit", s -> s.executes(x -> player(x, me -> editDialog(me, ""))))
                        .executes(x -> player(x, me -> showCard(me, me.uuid(), me.name(), true))))
                .literal("who", c -> c.argument("player", ArgType.WORD).executes(x -> player(x, me -> lookup(me, x.args().string("player")))))
                .literal("local", c -> c.executes(x -> player(x, this::goLocal)))
                .literal("global", c -> c.executes(x -> player(x, this::goGlobal)))
                .literal("hide", c -> c.executes(x -> player(x, me -> hide(me, true))))
                .literal("show", c -> c.executes(x -> player(x, me -> hide(me, false))))
                .literal("whisper", c -> c.argument("text", ArgType.TEXT).executes(x -> player(x, me -> whisper(me, x.args().string("text")))))
                .literal("yell", c -> c.argument("text", ArgType.TEXT).executes(x -> player(x, me -> yell(me, x.args().string("text")))))
                .literal("me", c -> c.argument("text", ArgType.TEXT).executes(x -> player(x, me -> emote(me, x.args().string("text")))))
                .literal("ooc", c -> c.argument("text", ArgType.TEXT).executes(x -> player(x, me -> ooc(me, x.args().string("text")))))
                .literal("roll", c -> c.optionalArgument("dice", ArgType.TEXT)
                        .executes(x -> player(x, me -> roll(me, x.args().has("dice") ? x.args().string("dice") : ""))))
                .literal("bird", c -> c.argument("player", ArgType.WORD).argument("text", ArgType.TEXT)
                        .executes(x -> player(x, me -> bird(me, x.args().string("player"), x.args().string("text")))))
                .literal("help", c -> c.executes(x -> player(x, this::help)))
                .executes(x -> player(x, this::help));

        ctx.events().onPlayerJoin(this::onJoin);
        ctx.events().onPlayerLeave(this::onLeave);
        ctx.events().onServerStopping(s -> onStopping());
        ctx.events().onBeforeChat(this::onBeforeChat);
        ctx.events().onEntityInteract(this::onInteract);
        log.info("loaded: /rp (card, who, local, global, hide, show, whisper, yell, me, ooc, roll, bird) (game " + ctx.gameVersion() + ")");
    }

    // ---- plumbing

    private void player(CommandSender sender, Consumer<Player> then) {
        Optional<Player> who = sender.player();
        if (who.isEmpty()) {
            sender.reply("Only players have a character.");
            return;
        }
        then.accept(who.get());
    }

    private static boolean allowed(Player p, String node) {
        return p.hasPermission(node, 0);
    }

    private boolean refuse(Player p, String node) {
        if (allowed(p, node)) {
            return false;
        }
        p.sendMessage("You may not do that (permission " + node + ").");
        return true;
    }

    private boolean chatOff(Player p) {
        if (settings.chatEnabled()) {
            return false;
        }
        p.sendMessage("Roleplay chat is switched off on this server.");
        return true;
    }

    private void help(Player me) {
        me.sendMessage("Roleplay: everything starts with /rp.");
        me.sendMessage("/rp card - your card; /rp card set <name|race|subculture|age|gender|religion> <value>; /rp card edit (a form)");
        me.sendMessage("/rp who <player> - another player's card (they may be offline); or right-click a player");
        me.sendMessage("/rp local - normal chat becomes local roleplay chat; /rp global - back to server chat");
        me.sendMessage("/rp hide, /rp show - hide or show incoming roleplay chat");
        me.sendMessage("/rp whisper <text>, /rp yell <text>, /rp me <action>, /rp ooc <text> - one-off messages");
        me.sendMessage("In local chat, *text between asterisks* is sent as an emote.");
        me.sendMessage("/rp roll [dice] - for example 20, d20, 2d6, 1d20+5; /rp bird <player> <text> - a messenger bird");
    }

    /** The character name once the player has set one and the card is readable, else the player name. */
    private String label(Player p) {
        Loaded l = cards.read(p.uuid());
        return l.state() == State.OK ? CardStore.spokenName(l.card(), p.name()) : p.name();
    }

    // ---- cards

    private void onJoin(Player p) {
        State s = cards.ensure(p.uuid());
        if (s == State.MISSING) {
            log.info("made a character card for " + p.name());
        } else if (s == State.UNREADABLE) {
            log.warn("the character card of " + p.name() + " cannot be read; it is left untouched");
        }
    }

    private void showCard(Player viewer, UUID owner, String ownerName, boolean own) {
        Loaded l = cards.read(owner);
        if (l.state() == State.MISSING) {
            viewer.sendMessage(ownerName + " has no character card yet.");
            return;
        }
        if (l.state() == State.UNREADABLE) {
            viewer.sendMessage((own ? "Your" : ownerName + "'s") + " character card cannot be read; it was left as it is. Ask an admin.");
            log.warn("card of " + ownerName + " is unreadable (asked by " + viewer.name() + ")");
            return;
        }
        Map<Field, String> c = l.card();
        viewer.sendMessage(Text.literal("Character card of " + ownerName).color("gold").bold());
        for (Field f : Field.values()) {
            viewer.sendMessage(Text.literal(capitalise(f.label) + ": ").color("gray").append(Text.literal(c.get(f)).color("white")));
        }
        if (own) {
            viewer.sendMessage(Text.literal("[Edit]").color("green").underline().runCommand("/rp card edit").hover("Change your card"));
        }
        log.info(viewer.name() + " viewed the card of " + ownerName);
    }

    private static String capitalise(String s) {
        return Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    private void lookup(Player me, String name) {
        if (refuse(me, "roleplay.card.lookup")) {
            return;
        }
        Optional<UUID> id = context.server().playerId(name);
        if (id.isEmpty()) {
            me.sendMessage("No player called " + name + " has joined this server. Check the spelling.");
            return;
        }
        showCard(me, id.get(), name, id.get().equals(me.uuid()));
    }

    private void onInteract(EntityInteract e) {
        if (!settings.rightClickCard()) {
            return;
        }
        Optional<Player> target = e.entity().player();
        Player viewer = e.player();
        if (target.isEmpty() || target.get().uuid().equals(viewer.uuid()) || !allowed(viewer, "roleplay.card.lookup")) {
            return;
        }
        if (!viewCooldown.tryUse(viewer.uuid(), System.currentTimeMillis(), VIEW_COOLDOWN_MILLIS)) {
            return; // the click comes once per hand, and players click fast: stay quiet
        }
        showCard(viewer, target.get().uuid(), target.get().name(), false);
    }

    private void setField(Player me, String fieldName, String value) {
        if (refuse(me, "roleplay.card.edit")) {
            return;
        }
        Field f = Field.of(fieldName);
        if (f == null) {
            me.sendMessage("Fields: name, race, subculture, age, gender, religion.");
            return;
        }
        if (f == Field.NAME && nameOfAnotherPlayer(me, value)) {
            me.sendMessage("That name belongs to another player; pick a different character name.");
            return;
        }
        Map<Field, String> change = new EnumMap<>(Field.class);
        change.put(f, value);
        Outcome o = cards.set(me.uuid(), change, System.currentTimeMillis(), settings.nameCooldown());
        me.sendMessage(describe(o, f));
        if (o.ok()) {
            log.info(me.name() + " set card " + f.label + " (" + Clean.line(value, CardStore.MAX_FIELD) + ")");
        }
    }

    /** A character name that is the real name of another player would let somebody speak as them. */
    private boolean nameOfAnotherPlayer(Player me, String value) {
        String name = Clean.line(value, CardStore.MAX_FIELD);
        Loaded now = cards.read(me.uuid());
        // a name kept as it is stays allowed: a player who joins later must not block the rest of the form
        if (name.isEmpty() || (now.state() == State.OK && name.equals(now.card().get(Field.NAME)))) {
            return false;
        }
        Optional<UUID> id = context.server().playerId(name);
        return id.isPresent() && !id.get().equals(me.uuid());
    }

    private static String describe(Outcome o, Field f) {
        return switch (o.result()) {
            case OK -> f == null ? "Card saved." : "Your " + f.label + " is set.";
            case UNREADABLE -> "Your card cannot be read, so it was not changed. Ask an admin.";
            case EMPTY -> "The " + (o.field() == null ? "value" : o.field().label) + " cannot be empty.";
            case BAD_AGE -> "The age must be a whole number from 0 to " + CardStore.MAX_AGE + ".";
            case COOLDOWN -> "You can change your name again in " + o.waitSeconds() + " s.";
            case SAVE_FAILED -> "The card could not be saved; nothing was changed.";
        };
    }

    private void editDialog(Player me, String status) {
        if (refuse(me, "roleplay.card.edit")) {
            return;
        }
        Loaded l = cards.read(me.uuid());
        if (l.state() != State.OK) {
            me.sendMessage(l.state() == State.MISSING ? "You have no card yet; join again or use /rp card." : "Your card cannot be read, so it cannot be edited.");
            return;
        }
        Map<Field, String> c = l.card();
        int age = 0;
        try {
            age = Math.max(0, Math.min(CardStore.MAX_AGE, Integer.parseInt(c.get(Field.AGE))));
        } catch (NumberFormatException e) {
            log.warn("card age of " + me.name() + " is not a number; the form starts at 0");
        }
        DialogSpec.Builder b = DialogSpec.builder("Character card");
        if (!status.isEmpty()) {
            b.body(status);
        }
        b.text("name", "Name", cap(c.get(Field.NAME)), CardStore.MAX_FIELD)
                .text("race", "Race", cap(c.get(Field.RACE)), CardStore.MAX_FIELD)
                .text("subculture", "Subculture", cap(c.get(Field.SUBCULTURE)), CardStore.MAX_FIELD)
                .number("age", "Age", 0, CardStore.MAX_AGE, 1, age)
                .text("gender", "Gender", cap(c.get(Field.GENDER)), CardStore.MAX_FIELD)
                .text("religion", "Religion", cap(c.get(Field.RELIGION)), CardStore.MAX_FIELD)
                .button("save", "Save").button("cancel", "Cancel");
        try {
            me.showDialog(b.build(), a -> {
                if (!a.button().equals("save")) {
                    return;
                }
                Map<Field, String> change = new EnumMap<>(Field.class);
                for (Field f : Field.values()) {
                    change.put(f, f == Field.AGE ? Integer.toString((int) Math.round(a.number("age"))) : a.text(f.label));
                }
                if (nameOfAnotherPlayer(me, change.get(Field.NAME))) {
                    editDialog(me, "That name belongs to another player; pick a different character name.");
                    return;
                }
                Outcome o = cards.set(me.uuid(), change, System.currentTimeMillis(), settings.nameCooldown());
                if (o.ok()) {
                    log.info(me.name() + " saved the card form");
                    showCard(me, me.uuid(), me.name(), true);
                } else {
                    editDialog(me, describe(o, o.field()));
                }
            });
        } catch (UnsupportedOperationException | IllegalStateException e) {
            log.info("dialogs are not available for " + me.name() + ": " + e.getMessage());
            me.sendMessage("The form is not available here; use /rp card set <field> <value>.");
        }
    }

    private static String cap(String s) {
        return s.length() > CardStore.MAX_FIELD ? s.substring(0, CardStore.MAX_FIELD) : s;
    }

    // ---- channels

    private void goLocal(Player me) {
        if (chatOff(me) || refuse(me, "roleplay.chat")) {
            return;
        }
        inLocal.add(me.uuid());
        me.sendMessage("Your chat is now local roleplay chat (within " + settings.localRadius() + " blocks). /rp global switches back.");
    }

    private void goGlobal(Player me) {
        if (chatOff(me)) {
            return;
        }
        inLocal.remove(me.uuid());
        me.sendMessage("Your chat is server chat again.");
    }

    private void hide(Player me, boolean on) {
        if (on) {
            hidden.add(me.uuid());
            me.sendMessage("Roleplay chat is hidden: whispers, yells, emotes, dice and bird notices are withheld too. /rp show brings it back.");
        } else {
            hidden.remove(me.uuid());
            me.sendMessage("Roleplay chat is shown again.");
        }
    }

    /**
     * Local chat. Cancelling {@code onBeforeChat} drops the message for everybody (hooks.md, Chat), so the line is sent by
     * hand to the players in range. A cancelled message is skipped (another mod took it); signed chat is not an issue
     * because the cancel happens after the game checked the signature and the lines sent here are system messages.
     */
    private void onBeforeChat(CancellableChat e) {
        Player p = e.player();
        if (e.isCancelled() || !settings.chatEnabled() || !inLocal.contains(p.uuid())) {
            return;
        }
        if (!allowed(p, "roleplay.chat")) {
            // typed for the players nearby: passing it on would show it to the whole server
            e.cancel();
            inLocal.remove(p.uuid());
            p.sendMessage("You may no longer use roleplay chat (permission roleplay.chat), so that message was not sent. Your chat is server chat again.");
            return;
        }
        e.cancel();
        if (hidden.contains(p.uuid())) {
            p.sendMessage("You have roleplay chat hidden, so nobody hears you. /rp show brings it back.");
            return;
        }
        Settings s = settings;
        String text = Clean.line(e.text(), s.maxLength());
        if (text.isEmpty()) {
            p.sendMessage("That message has no readable text, so it was not sent.");
            return;
        }
        Emotes.Split split = Emotes.split(text);
        if (!split.spoken().isEmpty()) {
            speak(p, s.localRadius(), s.localColor(), "", ": \"" + split.spoken() + "\"");
        }
        if (!split.emote().isEmpty()) {
            speak(p, s.emoteRadius(), s.emoteColor(), "", " " + split.emote());
        }
    }

    private void whisper(Player me, String raw) {
        if (chatOff(me) || refuse(me, "roleplay.chat")) {
            return;
        }
        Settings s = settings;
        String text = Clean.line(raw, s.maxLength());
        if (text.isEmpty()) {
            me.sendMessage("Usage: /rp whisper <text>");
            return;
        }
        int heard = speak(me, s.whisperRadius(), s.whisperColor(), "", " whispers: \"" + text + "\"");
        me.sendMessage(heard == 1 ? "1 other player heard you." : heard + " other players heard you.");
    }

    private void yell(Player me, String raw) {
        if (chatOff(me) || refuse(me, "roleplay.chat")) {
            return;
        }
        Settings s = settings;
        String text = Clean.line(raw, s.maxLength());
        if (text.isEmpty()) {
            me.sendMessage("Usage: /rp yell <text>");
            return;
        }
        speak(me, s.yellRadius(), s.yellColor(), "", " yells: \"" + text + "\"");
    }

    private void emote(Player me, String raw) {
        if (chatOff(me) || refuse(me, "roleplay.chat")) {
            return;
        }
        Settings s = settings;
        String text = Clean.line(raw, s.maxLength());
        if (text.isEmpty()) {
            me.sendMessage("Usage: /rp me <action>");
            return;
        }
        speak(me, s.emoteRadius(), s.emoteColor(), "", " " + text);
    }

    private void ooc(Player me, String raw) {
        if (chatOff(me) || refuse(me, "roleplay.chat")) {
            return;
        }
        Settings s = settings;
        String text = Clean.line(raw, s.maxLength());
        if (text.isEmpty()) {
            me.sendMessage("Usage: /rp ooc <text>");
            return;
        }
        // out of character: the player's own name, and not withheld by /rp hide
        String line = "(OOC) " + me.name() + ": " + text;
        int heard = deliver(me, s.oocRadius(), Text.literal(line).color(s.oocColor()), false);
        if (s.logChat()) {
            log.info("[OOC] " + line + " (" + heard + " heard)");
        }
    }

    /** {@code CharacterName<suffix>} to the sender and to everybody in range who has not hidden roleplay chat. Returns how many others got it. */
    private int speak(Player from, double radius, String color, String prefix, String suffix) {
        String line = prefix + label(from) + suffix;
        int heard = deliver(from, radius, Text.literal(line).color(color), true);
        if (settings.logChat()) {
            log.info("[RP] " + from.name() + " as " + line + " (" + heard + " heard)");
        }
        return heard;
    }

    private int deliver(Player from, double radius, Text line, boolean respectHidden) {
        from.sendMessage(line);
        Location at = from.location();
        int n = 0;
        for (Player to : context.server().players()) {
            if (to.uuid().equals(from.uuid()) || respectHidden && hidden.contains(to.uuid())) {
                continue;
            }
            Location l = to.location();
            if (Reach.within(at.dimension(), at.x(), at.y(), at.z(), l.dimension(), l.x(), l.y(), l.z(), radius)) {
                to.sendMessage(line);
                n++;
            }
        }
        return n;
    }

    // ---- dice

    private void roll(Player me, String notation) {
        if (refuse(me, "roleplay.roll")) {
            return;
        }
        Dice.Parsed p = Dice.parse(notation);
        if (p.spec() == null) {
            me.sendMessage(p.error());
            return;
        }
        Dice.Roll r = Dice.roll(p.spec(), rng);
        speak(me, DICE_RADIUS, settings.emoteColor(), "", " rolled " + Dice.describe(r));
    }

    // ---- birds

    private void bird(Player me, String toName, String raw) {
        if (refuse(me, "roleplay.bird")) {
            return;
        }
        Settings s = settings;
        if (s.birdSpeed() < 1) {
            me.sendMessage("Birds cannot be sent on this server (the bird speed is below 1).");
            return;
        }
        if (flights.inFlight(me.uuid())) {
            me.sendMessage("Your last bird is still in the air. Wait for it to land.");
            return;
        }
        Optional<Player> to = context.server().player(toName);
        if (to.isEmpty()) {
            me.sendMessage(toName + " is not online, so a bird cannot find them.");
            return;
        }
        Player target = to.get();
        if (target.uuid().equals(me.uuid())) {
            me.sendMessage("A bird has nobody to carry your message to but yourself.");
            return;
        }
        Location a = me.location();
        Location b = target.location();
        if (!a.dimension().equals(b.dimension())) {
            me.sendMessage(target.name() + " is in another dimension; a bird cannot get there.");
            return;
        }
        String text = Clean.line(raw, s.maxLength());
        if (text.isEmpty()) {
            me.sendMessage("Usage: /rp bird <player> <text>");
            return;
        }
        double dist = Reach.distance(a.x(), a.y(), a.z(), b.x(), b.y(), b.z());
        long ticks = Math.max(MIN_FLIGHT_TICKS, Flights.delayTicks(dist, s.birdSpeed()));
        Flight f = new Flight(me.uuid(), label(me), target.uuid(), target.name(), text);
        if (!flights.start(f)) {
            me.sendMessage("Your last bird is still in the air. Wait for it to land.");
            return;
        }
        var task = context.scheduler().runLater(ticks, () -> land(f));
        f.cancel = task::cancel;
        me.sendMessage("A bird takes your message to " + target.name() + ". It should arrive in about " + Math.max(1, Math.round(ticks / 20.0)) + " s.");
        log.info("[RP] " + me.name() + " sent a bird to " + target.name() + " (" + (int) dist + " blocks, " + ticks + " ticks)");
    }

    private void land(Flight f) {
        if (flights.land(f.sender) != f) {
            return; // cancelled meanwhile
        }
        Optional<Player> to = context.server().player(f.recipient);
        Optional<Player> from = context.server().player(f.sender);
        if (to.isEmpty()) {
            from.ifPresent(p -> p.sendMessage("The bird could not find " + f.recipientName + "; the message was not delivered."));
            log.info("[RP] bird from " + f.senderName + " to " + f.recipientName + " not delivered: recipient gone");
            return;
        }
        Player target = to.get();
        target.sendMessage(Text.literal("A bird lands with a message from " + f.senderName + ": ").color("gold")
                .append(Text.literal("\"" + f.text + "\"").color("white")));
        from.ifPresent(p -> p.sendMessage("Your bird reached " + f.recipientName + "."));
        Location at = target.location();
        String notice = "A bird lands near " + label(target) + ".";
        int heard = 0;
        for (Player p : context.server().players()) {
            if (p.uuid().equals(target.uuid()) || hidden.contains(p.uuid())) {
                continue;
            }
            Location l = p.location();
            if (Reach.within(at.dimension(), at.x(), at.y(), at.z(), l.dimension(), l.x(), l.y(), l.z(), settings.localRadius())) {
                p.sendMessage(Text.literal(notice).color(settings.emoteColor()));
                heard++;
            }
        }
        if (settings.logChat()) {
            log.info("[RP] " + notice + " (" + heard + " heard; message from " + f.senderName + ": " + f.text + ")");
        }
    }

    // ---- leaving and stopping

    private void onLeave(Player p) {
        inLocal.remove(p.uuid());
        hidden.remove(p.uuid());
        viewCooldown.forget(p.uuid());
        for (Flight f : flights.removeFor(p.uuid())) {
            f.cancel.run();
            context.server().player(f.sender).ifPresent(s ->
                    s.sendMessage("Your bird could not deliver: " + f.recipientName + " left the server. The message was not delivered."));
            log.info("[RP] bird from " + f.senderName + " to " + f.recipientName + " lost: recipient left");
        }
    }

    private void onStopping() {
        List<Flight> lost = new ArrayList<>(flights.clear());
        for (Flight f : lost) {
            f.cancel.run();
            context.server().player(f.sender).ifPresent(s ->
                    s.sendMessage("The server is stopping; your bird to " + f.recipientName + " was lost and the message was not delivered."));
        }
        if (!lost.isEmpty()) {
            log.info("[RP] server stopping: " + lost.size() + " bird(s) lost");
        }
    }
}
