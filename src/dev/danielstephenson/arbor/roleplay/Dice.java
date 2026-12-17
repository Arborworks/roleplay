package dev.danielstephenson.arbor.roleplay;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Dice notation {@code [N]d<M>[+|-K]}; a bare number is one die of that size; nothing is a d20. */
final class Dice {
    static final int MAX_COUNT = 100;
    static final int MAX_SIDES = 10_000;
    static final int MAX_MODIFIER = 10_000;
    private static final Pattern FULL = Pattern.compile("(\\d{0,4})d(\\d{1,6})(?:([+-])(\\d{1,6}))?");
    private static final Pattern BARE = Pattern.compile("\\d{1,6}");

    private Dice() { }

    record Spec(int count, int sides, int modifier) {
        String notation() {
            return count + "d" + sides + (modifier > 0 ? "+" + modifier : modifier < 0 ? Integer.toString(modifier) : "");
        }
    }

    /** Exactly one of {@code spec} and {@code error} is set. */
    record Parsed(Spec spec, String error) { }

    record Roll(Spec spec, List<Integer> dice, int total) { }

    static Parsed parse(String input) {
        String s = input == null ? "" : input.replaceAll("\\s+", "").toLowerCase(java.util.Locale.ROOT);
        if (s.isEmpty()) {
            return new Parsed(new Spec(1, 20, 0), null);
        }
        if (BARE.matcher(s).matches()) {
            return checked(1, Integer.parseInt(s), 0);
        }
        Matcher m = FULL.matcher(s);
        if (!m.matches()) {
            return new Parsed(null, "Use dice notation like 20, d20, 2d6 or 1d20+5.");
        }
        int count = m.group(1).isEmpty() ? 1 : Integer.parseInt(m.group(1));
        int sides = Integer.parseInt(m.group(2));
        int mod = m.group(4) == null ? 0 : Integer.parseInt(m.group(4));
        if ("-".equals(m.group(3))) {
            mod = -mod;
        }
        return checked(count, sides, mod);
    }

    private static Parsed checked(int count, int sides, int mod) {
        if (count < 1 || count > MAX_COUNT) {
            return new Parsed(null, "Roll between 1 and " + MAX_COUNT + " dice at a time.");
        }
        if (sides < 2 || sides > MAX_SIDES) {
            return new Parsed(null, "A die has between 2 and " + MAX_SIDES + " sides.");
        }
        if (Math.abs(mod) > MAX_MODIFIER) {
            return new Parsed(null, "The modifier can be at most " + MAX_MODIFIER + " up or down.");
        }
        return new Parsed(new Spec(count, sides, mod), null);
    }

    static Roll roll(Spec spec, Random rng) {
        List<Integer> dice = new ArrayList<>();
        int total = spec.modifier();
        for (int i = 0; i < spec.count(); i++) {
            int d = 1 + rng.nextInt(spec.sides());
            dice.add(d);
            total += d;
        }
        return new Roll(spec, dice, total);
    }

    /** {@code 2d6+1: [3, 4] +1 = 8}. */
    static String describe(Roll r) {
        StringBuilder sb = new StringBuilder(r.spec().notation()).append(": ").append(r.dice());
        if (r.spec().modifier() != 0) {
            sb.append(r.spec().modifier() > 0 ? " +" : " ").append(r.spec().modifier());
        }
        return sb.append(" = ").append(r.total()).toString();
    }
}
