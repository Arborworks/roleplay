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
                c.get("localChatColor", "gray"),
                c.get("whisperChatColor", "blue"),
                c.get("yellChatColor", "red"),
                c.get("emoteColor", "gray"),
                c.get("localOOCChatColor", "gray"));
    }
}
