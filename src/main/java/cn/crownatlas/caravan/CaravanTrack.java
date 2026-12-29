package cn.crownatlas.caravan;

import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/** One empty cart on an immutable route. Distances are thousandths of a block. */
public record CaravanTrack(Trip trip, Owner owner, long revision, long runtime, long progress) {
    public enum Owner { ENTITY, DISTANT }

    public record Trip(UUID cart, long journey, String dimension, String route,
                       long length, List<UUID> crew) {
        public Trip {
            Objects.requireNonNull(cart);
            crew = List.copyOf(crew);
            if (journey <= 0 || dimension.isBlank() || route.isBlank() || length <= 0
                    || Set.copyOf(crew).size() != crew.size()) {
                throw new IllegalArgumentException("Invalid journey");
            }
        }
    }

    /** Identifies the exact version being replaced, even after returning to the same owner. */
    public record Ticket(UUID cart, long journey, Owner owner, long revision) {}

    public CaravanTrack {
        Objects.requireNonNull(owner);
        if (revision < 0 || runtime < 0 || progress < 0 || progress > trip.length) {
            throw new IllegalArgumentException("Invalid track");
        }
    }

    public Ticket ticket() {
        return new Ticket(trip.cart, trip.journey, owner, revision);
    }

    public boolean arrived() {
        return progress == trip.length;
    }

    /** The old owner advances [runtime, through), then yields to next at the same boundary. */
    public CaravanTrack advance(Ticket expected, long through, long speed, Owner next) {
        Objects.requireNonNull(next);
        if (!ticket().equals(expected) || arrived()) return this;
        if (through < runtime || speed < 0) throw new IllegalArgumentException("Invalid interval");
        if (through == runtime && next == owner) return this;

        long elapsed = through - runtime;
        long left = trip.length - progress;
        long newRevision = Math.incrementExact(revision);
        if (speed > 0) {
            // Compare before multiplying. A long absence must not wrap the distance or arrival time.
            long ticksToEnd = 1 + (left - 1) / speed;
            if (elapsed >= ticksToEnd) {
                return new CaravanTrack(trip, next, newRevision, runtime + ticksToEnd, trip.length);
            }
        }
        return new CaravanTrack(trip, next, newRevision, through, progress + elapsed * speed);
    }
}
