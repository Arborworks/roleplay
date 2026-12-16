package dev.danielstephenson.arbor.roleplay;

/** Cleaning of player-typed text: no control or formatting characters, single spaces, a length cap. */
final class Clean {
    private Clean() { }

    /** One line: control, format and section-sign characters become spaces, runs of spaces collapse, the ends are trimmed, at most {@code max} chars. */
    static String line(String raw, int max) {
        if (raw == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder(Math.min(raw.length(), max + 2));
        boolean space = true; // leading spaces are dropped
        for (int i = 0; i < raw.length(); i++) {
            char c = raw.charAt(i);
            boolean bad = Character.isISOControl(c) || c == '§' || Character.getType(c) == Character.FORMAT
                    || Character.isWhitespace(c) || Character.isSpaceChar(c);
            if (bad) {
                if (!space) {
                    sb.append(' ');
                    space = true;
                }
            } else {
                sb.append(c);
                space = false;
            }
        }
        int len = sb.length();
        if (len > 0 && sb.charAt(len - 1) == ' ') {
            sb.setLength(--len);
        }
        if (len > max) {
            int cut = Math.max(0, max);
            if (cut > 0 && Character.isHighSurrogate(sb.charAt(cut - 1))) {
                cut--; // never split a surrogate pair
            }
            sb.setLength(cut);
            while (sb.length() > 0 && sb.charAt(sb.length() - 1) == ' ') {
                sb.setLength(sb.length() - 1);
            }
        }
        return sb.toString();
    }
}
