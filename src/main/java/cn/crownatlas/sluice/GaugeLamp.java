package cn.crownatlas.sluice;

import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/** One physical lamp. Only explicit server uses advance its sequence or consume oil. */
public record GaugeLamp(UUID id, long sequence, long oil) {
    public enum Cover { CLEAR_WATER, DRY, MURKY, UNKNOWN }
    public enum Outcome { IGNORED, INSUFFICIENT, LIT, READABLE }

    public record Mark(UUID reader, String dimension, String site, long revision) {
        public Mark {
            Objects.requireNonNull(reader);
            if (dimension.isBlank() || site.isBlank() || revision < 0) {
                throw new IllegalArgumentException("Invalid mark");
            }
        }
    }

    /** Distance from the reader to the submerged mark, in blocks. */
    public record View(Mark observed, Mark current, double distance, Cover cover, boolean clearPath) {
        public View {
            Objects.requireNonNull(observed);
            Objects.requireNonNull(current);
            Objects.requireNonNull(cover);
            if (!Double.isFinite(distance) || distance < 0) throw new IllegalArgumentException("Invalid distance");
        }

        private boolean readable(double reach) {
            return observed.equals(current) && clearPath && distance <= reach && cover == Cover.CLEAR_WATER;
        }
    }

    /** Cost and reach are server parameters, independent of day time and rendering. */
    public record Use(UUID lamp, long sequence, long cost, double reach, Optional<View> view) {
        public Use {
            Objects.requireNonNull(lamp);
            Objects.requireNonNull(view);
            if (sequence <= 0 || cost <= 0 || !Double.isFinite(reach) || reach <= 0) {
                throw new IllegalArgumentException("Invalid lamp use");
            }
        }
    }

    /** A readable mark still requires a personal observation at the actual gate. */
    public record Decision(GaugeLamp after, Outcome outcome, Optional<Mark> mark) {}

    public GaugeLamp {
        Objects.requireNonNull(id);
        if (oil < 0 || sequence < 0) throw new IllegalArgumentException("Invalid lamp state");
    }

    public Decision use(Use use) {
        if (!id.equals(use.lamp) || use.sequence - 1 != sequence) {
            return new Decision(this, Outcome.IGNORED, Optional.empty());
        }
        if (oil < use.cost) {
            return new Decision(new GaugeLamp(id, use.sequence, oil), Outcome.INSUFFICIENT, Optional.empty());
        }
        var next = new GaugeLamp(id, use.sequence, oil - use.cost);
        var mark = use.view.filter(v -> v.readable(use.reach)).map(View::current);
        return new Decision(next, mark.isPresent() ? Outcome.READABLE : Outcome.LIT, mark);
    }
}
