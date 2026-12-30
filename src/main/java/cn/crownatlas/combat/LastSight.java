package cn.crownatlas.combat;

import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/** A single NPC's last confirmed sighting, local to one world and dimension. Never grants an attack. */
public record LastSight(Life observer, long sequence, long tick, Optional<Mark> mark) {
    public record Life(UUID id, long incarnation) {
        public Life {
            Objects.requireNonNull(id);
            if (incarnation <= 0) throw new IllegalArgumentException("Invalid life");
        }
    }

    public record Feet(double x, double y, double z) {
        public Feet {
            if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)) {
                throw new IllegalArgumentException("Invalid position");
            }
        }
    }

    public sealed interface Input permits Visible, Obscured, Stop {}

    /** A fresh observation of an eligible hostile. Only this input can update the point and time. */
    public record Visible(Life target, Feet feet, int keepTicks) implements Input {
        public Visible {
            Objects.requireNonNull(target);
            Objects.requireNonNull(feet);
            if (keepTicks < 1) throw new IllegalArgumentException("Invalid retention");
        }
    }

    /** The previous point is still safe and permitted to check. No hidden position or pose. */
    public record Obscured(Life target) implements Input {
        public Obscured {
            Objects.requireNonNull(target);
        }
    }

    public enum Stop implements Input { ARRIVED, NO_ROUTE, OUT_OF_BOUNDS, INELIGIBLE }
    public enum Intent { IGNORE, IN_VIEW, CHECK_POINT, DISENGAGE }
    public record Decision(LastSight after, Intent intent) {}

    public record Mark(Visible sighting, long seenAt) {
        public Mark {
            Objects.requireNonNull(sighting);
            if (seenAt < 0) throw new IllegalArgumentException("Invalid sighting time");
        }

        private boolean validAt(long now) {
            return now >= seenAt && now - seenAt < sighting.keepTicks;
        }
    }

    public LastSight {
        Objects.requireNonNull(observer);
        Objects.requireNonNull(mark);
        if (sequence < 0 || tick < 0 || sequence == 0 && (tick != 0 || mark.isPresent())) {
            throw new IllegalArgumentException("Invalid observation order");
        }
        mark.ifPresent(m -> {
            if (observer.id.equals(m.sighting.target.id) || !m.validAt(tick)) {
                throw new IllegalArgumentException("Invalid trail");
            }
        });
    }

    public static LastSight idle(Life observer) {
        return new LastSight(observer, 0, 0, Optional.empty());
    }

    /** Serial numbers order changes within the same server tick, including a loss of eligibility. */
    public Decision sample(Life owner, long serial, long now, Input input) {
        Objects.requireNonNull(owner);
        Objects.requireNonNull(input);
        if (!observer.equals(owner) || serial <= sequence) return new Decision(this, Intent.IGNORE);
        if (serial - sequence != 1 || now < tick) throw new IllegalArgumentException("Missing or reversed sample");
        if (input instanceof Visible seen) {
            var after = new LastSight(observer, serial, now, Optional.of(new Mark(seen, now)));
            return new Decision(after, Intent.IN_VIEW);
        }
        if (input instanceof Obscured blind && mark.isPresent()) {
            Mark last = mark.get();
            if (last.sighting.target.equals(blind.target) && last.validAt(now)) {
                return new Decision(new LastSight(observer, serial, now, mark), Intent.CHECK_POINT);
            }
        }
        return new Decision(new LastSight(observer, serial, now, Optional.empty()), Intent.DISENGAGE);
    }
}
