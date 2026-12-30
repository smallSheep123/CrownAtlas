package cn.crownatlas;

import java.util.UUID;

/** One traveller, never an entry in a player's roster. A meeting changes
 * nothing until both sides agree to the same choice in the same revision. */
record CompanionPact(UUID owner, long revision) {
    enum Choice {
        INVITE, PART, NIGHT, DANGER, BUSY;
        boolean actionable() { return this == INVITE || this == PART; }
    }

    static final CompanionPact FREE = new CompanionPact(null, 0);
    private static final UUID NIL = new UUID(0, 0);

    CompanionPact {
        if (revision < 0 || revision == Long.MAX_VALUE || (owner != null) != (revision % 2 == 1)
                || owner != null && owner.equals(NIL))
            throw new IllegalArgumentException("Invalid travelling agreement");
    }

    Choice partOnly(UUID visitor) {
        return owner != null && owner.equals(visitor) ? Choice.PART : Choice.BUSY;
    }

    Choice offer(UUID visitor, boolean daytime, boolean danger, boolean occupied) {
        if (visitor == null || NIL.equals(visitor) || revision == Long.MAX_VALUE - 1) return Choice.BUSY;
        if (owner != null) return partOnly(visitor);
        if (danger) return Choice.DANGER;
        if (occupied) return Choice.BUSY;
        return daytime ? Choice.INVITE : Choice.NIGHT;
    }

    CompanionPact confirm(UUID visitor, long expected, Choice choice, Choice current) {
        if (expected != revision || choice == null || !choice.actionable() || choice != current
                || offer(visitor, true, false, false) != choice) return this;
        return new CompanionPact(choice == Choice.INVITE ? visitor : null, revision + 1);
    }
}
