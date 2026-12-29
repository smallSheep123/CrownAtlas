package cn.crownatlas.combat;

import cn.crownatlas.combat.ContactPermit.*;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import static cn.crownatlas.combat.ContactPermit.Contact.*;

public final class ContactPermitCheck {
    private static final UUID ACTOR = new UUID(3, 1);
    private static final Target FIRST = new Target(new UUID(3, 2), 1);
    private static final Target SECOND = new Target(new UUID(3, 3), 2);
    private static final Segment SLASH = new Segment(ACTOR, 3, 14, 0);
    private static final String OWNER = "bettercombat";

    private static void check(boolean expected) {
        if (!expected) throw new AssertionError();
    }

    private static void invalid(Runnable f) {
        try {
            f.run();
            throw new AssertionError("Invalid data accepted");
        } catch (IllegalArgumentException expected) {
            // Rejected.
        }
    }

    private static ContactPermit restore(ContactPermit p) {
        return new ContactPermit(p.segment(), p.owner(), p.opens(), p.expires(), p.lastContact(), p.touched());
    }

    private static Report hit(Target target, long tick) {
        return new Report(SLASH, OWNER, target, tick, HIT);
    }

    private static void refused(ContactPermit p, long now, Target current, Report sample) {
        Proposal result = p.consider(now, current, sample);
        check(!result.requestDamage() && result.after() == p);
    }

    public static void main(String[] args) {
        var first = ContactPermit.open(SLASH, OWNER, 50, 53);
        refused(first, 49, FIRST, hit(FIRST, 49));
        refused(first, 53, FIRST, hit(FIRST, 53));
        refused(first, 51, FIRST, hit(FIRST, 50));
        refused(first, 51, FIRST, hit(FIRST, 52));
        refused(first, 50, SECOND, hit(FIRST, 50));
        refused(first, 50, new Target(FIRST.id(), 2), hit(FIRST, 50));
        Target self = new Target(ACTOR, 3);
        refused(first, 50, self, hit(self, 50));
        for (Segment other : new Segment[] {new Segment(ACTOR, 3, 14, 1), new Segment(ACTOR, 2, 14, 0),
                new Segment(ACTOR, 3, 13, 0), new Segment(new UUID(4, 1), 3, 14, 0)}) {
            refused(first, 50, FIRST, new Report(other, OWNER, FIRST, 50, HIT));
            check(ContactPermit.open(other, OWNER, 50, 53).consider(50, FIRST,
                    new Report(other, OWNER, FIRST, 50, HIT)).requestDamage());
        }
        var initial = first.consider(50, FIRST, hit(FIRST, 50));
        check(initial.requestDamage() && first.touched().isEmpty());
        var after = restore(initial.after());
        refused(after, 50, FIRST, hit(FIRST, 50));
        refused(after, 52, FIRST, hit(FIRST, 52));
        Target revived = new Target(FIRST.id(), 2);
        refused(after, 52, revived, hit(revived, 52));
        var sweep = after.consider(50, SECOND, hit(SECOND, 50));
        check(sweep.requestDamage() && sweep.after().touched().size() == 2);
        check(first.consider(52, FIRST, hit(FIRST, 52)).requestDamage());
        refused(first.consider(52, FIRST, hit(FIRST, 52)).after(), 51, SECOND, hit(SECOND, 51));

        int samples = 0;
        for (String owner : new String[] {"minecraft", OWNER, "epicfight", "projectile"}) {
            for (Contact outcome : Contact.values()) {
                for (int time = 49; time <= 53; time++) {
                    var p = ContactPermit.open(SLASH, owner, 50, 53);
                    for (String src : new String[] {"minecraft", OWNER, "epicfight", "projectile"}) {
                        if (!src.equals(owner)) refused(p, time, FIRST, new Report(SLASH, src, FIRST, time, HIT));
                    }
                    var proposal = p.consider(time, FIRST, new Report(SLASH, owner, FIRST, time, outcome));
                    boolean within = time == 50 || time == 51 || time == 52;
                    check(proposal.requestDamage() == (within && outcome == HIT));
                    boolean used = within && outcome != NO_COLLISION;
                    check(proposal.after().touched().contains(FIRST.id()) == used);
                    var loaded = restore(proposal.after());
                    if (used) {
                        refused(loaded, 52, FIRST, new Report(SLASH, owner, FIRST, 52, HIT));
                    } else if (time == 50) {
                        check(loaded.consider(51, FIRST, new Report(SLASH, owner, FIRST, 51, HIT)).requestDamage());
                    }
                    samples++;
                }
            }
        }
        Set<UUID> mutable = new HashSet<>(Set.of(FIRST.id()));
        var copy = new ContactPermit(SLASH, OWNER, 50, 53, 50, mutable);
        mutable.clear();
        check(copy.touched().contains(FIRST.id()));
        try {
            copy.touched().clear();
            throw new AssertionError("Leaked contact set");
        } catch (UnsupportedOperationException expected) {
            // Immutable.
        }
        invalid(() -> new Segment(ACTOR, 0, 1, 0));
        invalid(() -> new Segment(ACTOR, 1, 1, -1));
        invalid(() -> new Target(FIRST.id(), 0));
        invalid(() -> ContactPermit.open(SLASH, " ", 1, 2));
        invalid(() -> ContactPermit.open(SLASH, OWNER, 1, 1));
        invalid(() -> new ContactPermit(SLASH, OWNER, 50, 53, 53, Set.of(FIRST.id())));
        invalid(() -> new ContactPermit(SLASH, OWNER, 50, 53, -1, Set.of(FIRST.id())));
        invalid(() -> new ContactPermit(SLASH, OWNER, 50, 53, 50, Set.of()));
        invalid(() -> new ContactPermit(SLASH, OWNER, 50, 53, 50, Set.of(ACTOR)));
        invalid(() -> first.consider(-1, FIRST, hit(FIRST, 50)));
        var end = ContactPermit.open(SLASH, OWNER, Long.MAX_VALUE - 1, Long.MAX_VALUE);
        check(end.consider(Long.MAX_VALUE - 1, FIRST, hit(FIRST, Long.MAX_VALUE - 1)).requestDamage());
        refused(end, Long.MAX_VALUE, FIRST, hit(FIRST, Long.MAX_VALUE));
        System.out.println("ContactPermitCheck OK combinations=" + samples + " ownership, block, replay, expiry");
    }
}
