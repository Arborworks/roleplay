package dev.danielstephenson.arbor.roleplay;

import dev.danielstephenson.arbor.api.ModConfig;

/** The config values, read once at load and again when arbor reloads the file. */
record Settings(int localRadius, int whisperRadius, int yellRadius, int emoteRadius, int oocRadius, int nameCooldown,
        boolean rightClickCard, boolean chatEnabled, int birdSpeed, boolean logChat, int maxLength,
        String localColor, String whisperColor, String yellColor, String emoteColor, String oocColor) {

    static final int MAX_RADIUS = 1000;

    static int clamp(int v, int lo, int hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    private static final java.util.Set<String> NAMES = java.util.Set.of("black", "dark_blue", "dark_green", "dark_aqua", "dark_red",
            "dark_purple", "gold", "gray", "dark_gray", "blue", "green", "aqua", "red", "light_purple", "yellow", "white");

    /** The colour when the game knows it (a name or {@code #rrggbb}), else the fallback: a typo must never cost a chat line. */
    static String colour(String raw, String fallback) {
        String v = raw == null ? "" : raw.strip().toLowerCase(java.util.Locale.ROOT);
        return NAMES.contains(v) || v.matches("#[0-9a-f]{6}") ? v : fallback;
    }

    static Settings read(ModConfig c) {
        return new Settings(
                clamp(c.getInt("localChatRadius", 25), 1, MAX_RADIUS),
                clamp(c.getInt("whisperChatRadius", 2), 1, MAX_RADIUS),
                clamp(c.getInt("yellChatRadius", 50), 1, MAX_RADIUS),
                clamp(c.getInt("emoteRadius", 25), 1, MAX_RADIUS),
                clamp(c.getInt("localOOCChatRadius", 25), 1, MAX_RADIUS),
                clamp(c.getInt("changeNameCooldown", 300), 0, 86_400),
                c.getBoolean("rightClickToViewCard", true),
                c.getBoolean("chatFeaturesEnabled", true),
                clamp(c.getInt("birdSpeed", 20), 0, 10_000),
                c.getBoolean("logChat", true),
                clamp(c.getInt("maxMessageLength", 256), 1, 1000),
                colour(c.get("localChatColor", "gray"), "gray"),
                colour(c.get("whisperChatColor", "blue"), "blue"),
                colour(c.get("yellChatColor", "red"), "red"),
                colour(c.get("emoteColor", "gray"), "gray"),
                colour(c.get("localOOCChatColor", "gray"), "gray"));
    }
}
