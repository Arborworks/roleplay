package dev.danielstephenson.arbor.roleplay;

import dev.danielstephenson.arbor.fakes.Fakes;
import dev.danielstephenson.arbor.roleplay.CardStore.Field;
import java.util.EnumMap;
import java.util.Map;
import java.util.UUID;

/** Cards: creation, validation, name cooldown, all-or-nothing writes, and data that is never overwritten when unreadable. */
public final class CardStoreTest {
    static Map<Field, String> one(Field f, String v) {
        Map<Field, String> m = new EnumMap<>(Field.class);
        m.put(f, v);
        return m;
    }

    public static void main(String[] args) {
        Fakes.Stores stores = new Fakes.Stores();
        CardStore cs = new CardStore(stores::of);
        UUID p = UUID.randomUUID();

        Check.eq(cs.read(p).state(), CardStore.State.MISSING, "a new player has no card");
        Check.eq(cs.ensure(p), CardStore.State.MISSING, "ensure creates it");
        Check.eq(cs.read(p).card().get(Field.NAME), "defaultName", "default name");
        Check.eq(cs.read(p).card().get(Field.AGE), "0", "default age");
        Check.eq(stores.of(p).values.get("card.version"), "1", "a version key is written");
        int w = stores.of(p).writes;
        Check.eq(cs.ensure(p), CardStore.State.OK, "ensure again finds the card");
        Check.eq(stores.of(p).writes, w, "ensure again writes nothing");

        long t0 = 1_000_000L;
        Check.that(cs.set(p, one(Field.RACE, "  Elf§ "), t0, 300).ok(), "set race");
        Check.eq(cs.read(p).card().get(Field.RACE), "Elf", "control chars stripped from the value");
        Check.eq(cs.set(p, one(Field.AGE, "abc"), t0, 300).result(), CardStore.Result.BAD_AGE, "age must be a number");
        Check.eq(cs.set(p, one(Field.AGE, "-1"), t0, 300).result(), CardStore.Result.BAD_AGE, "age below 0");
        Check.eq(cs.set(p, one(Field.AGE, "10001"), t0, 300).result(), CardStore.Result.BAD_AGE, "age above the cap");
        Check.that(cs.set(p, one(Field.AGE, "030"), t0, 300).ok(), "age 030");
        Check.eq(cs.read(p).card().get(Field.AGE), "30", "age is stored normalised");
        Check.eq(cs.set(p, one(Field.GENDER, "  § "), t0, 300).result(), CardStore.Result.EMPTY, "blank value refused");
        Check.that(cs.set(p, one(Field.RELIGION, "x".repeat(100)), t0, 300).ok(), "long value accepted");
        Check.eq(cs.read(p).card().get(Field.RELIGION).length(), 32, "and cut to 32");

        Check.that(cs.set(p, one(Field.NAME, "Aldric"), t0, 300).ok(), "first name change");
        CardStore.Outcome o = cs.set(p, one(Field.NAME, "Berin"), t0 + 100_000, 300);
        Check.eq(o.result(), CardStore.Result.COOLDOWN, "name change inside the cooldown refused");
        Check.eq(o.waitSeconds(), 200L, "wait shown in seconds");
        Check.eq(cs.read(p).card().get(Field.NAME), "Aldric", "name unchanged after the refusal");
        Check.that(cs.set(p, one(Field.NAME, "Aldric"), t0 + 100_000, 300).ok(), "the same name again is no change, no cooldown");
        Check.that(cs.set(p, one(Field.NAME, "Berin"), t0 + 300_000, 300).ok(), "name change after the cooldown");
        Check.that(cs.set(p, one(Field.NAME, "Cade"), t0 + 300_001, 0).ok(), "cooldown 0 allows changes at once");

        // a form saves several fields at once: nothing is written when one is bad
        Map<Field, String> form = new EnumMap<>(Field.class);
        form.put(Field.RACE, "Dwarf");
        form.put(Field.AGE, "oops");
        int before = stores.of(p).writes;
        Check.eq(cs.set(p, form, t0 + 900_000, 0).result(), CardStore.Result.BAD_AGE, "a bad field refuses the whole form");
        Check.eq(stores.of(p).writes, before, "and writes nothing");
        Check.eq(cs.read(p).card().get(Field.RACE), "Elf", "race is as before");
        form.put(Field.AGE, "41");
        int b2 = stores.of(p).writes;
        Check.that(cs.set(p, form, t0 + 900_000, 0).ok(), "a good form saves");
        Check.eq(stores.of(p).writes, b2 + 1, "in one write (setAll)");

        // failed write: store unchanged
        stores.of(p).failWriteIn = 1;
        Check.eq(cs.set(p, one(Field.RACE, "Orc"), t0, 300).result(), CardStore.Result.SAVE_FAILED, "a failing disk is reported");
        Check.eq(cs.read(p).card().get(Field.RACE), "Dwarf", "and nothing changed");

        // set on a player with no card creates it in the same write
        UUID q = UUID.randomUUID();
        int wq = stores.of(q).writes;
        Check.that(cs.set(q, one(Field.RACE, "Human"), t0, 300).ok(), "set without a card");
        Check.eq(stores.of(q).writes, wq + 1, "creation and change in one write");
        Check.eq(cs.read(q).card().get(Field.NAME), "defaultName", "the rest is default");

        // unknown version: kept, never overwritten
        UUID u = UUID.randomUUID();
        stores.of(u).values.put("card.version", "7");
        stores.of(u).values.put("card.name", "Future");
        Check.eq(cs.read(u).state(), CardStore.State.UNREADABLE, "an unknown version is unreadable");
        Check.eq(cs.ensure(u), CardStore.State.UNREADABLE, "ensure does not touch it");
        Check.eq(cs.set(u, one(Field.NAME, "Mine"), t0, 0).result(), CardStore.Result.UNREADABLE, "set refuses");
        Check.eq(stores.of(u).values.get("card.name"), "Future", "data kept");
        Check.eq(stores.of(u).values.get("card.version"), "7", "version kept");

        // card keys without a version: also kept
        UUID v = UUID.randomUUID();
        stores.of(v).values.put("card.name", "Old");
        Check.eq(cs.ensure(v), CardStore.State.UNREADABLE, "fields without a version are not overwritten");
        Check.eq(stores.of(v).values.get("card.name"), "Old", "data kept (no version)");

        // unreadable store
        UUID x = UUID.randomUUID();
        stores.of(x).unreadable = true;
        Check.eq(cs.read(x).state(), CardStore.State.UNREADABLE, "a read failure is unreadable");
        Check.eq(cs.ensure(x), CardStore.State.UNREADABLE, "ensure does not write over it");
        Check.that(stores.of(x).values.isEmpty(), "nothing written to an unreadable store");
        Check.done("CardStoreTest");
    }
}
