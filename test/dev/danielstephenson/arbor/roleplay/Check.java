package dev.danielstephenson.arbor.roleplay;

/** Tiny assertion helper for the plain-main tests. */
final class Check {
    static int failures;

    private Check() { }

    static void that(boolean ok, String what) {
        System.out.println((ok ? "ok   " : "FAIL ") + what);
        if (!ok) {
            failures++;
        }
    }

    static void eq(Object got, Object want, String what) {
        boolean ok = java.util.Objects.equals(got, want);
        that(ok, ok ? what : what + " (got " + got + ", wanted " + want + ")");
    }

    static void done(String name) {
        if (failures > 0) {
            System.out.println(name + ": " + failures + " FAILED");
            System.exit(1);
        }
        System.out.println(name + ": all passed");
    }
}
