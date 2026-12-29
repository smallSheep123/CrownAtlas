package cn.crownatlas.service;

import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/** An immutable service term. Only the server can confirm awards and public troop assignments. */
public record ServiceRecord(UUID player, UUID term, long sequence, Role role, long merit,
                            Set<String> credited, int allowance, List<UUID> troops) {
    public static final int TRIAL_LIMIT = 4;
    public enum Role { CIVILIAN, SOLDIER, VETERAN, LEADER, DELEGATED, RETIRED }
    public enum Deed { COVER_RETREAT, RESCUE, HOLD_OBJECTIVE }
    public sealed interface Event permits Order, Award, Offer, Roster {}
    public enum Order implements Event { ENLIST, DELEGATE, RESUME, RELINQUISH, RETIRE }

    /** One confirmed aggregate per battle, regardless of the number of qualifying deeds. */
    public record Award(String battle, Set<Deed> deeds, long points) implements Event {
        public Award {
            deeds = Set.copyOf(deeds);
            if (battle.isBlank() || points <= 0 || deeds.isEmpty()) {
                throw new IllegalArgumentException("Invalid battle award");
            }
        }
    }

    public record Offer(long requiredMerit, boolean judgmentPassed, int authorized, boolean accepted)
            implements Event {
        public Offer {
            if (requiredMerit <= 0 || authorized < 0 || authorized > TRIAL_LIMIT) {
                throw new IllegalArgumentException("Invalid trial terms");
            }
        }
    }

    public record Roster(List<UUID> assigned) implements Event {
        public Roster {
            assigned = List.copyOf(assigned);
            if (Set.copyOf(assigned).size() != assigned.size()) {
                throw new IllegalArgumentException("Duplicate soldier");
            }
        }
    }

    public ServiceRecord {
        Objects.requireNonNull(player);
        Objects.requireNonNull(term);
        Objects.requireNonNull(role);
        credited = Set.copyOf(credited);
        troops = List.copyOf(troops);
        boolean command = role == Role.LEADER || role == Role.DELEGATED;
        if (sequence < 0 || merit < credited.size() || (merit == 0) != credited.isEmpty()
                || credited.stream().anyMatch(String::isBlank) || (role == Role.CIVILIAN && merit != 0)
                || allowance < 0 || allowance > TRIAL_LIMIT || command != (allowance > 0)
                || (command && merit == 0) || troops.size() > allowance || troops.contains(player)
                || Set.copyOf(troops).size() != troops.size()) {
            throw new IllegalArgumentException("Invalid service record");
        }
    }

    public static ServiceRecord civilian(UUID player, UUID term) {
        return new ServiceRecord(player, term, 0, Role.CIVILIAN, 0, Set.of(), 0, List.of());
    }

    public boolean canDirect(UUID troop) {
        return role == Role.LEADER && troops.contains(troop);
    }

    public ServiceRecord apply(UUID serviceTerm, long number, Event event) {
        if (!term.equals(serviceTerm) || number <= sequence || role == Role.RETIRED) return this;
        if (number - sequence != 1) throw new IllegalArgumentException("Missing service event");
        Objects.requireNonNull(event);
        if (role == Role.CIVILIAN) {
            return transition(number, event == Order.ENLIST ? Role.SOLDIER : role, 0, List.of());
        }
        if (event instanceof Award award && !credited.contains(award.battle)) {
            var battles = new HashSet<>(credited);
            battles.add(award.battle);
            return new ServiceRecord(player, term, number, role, Math.addExact(merit, award.points),
                    battles, allowance, troops);
        }
        if (event instanceof Offer offer && (role == Role.SOLDIER || role == Role.VETERAN)
                && merit >= offer.requiredMerit && offer.judgmentPassed && offer.authorized > 0) {
            return offer.accepted
                    ? transition(number, Role.LEADER, offer.authorized, List.of())
                    : transition(number, Role.VETERAN, 0, List.of());
        }
        if (event instanceof Roster roster && (role == Role.LEADER || role == Role.DELEGATED)
                && roster.assigned.size() <= allowance) {
            return transition(number, role, allowance, roster.assigned);
        }
        if (event == Order.RETIRE) return transition(number, Role.RETIRED, 0, List.of());
        if (event == Order.RELINQUISH && allowance > 0) return transition(number, Role.VETERAN, 0, List.of());
        if (event == Order.DELEGATE && role == Role.LEADER) {
            return transition(number, Role.DELEGATED, allowance, troops);
        }
        if (event == Order.RESUME && role == Role.DELEGATED) {
            return transition(number, Role.LEADER, allowance, troops);
        }
        return transition(number, role, allowance, troops);
    }

    private ServiceRecord transition(long number, Role next, int limit, List<UUID> assigned) {
        return new ServiceRecord(player, term, number, next, merit, credited, limit, assigned);
    }
}
