package dev.danielstephenson.arbor.roleplay;

import dev.danielstephenson.arbor.api.DataStore;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;

/**
 * Character cards on top of arbor's per-player {@link DataStore}: keys {@code card.version} ({@code 1}),
 * {@code card.name}, {@code card.race}, {@code card.subculture}, {@code card.age}, {@code card.gender},
 * {@code card.religion} and {@code card.nameChanged} (millis of the last name change). A card whose version is
 * not understood, or that cannot be read, is never written to: the data is kept as it is.
 */
final class CardStore {
    enum Field {
        NAME("name", "defaultName"), RACE("race", "defaultRace"), SUBCULTURE("subculture", "defaultSubculture"),
        AGE("age", "0"), GENDER("gender", "defaultGender"), RELIGION("religion", "defaultReligion");

        final String label;
        final String fallback;

        Field(String label, String fallback) {
            this.label = label;
            this.fallback = fallback;
        }

        String key() {
            return "card." + label;
        }

        static Field of(String label) {
            for (Field f : values()) {
                if (f.label.equalsIgnoreCase(label)) {
                    return f;
                }
            }
            return null;
        }
    }

    static final String VERSION_KEY = "card.version";
    static final String VERSION = "1";
    static final String CHANGED_KEY = "card.nameChanged";
    static final int MAX_FIELD = 32;
    static final int MAX_AGE = 10_000;

    enum State { OK, MISSING, UNREADABLE }

    /** The card, when {@code state} is OK. */
    record Loaded(State state, Map<Field, String> card) { }

    enum Result { OK, UNREADABLE, EMPTY, BAD_AGE, COOLDOWN, SAVE_FAILED }

    /** {@code waitSeconds} is set for COOLDOWN; {@code field} names the field that was refused (null for UNREADABLE and SAVE_FAILED). */
    record Outcome(Result result, Field field, long waitSeconds) {
        boolean ok() {
            return result == Result.OK;
        }
    }

    private final Function<UUID, DataStore> players;

    CardStore(Function<UUID, DataStore> players) {
        this.players = players;
    }

    synchronized Loaded read(UUID who) {
        try {
            DataStore box = players.apply(who);
            String version = box.get(VERSION_KEY).orElse(null);
            if (version == null) {
                boolean any = box.keys().stream().anyMatch(k -> k.startsWith("card."));
                return new Loaded(any ? State.UNREADABLE : State.MISSING, Map.of());
            }
            if (!VERSION.equals(version)) {
                return new Loaded(State.UNREADABLE, Map.of());
            }
            Map<Field, String> card = new EnumMap<>(Field.class);
            for (Field f : Field.values()) {
                card.put(f, box.get(f.key()).orElse(f.fallback));
            }
            return new Loaded(State.OK, card);
        } catch (RuntimeException e) {
            return new Loaded(State.UNREADABLE, Map.of());
        }
    }

    /** Creates the default card when the player has none. Returns the state found (MISSING means one was just made). */
    synchronized State ensure(UUID who) {
        Loaded l = read(who);
        if (l.state() != State.MISSING) {
            return l.state();
        }
        try {
            players.apply(who).setAll(defaults());
        } catch (RuntimeException e) {
            return State.UNREADABLE;
        }
        return State.MISSING;
    }

    /** The name to speak under: the player's own until a character name is set, so nobody talks as "defaultName". */
    static String spokenName(Map<Field, String> card, String playerName) {
        String name = card.get(Field.NAME);
        return name == null || name.isBlank() || name.equals(Field.NAME.fallback) ? playerName : name;
    }

    private static Map<String, String> defaults() {
        Map<String, String> all = new HashMap<>();
        all.put(VERSION_KEY, VERSION);
        for (Field f : Field.values()) {
            all.put(f.key(), f.fallback);
        }
        return all;
    }

    /**
     * Sets some fields at once (all or nothing): every value is checked first, then one {@code setAll}. A name that is
     * the same as the current one is not a change (no cooldown, no stamp). {@code cooldownSeconds} guards real name changes.
     */
    synchronized Outcome set(UUID who, Map<Field, String> changes, long nowMillis, long cooldownSeconds) {
        Loaded l = read(who);
        if (l.state() == State.UNREADABLE) {
            return new Outcome(Result.UNREADABLE, null, 0);
        }
        Map<String, String> write = new HashMap<>();
        Map<Field, String> current = l.state() == State.OK ? l.card() : Map.of();
        if (l.state() == State.MISSING) {
            write.putAll(defaults());
        }
        boolean nameChanges = false;
        for (Map.Entry<Field, String> e : changes.entrySet()) {
            Field f = e.getKey();
            String v = Clean.line(e.getValue(), MAX_FIELD);
            if (v.isEmpty()) {
                return new Outcome(Result.EMPTY, f, 0);
            }
            if (f == Field.AGE) {
                try {
                    int age = Integer.parseInt(v);
                    if (age < 0 || age > MAX_AGE) {
                        return new Outcome(Result.BAD_AGE, f, 0);
                    }
                    v = Integer.toString(age);
                } catch (NumberFormatException ex) {
                    return new Outcome(Result.BAD_AGE, f, 0);
                }
            }
            if (f == Field.NAME && !v.equals(current.getOrDefault(Field.NAME, Field.NAME.fallback))) {
                nameChanges = true;
            }
            write.put(f.key(), v);
        }
        if (nameChanges) {
            long wait = nameWait(who, nowMillis, cooldownSeconds);
            if (wait > 0) {
                return new Outcome(Result.COOLDOWN, Field.NAME, wait);
            }
            write.put(CHANGED_KEY, Long.toString(nowMillis));
        }
        try {
            players.apply(who).setAll(write);
        } catch (RuntimeException e) {
            return new Outcome(Result.SAVE_FAILED, null, 0);
        }
        return new Outcome(Result.OK, null, 0);
    }

    private long nameWait(UUID who, long nowMillis, long cooldownSeconds) {
        long last;
        try {
            last = Long.parseLong(players.apply(who).get(CHANGED_KEY, "0"));
        } catch (RuntimeException e) {
            return 0;
        }
        if (last <= 0 || last > nowMillis) {
            return 0;
        }
        long left = last + cooldownSeconds * 1000 - nowMillis;
        return left <= 0 ? 0 : (left + 999) / 1000;
    }
}
