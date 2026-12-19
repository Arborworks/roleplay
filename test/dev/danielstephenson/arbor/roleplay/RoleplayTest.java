package dev.danielstephenson.arbor.roleplay;

import dev.danielstephenson.arbor.api.CancellableChat;
import dev.danielstephenson.arbor.api.CommandBuilder;
import dev.danielstephenson.arbor.api.CommandHandler;
import dev.danielstephenson.arbor.api.CommandSender;
import dev.danielstephenson.arbor.api.Commands;
import dev.danielstephenson.arbor.api.Events;
import dev.danielstephenson.arbor.api.Location;
import dev.danielstephenson.arbor.api.ModConfig;
import dev.danielstephenson.arbor.api.ModContext;
import dev.danielstephenson.arbor.api.Player;
import dev.danielstephenson.arbor.api.Server;
import dev.danielstephenson.arbor.api.Text;
import dev.danielstephenson.arbor.fakes.Fakes;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

/** Local chat through the mod's own chat listener: who gets a line, who does not, and what the sender is told. */
public final class RoleplayTest {
    static final Map<String, CommandHandler> COMMANDS = new HashMap<>();
    static final List<Player> ONLINE = new ArrayList<>();
    static Consumer<CancellableChat> chat;

    /** A fake player: a place, the permission nodes taken away, and every line received. */
    static final class Who {
        final UUID id = UUID.randomUUID();
        final List<String> got = new ArrayList<>();
        final Set<String> denied = new HashSet<>();
        final Player player;

        Who(String name, String dimension, double x) {
            player = Fakes.proxy(Player.class, Map.of(
                    "uuid", a -> id,
                    "name", a -> name,
                    "location", a -> new Location(dimension, x, 64, 0, 0f, 0f),
                    "hasPermission", a -> !denied.contains(a[0]),
                    "sendMessage", a -> got.add(a[0] instanceof Text t ? t.plain() : (String) a[0])));
            ONLINE.add(player);
        }

        /** Runs a command without arguments, for example {@code rp local}. */
        void run(String command) {
            COMMANDS.get(command).run(Fakes.proxy(CommandSender.class, Map.of("player", a -> Optional.of(player))));
        }

        /** Types a chat line; true when the mod cancelled it (nobody gets it as normal chat). */
        boolean say(String text, boolean cancelledBefore) {
            boolean[] cancelled = {cancelledBefore};
            chat.accept(Fakes.proxy(CancellableChat.class, Map.of(
                    "player", a -> player,
                    "text", a -> text,
                    "isCancelled", a -> cancelled[0],
                    "cancel", a -> {
                        cancelled[0] = true;
                        return null;
                    })));
            return cancelled[0];
        }

        boolean heard(String part) {
            return got.stream().anyMatch(l -> l.contains(part));
        }
    }

    /** Records the handler of every subcommand under its full path. */
    static CommandBuilder builder(String path) {
        CommandBuilder[] self = new CommandBuilder[1];
        self[0] = Fakes.proxy(CommandBuilder.class, Map.of(
                "literal", a -> {
                    @SuppressWarnings("unchecked")
                    Consumer<CommandBuilder> configure = (Consumer<CommandBuilder>) a[1];
                    configure.accept(builder(path + " " + a[0]));
                    return self[0];
                },
                "argument", a -> self[0],
                "optionalArgument", a -> self[0],
                "executes", a -> COMMANDS.put(path, (CommandHandler) a[0])));
        return self[0];
    }

    @SuppressWarnings("unchecked")
    static void load() {
        Fakes.Stores stores = new Fakes.Stores();
        ModConfig config = Fakes.proxy(ModConfig.class, Map.of("get", a -> a[1], "getInt", a -> a[1], "getBoolean", a -> a[1]));
        Events events = Fakes.proxy(Events.class, Map.of("onBeforeChat", a -> {
            chat = (Consumer<CancellableChat>) a[0];
            return null;
        }));
        Commands commands = Fakes.proxy(Commands.class, Map.of("command", a -> builder((String) a[0])));
        Server server = Fakes.proxy(Server.class, Map.of("players", a -> List.copyOf(ONLINE)));
        new Roleplay().onLoad(Fakes.proxy(ModContext.class, Map.of(
                "config", a -> config,
                "events", a -> events,
                "commands", a -> commands,
                "server", a -> server,
                "playerData", a -> stores.of((UUID) a[0]))));
    }

    public static void main(String[] args) {
        load();
        Who alice = new Who("Alice", Location.OVERWORLD, 0);
        Who near = new Who("Near", Location.OVERWORLD, 5);
        Who far = new Who("Far", Location.OVERWORLD, 26);
        Who nether = new Who("Nether", Location.NETHER, 0);
        Who hiding = new Who("Hiding", Location.OVERWORLD, 5);
        hiding.run("rp hide");

        Check.that(!alice.say("plainwords", false), "chat of a player who is not in local chat is left alone");
        Check.that(!near.heard("plainwords"), "and is not sent again by the mod");

        alice.run("rp local");
        Check.that(alice.say("localwords", false), "a local chat line is taken out of normal chat");
        Check.that(alice.heard("Alice: \"localwords\""), "the sender sees their own line");
        Check.that(near.heard("Alice: \"localwords\""), "a player in range gets it");
        Check.that(!far.heard("localwords"), "a player one block out of range does not");
        Check.that(!nether.heard("localwords"), "a player in another dimension does not");
        Check.that(!hiding.heard("localwords"), "a player who hides roleplay chat does not");

        alice.say("takenwords", true);
        Check.that(!near.heard("takenwords"), "a message another mod cancelled is not delivered");

        alice.got.clear();
        Check.that(alice.say("\u200b\u200b", false), "a line with only invisible characters is taken");
        Check.that(alice.heard("was not sent"), "and the sender is told that it was not sent");

        alice.run("rp hide");
        Check.that(alice.say("mutedwords", false), "a hidden sender's line is taken");
        Check.that(alice.heard("nobody hears you"), "and the sender is told that nobody hears it");
        Check.that(!near.heard("mutedwords"), "and nobody gets it");
        alice.run("rp show");

        // the permission is taken away while the player is still in local chat
        alice.got.clear();
        alice.denied.add("roleplay.chat");
        Check.that(alice.say("secretwords", false), "a line typed for local chat does not go to the whole server when the permission is gone");
        Check.that(!near.heard("secretwords"), "and is not delivered locally either");
        Check.that(alice.heard("was not sent"), "and the sender is told that it was not sent");
        Check.that(!alice.say("laterwords", false), "the next line is normal server chat, as the sender was told");
        alice.denied.clear();
        Check.that(!alice.say("againwords", false), "getting the permission back does not switch local chat on by itself");
        Check.done("RoleplayTest");
    }
}
