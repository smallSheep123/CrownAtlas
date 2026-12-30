package cn.crownatlas.combat;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/** One defender life. Observe once at the end of each server tick, after resolving contacts. */
public record GuardRhythm(long tick, long lastNumber, Optional<History> history) {
    // Allow six ticks to decide, then five to raise, one for tick ordering and one for an early blow.
    private static final int LEAD = 7;
    private static final int MIN_GAP = 6 + LEAD;
    private static final int MAX_GAP = 40;

    public record Opponent(UUID id, long life, long weaponRevision) {
        public Opponent {
            Objects.requireNonNull(id);
            if (life < 0 || weaponRevision < 0) throw new IllegalArgumentException("Invalid opponent");
        }
    }

    /** Monotonic number assigned by the authority for contacts against this defender. */
    public record Contact(long number, long tick, Opponent attacker) {
        public Contact {
            Objects.requireNonNull(attacker);
            if (number <= 0 || tick < 0) throw new IllegalArgumentException("Invalid contact");
        }
    }

    public record History(Opponent opponent, List<Long> ticks) {
        public History {
            Objects.requireNonNull(opponent);
            ticks = List.copyOf(ticks);
            if (ticks.isEmpty() || ticks.size() > 3 || ticks.get(0) < 0) {
                throw new IllegalArgumentException("Invalid history");
            }
            for (int i = 1; i < ticks.size(); i++) {
                long gap = ticks.get(i) < 0 ? -1 : ticks.get(i) - ticks.get(i - 1);
                if (gap < MIN_GAP || gap > MAX_GAP) {
                    throw new IllegalArgumentException("Invalid interval");
                }
            }
            if (ticks.size() == 3 && !regular(ticks.get(0), ticks.get(1), ticks.get(2))) {
                throw new IllegalArgumentException("Irregular prediction");
            }
        }

        private static boolean regular(long a, long b, long c) {
            return Math.abs((b - a) - (c - b)) <= 1;
        }

        private long last() {
            return ticks.get(ticks.size() - 1);
        }

        private long firstGap() {
            return ticks.get(1) - ticks.get(0);
        }

        private long secondGap() {
            return ticks.get(2) - ticks.get(1);
        }

        private long expiresAfter() {
            return ticks.size() < 3 ? MAX_GAP : Math.min(firstGap(), secondGap()) - LEAD;
        }

        private Attempt predict(long number, long now) {
            // Do not round both boundaries down when the two observed gaps differ by one tick.
            long remaining = Math.max(firstGap(), secondGap()) + 1 - (now - last());
            return now > Long.MAX_VALUE - remaining ? null : new Attempt(opponent, number, now, now + remaining);
        }

        private History append(long now) {
            long gap = now - last();
            if (gap < MIN_GAP || gap > MAX_GAP) return new History(opponent, List.of(now));
            if (ticks.size() == 2 && regular(ticks.get(0), last(), now)) {
                return new History(opponent, List.of(ticks.get(0), last(), now));
            }
            return new History(opponent, List.of(last(), now));
        }
    }

    /** Start only now. Release after the last covered tick or on the first interruption. */
    public record Attempt(Opponent opponent, long number, long start, long through) {
        public Attempt {
            Objects.requireNonNull(opponent);
            if (number <= 0 || start < 0 || through < start
                    || through - start < LEAD + 1 || through - start > LEAD + 2) {
                throw new IllegalArgumentException("Invalid shield request");
            }
        }
    }

    public record Decision(GuardRhythm after, Optional<Attempt> raise) {}

    public GuardRhythm {
        Objects.requireNonNull(history);
        if (tick < -1 || lastNumber < 0 || (tick == -1 && lastNumber != 0)) {
            throw new IllegalArgumentException("Invalid observation clock");
        }
        if (history.isPresent()) {
            History h = history.get();
            if (h.ticks.size() > lastNumber || tick < h.last() || tick - h.last() >= h.expiresAfter()) {
                throw new IllegalArgumentException("Inconsistent history");
            }
        }
    }

    public static GuardRhythm empty() {
        return new GuardRhythm(-1, 0, Optional.empty());
    }

    /**
     * In view means the same hostile, in front, in reach and unobstructed.
     * A contact is an already resolved melee hit or block. No input or upcoming move is supplied.
     */
    public Decision observe(long now, Optional<Opponent> inView, Optional<Contact> contact, boolean canRaise) {
        Objects.requireNonNull(inView);
        Objects.requireNonNull(contact);
        if (now < 0) throw new IllegalArgumentException("Negative tick");
        if (now <= tick) return new Decision(this, Optional.empty());
        if (contact.isPresent() && contact.get().tick > now) throw new IllegalArgumentException("Future contact");

        History h = history.filter(old -> tick == now - 1 && inView.filter(old.opponent::equals).isPresent())
                .orElse(null);
        long number = lastNumber;
        Attempt raise = null;
        Contact fresh = contact.filter(c -> c.number > lastNumber && c.tick == now).orElse(null);
        if (fresh != null) {
            number = fresh.number;
            if (inView.filter(fresh.attacker::equals).isEmpty()) {
                h = null;
            } else {
                h = h == null ? new History(fresh.attacker, List.of(now)) : h.append(now);
            }
        } else if (h != null && now - h.last() >= h.expiresAfter()) {
            // Consume even a refused request. Never retry on recovery, reload or a later swing.
            if (h.ticks.size() == 3 && canRaise) raise = h.predict(number, now);
            h = null;
        }
        return new Decision(new GuardRhythm(now, number, Optional.ofNullable(h)), Optional.ofNullable(raise));
    }
}
