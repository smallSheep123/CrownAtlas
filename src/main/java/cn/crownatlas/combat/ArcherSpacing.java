package cn.crownatlas.combat;

import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/** One archer on one server clock. These are movement and preparation requests, never a release. */
public record ArcherSpacing(long tick, Optional<Track> track) {
    private static final long NO_AIM = -1;

    public enum Range { TOO_CLOSE, SETTLED, TOO_FAR }
    public enum Way { BACK, FORWARD }
    public enum Hands { FREE, DRAWING, BUSY }
    public enum Intent { IGNORE, WAIT, RETREAT, APPROACH, DRAW, KEEP_DRAWING, LOWER }

    public record Profile(int reaction, double near, double backTo, double advanceTo, double far) {
        public Profile {
            if (reaction <= 0 || !(0 < near && near < backTo && backTo <= advanceTo && advanceTo < far)
                    || !Double.isFinite(far)) {
                throw new IllegalArgumentException("Invalid time or spacing");
            }
        }

        private Range classify(double distance, Range prior) {
            if (distance <= near || prior == Range.TOO_CLOSE && distance < backTo) return Range.TOO_CLOSE;
            if (distance > far || prior == Range.TOO_FAR && distance > advanceTo) return Range.TOO_FAR;
            return Range.SETTLED;
        }
    }

    public record Target(UUID id, long life) {
        public Target {
            Objects.requireNonNull(id);
            if (life < 1) throw new IllegalArgumentException("Invalid life");
        }
    }

    /** Only confirmed, visible hostiles in pursuit bounds qualify. An unknown aim is not clear. */
    public record Sight(Target target, double distance, boolean clearAim) {
        public Sight {
            Objects.requireNonNull(target);
            if (!Double.isFinite(distance) || distance < 0) throw new IllegalArgumentException("Invalid distance");
        }
    }

    /** DRAWING refers only to a draw started here. Other actions, including recovery, are BUSY. */
    public record Frame(Optional<Sight> sight, Hands hands, boolean bowUsable, Set<Way> safe) {
        public Frame {
            Objects.requireNonNull(sight);
            Objects.requireNonNull(hands);
            safe = Set.copyOf(safe);
        }
    }

    public record Track(Target target, Range range, long seenSince, long aimingSince, boolean drawRequested) {
        public Track {
            Objects.requireNonNull(target);
            Objects.requireNonNull(range);
            if (seenSince < 0 || aimingSince != NO_AIM && (aimingSince < seenSince || range != Range.SETTLED)
                    || drawRequested && (range != Range.SETTLED || aimingSince != NO_AIM)) {
                throw new IllegalArgumentException("Inconsistent observation");
            }
        }
    }

    public record Decision(ArcherSpacing after, Intent intent) {}

    public ArcherSpacing {
        Objects.requireNonNull(track);
        if (tick < -1 || track.isPresent() && (track.get().seenSince > tick || track.get().aimingSince > tick)) {
            throw new IllegalArgumentException("Invalid observation clock");
        }
    }

    public static ArcherSpacing idle() {
        return new ArcherSpacing(-1, Optional.empty());
    }

    public Decision observe(long now, Profile profile, Frame frame) {
        Objects.requireNonNull(profile);
        Objects.requireNonNull(frame);
        if (now < 0) throw new IllegalArgumentException("Invalid tick");
        if (now <= tick) return new Decision(this, Intent.IGNORE);
        boolean drawing = frame.hands == Hands.DRAWING;
        if (frame.sight.isEmpty()) {
            return new Decision(new ArcherSpacing(now, Optional.empty()), drawing ? Intent.LOWER : Intent.WAIT);
        }

        Sight seen = frame.sight.get();
        Track prior = track.filter(t -> tick == now - 1 && t.target.equals(seen.target)).orElse(null);
        Range range = profile.classify(seen.distance, prior == null ? Range.SETTLED : prior.range);
        long since = prior == null ? now : prior.seenSince;
        boolean ready = range == Range.SETTLED && frame.bowUsable && seen.clearAim;
        long aiming = NO_AIM;
        Intent intent = Intent.WAIT;
        if (drawing) {
            intent = ready && prior != null && prior.drawRequested ? Intent.KEEP_DRAWING : Intent.LOWER;
        } else if (frame.hands == Hands.FREE) {
            if (ready) {
                aiming = prior != null && prior.aimingSince != NO_AIM ? prior.aimingSince : now;
                if (now - aiming >= profile.reaction) {
                    intent = Intent.DRAW;
                    aiming = NO_AIM;
                }
            } else if (now - since >= profile.reaction) {
                if (range == Range.TOO_CLOSE && frame.safe.contains(Way.BACK)) intent = Intent.RETREAT;
                if (range == Range.TOO_FAR && frame.bowUsable && frame.safe.contains(Way.FORWARD)) {
                    intent = Intent.APPROACH;
                }
            }
        }
        var next = new Track(seen.target, range, since, aiming,
                intent == Intent.DRAW || intent == Intent.KEEP_DRAWING);
        return new Decision(new ArcherSpacing(now, Optional.of(next)), intent);
    }
}
