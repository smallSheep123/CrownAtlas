package cn.crownatlas.combat;

import cn.crownatlas.combat.ArmorImpact.Strike;
import java.util.UUID;

public final class ArmorImpactCheck {
    private static final UUID TARGET = new UUID(5, 7);

    private static Strike blade(long ordinal) {
        return new Strike(TARGET, 2, ordinal, 600, 0);
    }

    private static void check(boolean ok) {
        if (!ok) throw new AssertionError();
    }

    private static void invalid(Runnable sample) {
        try {
            sample.run();
            throw new AssertionError("Invalid input accepted");
        } catch (IllegalArgumentException expected) {
            // Rejected before use.
        }
    }

    private static void sequence(int armor, int... health) {
        ArmorImpact defender = new ArmorImpact(TARGET, 2, 0, 2000);
        int ordinal = 0;
        for (int remaining : health) {
            Strike attack = blade(++ordinal);
            ArmorImpact applied = defender.hit(attack, armor);
            check(applied.health() == remaining && applied.resolved() == ordinal);
            check(applied.down() == (remaining == 0));
            check(applied.hit(attack, 0) == applied);
            defender = new ArmorImpact(applied.target(), applied.life(), applied.resolved(), applied.health());
            check(defender.hit(attack, armor) == defender);
        }
        check(defender.down() && defender.hit(blade(ordinal + 1), 0) == defender);
    }

    public static void main(String[] args) {
        // The same soldier and the same 6-point direct hit. No healing between hits.
        sequence(0, 1400, 800, 200, 0);
        sequence(7, 1505, 1010, 515, 20, 0);
        sequence(15, 1625, 1250, 875, 500, 125, 0);
        sequence(20, 1700, 1400, 1100, 800, 500, 200, 0);
        sequence(24, 1760, 1520, 1280, 1040, 800, 560, 320, 80, 0);
        Strike arrow = new Strike(TARGET, 2, 1, 600, 8);
        check(arrow.damage(7) == 600 && arrow.damage(8) == 600 && arrow.damage(9) == 585);
        check(arrow.damage(20) == 420 && blade(1).damage(12) == 420);
        check(blade(1).damage(23) == 255 && blade(1).damage(24) == 240 && blade(1).damage(25) == 240);
        check(new Strike(TARGET, 2, 1, 601, 0).damage(20) == 301);
        for (int hp = 299; hp <= 301; hp++) {
            ArmorImpact critical = new ArmorImpact(TARGET, 2, 0, hp).hit(blade(1), 20);
            check(critical.down() == (hp <= 300) && critical.health() == (hp == 301 ? 1 : 0));
        }
        ArmorImpact start = new ArmorImpact(TARGET, 2, 0, 2000);
        check(start.hit(new Strike(new UUID(5, 8), 2, 1, 600, 0), 0) == start);
        check(start.hit(new Strike(TARGET, 1, 1, 600, 0), 0) == start);
        check(start.hit(blade(2), 20) == start);
        ArmorImpact next = start.hit(blade(1), 20);
        check(next.hit(blade(2), 0).health() == 1100);
        check(next.hit(arrow, 0) == next);
        ArmorImpact last = new ArmorImpact(TARGET, 2, Long.MAX_VALUE, 1);
        check(last.hit(blade(Long.MAX_VALUE), 0) == last);
        check(new Strike(TARGET, 2, 1, Integer.MAX_VALUE, 0).damage(0) == Integer.MAX_VALUE);
        check(new Strike(TARGET, 2, 1, 1, 0).damage(Integer.MAX_VALUE) == 1);
        invalid(() -> new ArmorImpact(TARGET, 0, 0, 1));
        invalid(() -> new ArmorImpact(TARGET, 2, -1, 1));
        invalid(() -> new ArmorImpact(TARGET, 2, 0, -1));
        invalid(() -> blade(0));
        invalid(() -> new Strike(TARGET, 2, 1, 0, 0));
        invalid(() -> new Strike(TARGET, 2, 1, 1, -1));
        invalid(() -> start.hit(blade(1), -1));
        int samples = 0;
        for (int raw : new int[] {1, 39, 40, 41, 200, 600, 799, 2000, Integer.MAX_VALUE}) {
            for (int armor = 0; armor <= 40; armor++) {
                int prior = 0;
                for (int pierce = 0; pierce <= 40; pierce++) {
                    Strike shot = new Strike(TARGET, 2, 1, raw, pierce);
                    int actual = shot.damage(armor);
                    check(actual > 0 && actual >= prior && actual <= raw && 5L * actual >= 2L * raw);
                    check(actual >= shot.damage(armor + 1));
                    if (pierce >= armor) check(actual == raw);
                    prior = actual;
                    samples++;
                }
            }
        }
        System.out.println("ArmorImpactCheck OK samples=" + samples + " hits=4/5/6/7 cap=9");
    }
}
