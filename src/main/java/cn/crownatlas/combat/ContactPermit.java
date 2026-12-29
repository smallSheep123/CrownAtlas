package cn.crownatlas.combat;

import java.util.HashSet;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/** One server-authorized attack segment. Only the selected source can report physical contacts. */
public record ContactPermit(Segment segment, String owner, long opens, long expires,
                            long lastContact, Set<UUID> touched) {
    public enum Contact { NO_COLLISION, GUARDED, PROTECTED, HIT }

    public record Segment(UUID actor, long life, long action, int part) {
        public Segment {
            Objects.requireNonNull(actor);
            if (life < 1 || action < 1 || part < 0) throw new IllegalArgumentException("Invalid segment");
        }
    }

    public record Target(UUID id, long life) {
        public Target {
            Objects.requireNonNull(id);
            if (life < 1) throw new IllegalArgumentException("Invalid target lifetime");
        }
    }

    public record Report(Segment segment, String owner, Target target, long tick, Contact contact) {
        public Report {
            Objects.requireNonNull(segment);
            Objects.requireNonNull(target);
            Objects.requireNonNull(contact);
            if (owner.isBlank() || tick < 0) throw new IllegalArgumentException("Invalid report");
        }
    }

    /** Even a stopped hit consumes its contact. Only HIT can request a damage ordinal. */
    public record Proposal(ContactPermit after, boolean requestDamage) {}

    public ContactPermit {
        Objects.requireNonNull(segment);
        touched = Set.copyOf(touched);
        if (owner.isBlank() || opens < 0 || expires <= opens || touched.contains(segment.actor)
                || (touched.isEmpty() ? lastContact != -1 : lastContact < opens || lastContact >= expires)) {
            throw new IllegalArgumentException("Invalid contact window or history");
        }
    }

    public static ContactPermit open(Segment segment, String owner, long opens, long expires) {
        return new ContactPermit(segment, owner, opens, expires, -1, Set.of());
    }

    /** now and current come from the authoritative world, not from a packet. */
    public Proposal consider(long now, Target current, Report report) {
        Objects.requireNonNull(current);
        if (now < 0) throw new IllegalArgumentException("Negative clock");
        if (now != report.tick || now < opens || now >= expires || now < lastContact
                || !segment.equals(report.segment) || !owner.equals(report.owner)
                || !current.equals(report.target) || current.id.equals(segment.actor)
                || report.contact == Contact.NO_COLLISION || touched.contains(current.id)) {
            return new Proposal(this, false);
        }
        Set<UUID> next = new HashSet<>(touched);
        next.add(current.id);
        ContactPermit after = new ContactPermit(segment, owner, opens, expires, now, next);
        return new Proposal(after, report.contact == Contact.HIT);
    }
}
