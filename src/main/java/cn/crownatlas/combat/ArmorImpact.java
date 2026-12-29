package cn.crownatlas.combat;

import java.util.Objects;
import java.util.UUID;

/** Snapshot of one defender. Health and raw damage are hundredths of one health point. */
public record ArmorImpact(UUID target, long life, long resolved, int health) {
    public ArmorImpact {
        Objects.requireNonNull(target);
        if (life < 1 || resolved < 0 || health < 0) {
            throw new IllegalArgumentException("Invalid defender");
        }
    }

    /** Server orders confirmed, unguarded impacts per defender and life, starting at one. */
    public record Strike(UUID target, long life, long ordinal, int power, int penetration) {
        public Strike {
            Objects.requireNonNull(target);
            if (life < 1 || ordinal < 1 || power < 1 || penetration < 0) {
                throw new IllegalArgumentException("Invalid strike");
            }
        }

        /** Each effective armor point absorbs 1/40, up to 24/40. Round damage up once. */
        public int damage(int armor) {
            if (armor < 0) throw new IllegalArgumentException("Negative armor");
            int protection = Math.min(24, Math.max(0, armor - penetration));
            return (int) (((long) power * (40 - protection) + 39) / 40);
        }
    }

    public boolean down() {
        return health == 0;
    }

    /** A rejected proposal consumes no ordinal. Future ordinals must be retried in order. */
    public ArmorImpact hit(Strike strike, int armor) {
        int damage = strike.damage(armor);
        if (down() || !target.equals(strike.target) || life != strike.life
                || strike.ordinal - 1 != resolved) return this;
        return new ArmorImpact(target, life, strike.ordinal, Math.max(0, health - damage));
    }
}
