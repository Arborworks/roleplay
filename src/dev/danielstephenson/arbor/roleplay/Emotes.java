package dev.danielstephenson.arbor.roleplay;

/**
 * Splits an emote written between asterisks out of a local chat line. Only the first pair counts; a later pair
 * that repeats the first exactly is removed too, other later pairs stay as typed. A pair with nothing (or only
 * spaces) inside is not an emote and the line is left as typed.
 */
final class Emotes {
    private Emotes() { }

    /** {@code spoken} may be empty (the line was only an emote); {@code emote} is empty when there is none. */
    record Split(String spoken, String emote) { }

    static Split split(String text) {
        int open = text.indexOf('*');
        int close = open < 0 ? -1 : text.indexOf('*', open + 1);
        if (open < 0 || close < 0) {
            return new Split(text, "");
        }
        String rawInner = text.substring(open + 1, close);
        String emote = rawInner.strip();
        if (emote.isEmpty()) {
            return new Split(text, "");
        }
        String after = text.substring(close + 1).replace("*" + rawInner + "*", " ");
        String spoken = (text.substring(0, open) + " " + after).replaceAll("\\s+", " ").strip();
        return new Split(spoken, emote);
    }
}
