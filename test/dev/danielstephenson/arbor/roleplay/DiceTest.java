package dev.danielstephenson.arbor.roleplay;

import java.util.Random;

/** Dice notation and its limits. */
public final class DiceTest {
    static Dice.Spec ok(String in) {
        return Dice.parse(in).spec();
    }

    public static void main(String[] args) {
        Check.eq(ok(""), new Dice.Spec(1, 20, 0), "no argument is a d20");
        Check.eq(ok("20"), new Dice.Spec(1, 20, 0), "legacy 20");
        Check.eq(ok("d20"), new Dice.Spec(1, 20, 0), "d20");
        Check.eq(ok("2d6"), new Dice.Spec(2, 6, 0), "2d6");
        Check.eq(ok("1d20+5"), new Dice.Spec(1, 20, 5), "1d20+5");
        Check.eq(ok("3d8-2"), new Dice.Spec(3, 8, -2), "3d8-2");
        Check.eq(ok(" 2D6 + 1 "), new Dice.Spec(2, 6, 1), "case and spaces ignored");
        Check.eq(ok("100d10000+10000"), new Dice.Spec(100, 10000, 10000), "the limits themselves are allowed");
        Check.that(Dice.parse("101d6").spec() == null, "101 dice refused");
        Check.that(Dice.parse("0d6").spec() == null, "0 dice refused");
        Check.that(Dice.parse("d10001").spec() == null, "d10001 refused");
        Check.that(Dice.parse("d1").spec() == null, "d1 refused");
        Check.that(Dice.parse("1d6+10001").spec() == null, "modifier 10001 refused");
        Check.that(Dice.parse("999999999999").spec() == null, "huge bare number refused, no exception");
        Check.that(Dice.parse("2d6+").spec() == null, "dangling sign refused");
        Check.that(Dice.parse("sword").spec() == null, "words refused");
        Check.that(Dice.parse("-5").spec() == null, "negative bare number refused");
        Check.that(Dice.parse("d6\n").error() == null, "trailing newline is whitespace");
        Check.that(Dice.parse("2d6").error() == null && Dice.parse("x").error() != null, "error text only on failure");

        Random rng = new Random(7);
        boolean inRange = true;
        for (int i = 0; i < 2000; i++) {
            Dice.Roll r = Dice.roll(new Dice.Spec(3, 6, 2), rng);
            int sum = r.dice().stream().mapToInt(Integer::intValue).sum() + 2;
            inRange &= r.total() == sum && r.total() >= 5 && r.total() <= 20 && r.dice().stream().allMatch(d -> d >= 1 && d <= 6);
        }
        Check.that(inRange, "2000 rolls of 3d6+2 stay in 5..20 and add up");
        Dice.Roll fixed = new Dice.Roll(new Dice.Spec(2, 6, 1), java.util.List.of(3, 4), 8);
        Check.eq(Dice.describe(fixed), "2d6+1: [3, 4] +1 = 8", "description with a modifier");
        Check.eq(Dice.describe(new Dice.Roll(new Dice.Spec(1, 20, -2), java.util.List.of(10), 8)), "1d20-2: [10] -2 = 8", "description with a negative modifier");
        Check.done("DiceTest");
    }
}
