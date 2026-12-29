package cn.crownatlas.combat;

import java.util.Arrays;
import java.util.Comparator;
import java.util.List;

/**
 * Straight NPC attack on one floor. Signed distances start at the actor's centre,
 * in thousandths of a block. Both excursions include the whole move, even recovery.
 */
public record LungeFooting(long halfLength, long advance, long retreat) {
    public LungeFooting {
        if (halfLength <= 0 || advance < 0 || retreat < 0
                || Math.max(advance, retreat) > Long.MAX_VALUE - halfLength) {
            throw new IllegalArgumentException("Invalid attack extent");
        }
    }

    /** Ground already checked for width, height and obstacles by the world adapter. */
    public record Span(long start, long end) {
        public Span {
            if (start >= end) throw new IllegalArgumentException("Empty or reversed span");
        }
    }

    /** A return to the starting point does not make an unsupported intermediate step safe. */
    public boolean supported(List<Span> floor) {
        Span[] sorted = floor.toArray(Span[]::new);
        Arrays.sort(sorted, Comparator.comparingLong(Span::start));
        long covered = -(retreat + halfLength);
        long required = advance + halfLength;
        for (Span span : sorted) {
            if (span.start > covered) return false;
            covered = Math.max(covered, span.end);
            if (covered >= required) return true;
        }
        return false;
    }
}
