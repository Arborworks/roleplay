package dev.danielstephenson.arbor.roleplay;

import java.util.UUID;

/** Cleaning, emote splitting, distances, cooldowns, bird timing. */
public final class TextToolsTest {
    public static void main(String[] args) {
        Check.eq(Clean.line("  hello §cworld\n\t!  ", 50), "hello cworld !", "control chars and the section sign become single spaces");
        Check.eq(Clean.line("a​b", 50), "a b", "zero-width format chars are removed");
        Check.eq(Clean.line("abcdefghij", 4), "abcd", "length cap");
        Check.eq(Clean.line("ab😀cd", 3), "ab", "a surrogate pair is never split");
        Check.eq(Clean.line(null, 5), "", "null is empty");
        Check.eq(Clean.line("ab   cd", 4), "ab c", "cap after collapsing, no trailing space left");

        Check.eq(Settings.colour("Gold", "gray"), "gold", "a colour name in any case");
        Check.eq(Settings.colour("#A0b1C2", "gray"), "#a0b1c2", "a hex colour");
        Check.eq(Settings.colour("grey", "gray"), "gray", "an unknown colour falls back");
        Check.eq(CardStore.spokenName(java.util.Map.of(CardStore.Field.NAME, "defaultName"), "Bob"), "Bob", "no character name yet: the player name");
        Check.eq(CardStore.spokenName(java.util.Map.of(CardStore.Field.NAME, "Aldric"), "Bob"), "Aldric", "the character name");

        Emotes.Split s = Emotes.split("*draws his sword* Stand back!");
        Check.eq(s.spoken(), "Stand back!", "spoken part");
        Check.eq(s.emote(), "draws his sword", "emote part");
        s = Emotes.split("*bows*");
        Check.eq(s.spoken(), "", "only an emote: nothing spoken");
        Check.eq(s.emote(), "bows", "only an emote: emote kept");
        s = Emotes.split("Hello *waves* friend");
        Check.eq(s.spoken(), "Hello friend", "text around the pair joins with one space");
        s = Emotes.split("** nothing");
        Check.eq(s.emote(), "", "empty pair is not an emote");
        Check.eq(s.spoken(), "** nothing", "empty pair: line as typed");
        s = Emotes.split("*  * hi");
        Check.eq(s.emote(), "", "pair of spaces is not an emote");
        s = Emotes.split("no asterisks");
        Check.eq(s.emote(), "", "no pair, no emote");
        s = Emotes.split("one * star");
        Check.eq(s.emote(), "", "a lone asterisk is no emote");
        s = Emotes.split("*sighs* well *waves* ok");
        Check.eq(s.emote(), "sighs", "only the first pair is an emote");
        Check.eq(s.spoken(), "well *waves* ok", "a later different pair is spoken as typed");
        s = Emotes.split("*sighs* well *sighs* ok");
        Check.eq(s.spoken(), "well ok", "a later identical pair is removed too");

        Check.that(Reach.within("minecraft:overworld", 0, 64, 0, "minecraft:overworld", 3, 64, 4, 5), "distance exactly at the radius is in range");
        Check.that(!Reach.within("minecraft:overworld", 0, 64, 0, "minecraft:overworld", 3, 64, 4, 4.9), "just outside is out of range");
        Check.that(!Reach.within("minecraft:overworld", 0, 0, 0, "minecraft:the_nether", 0, 0, 0, 100), "another dimension is never near");
        Check.that(!Reach.within("minecraft:overworld", Double.NaN, 0, 0, "minecraft:overworld", 0, 0, 0, 100), "NaN is never near");

        Cooldowns c = new Cooldowns();
        UUID a = UUID.randomUUID();
        UUID b = UUID.randomUUID();
        Check.that(c.tryUse(a, 1000, 2000), "first use is free");
        Check.that(!c.tryUse(a, 2999, 2000), "within 2 s is refused");
        Check.that(c.tryUse(b, 2999, 2000), "another viewer has their own cooldown");
        Check.that(c.tryUse(a, 3000, 2000), "after 2 s it is free again");
        c.forget(a);
        Check.that(c.tryUse(a, 3001, 2000), "forget frees the key");

        Check.eq(Flights.delayTicks(100, 20), 100L, "100 blocks at 20 b/s is 5 s");
        Check.eq(Flights.delayTicks(0, 20), 1L, "zero distance still takes a tick");
        Check.eq(Flights.delayTicks(50, 0), -1L, "speed below 1 sends nothing");
        Check.eq(Flights.delayTicks(31, 20), 31L, "rounded up");

        Flights f = new Flights();
        UUID s1 = UUID.randomUUID();
        UUID s2 = UUID.randomUUID();
        UUID r = UUID.randomUUID();
        Flights.Flight one = new Flights.Flight(s1, "A", r, "R", "x");
        Check.that(f.start(one), "first bird flies");
        Check.that(!f.start(new Flights.Flight(s1, "A", UUID.randomUUID(), "Q", "y")), "second bird of the same sender is refused");
        Check.that(f.start(new Flights.Flight(s2, "B", r, "R", "z")), "another sender may send");
        Check.eq(f.removeFor(r).size(), 2, "both birds to the recipient are removed");
        Check.that(!f.inFlight(s1), "nothing in the air after");
        f.start(one);
        Check.that(f.land(s1) == one, "landing returns the bird");
        Check.that(f.land(s1) == null, "landing twice finds nothing");
        f.start(one);
        Check.eq(f.clear().size(), 1, "clear returns what was in the air");
        Check.done("TextToolsTest");
    }
}
