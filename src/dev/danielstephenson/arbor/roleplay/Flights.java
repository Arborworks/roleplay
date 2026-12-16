package dev.danielstephenson.arbor.roleplay;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** The messenger birds in the air: at most one per sender. */
final class Flights {
    /** One bird. {@code cancel} stops its landing timer (set by whoever scheduled it). */
    static final class Flight {
        final UUID sender;
        final String senderName;
        final UUID recipient;
        final String recipientName;
        final String text;
        Runnable cancel = () -> { };

        Flight(UUID sender, String senderName, UUID recipient, String recipientName, String text) {
            this.sender = sender;
            this.senderName = senderName;
            this.recipient = recipient;
            this.recipientName = recipientName;
            this.text = text;
        }
    }

    private final Map<UUID, Flight> bySender = new LinkedHashMap<>();

    /** Ticks a bird needs for {@code distance} blocks at {@code speed} blocks per second (at least 1); -1 when the speed is below 1. */
    static long delayTicks(double distance, int speed) {
        if (speed < 1) {
            return -1;
        }
        return Math.max(1, (long) Math.ceil(distance / speed * 20.0));
    }

    /** False (nothing changed) when the sender already has a bird in the air. */
    synchronized boolean start(Flight f) {
        if (bySender.containsKey(f.sender)) {
            return false;
        }
        bySender.put(f.sender, f);
        return true;
    }

    synchronized boolean inFlight(UUID sender) {
        return bySender.containsKey(sender);
    }

    /** Removes and returns the sender's bird, or null. */
    synchronized Flight land(UUID sender) {
        return bySender.remove(sender);
    }

    /** Removes and returns every bird headed for the recipient. */
    synchronized List<Flight> removeFor(UUID recipient) {
        List<Flight> out = new ArrayList<>();
        bySender.values().removeIf(f -> {
            if (f.recipient.equals(recipient)) {
                out.add(f);
                return true;
            }
            return false;
        });
        return out;
    }

    /** Removes and returns every bird. */
    synchronized List<Flight> clear() {
        List<Flight> out = new ArrayList<>(bySender.values());
        bySender.clear();
        return out;
    }
}
