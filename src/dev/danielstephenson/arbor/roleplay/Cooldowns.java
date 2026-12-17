package dev.danielstephenson.arbor.roleplay;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** A per-key cooldown (right-click card views: one per viewer). Time is passed in, so tests need no clock. */
final class Cooldowns {
    private final Map<UUID, Long> last = new HashMap<>();

    /** True and starts the window when the key is free; false (window untouched) while it runs. */
    synchronized boolean tryUse(UUID key, long nowMillis, long windowMillis) {
        Long at = last.get(key);
        if (at != null && nowMillis - at < windowMillis && nowMillis >= at) {
            return false;
        }
        last.put(key, nowMillis);
        return true;
    }

    synchronized void forget(UUID key) {
        last.remove(key);
    }
}
