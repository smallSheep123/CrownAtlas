package cn.crownatlas.combat;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.TreeMap;
import java.util.UUID;

/** Exclusive destination suggestions for one local encounter. Does not move entities. */
public record EngagementSpots(String scene, long tick, Map<UUID, String> assigned) {
    /** Already filtered and ranked in world space by the server. An empty list means wait. */
    public record Request(UUID actor, long waitingSince, List<String> choices) {
        public Request {
            Objects.requireNonNull(actor);
            choices = List.copyOf(choices);
            if (waitingSince < 0 || choices.stream().anyMatch(String::isBlank)
                    || new HashSet<>(choices).size() != choices.size()) {
                throw new IllegalArgumentException("Invalid request");
            }
        }
    }

    public EngagementSpots {
        assigned = Collections.unmodifiableMap(new TreeMap<>(assigned));
        if (scene.isBlank() || tick < -1 || tick == -1 && !assigned.isEmpty()
                || assigned.values().stream().anyMatch(String::isBlank)
                || new HashSet<>(assigned.values()).size() != assigned.size()) {
            throw new IllegalArgumentException("Invalid encounter");
        }
    }

    public static EngagementSpots empty(String scene) {
        return new EngagementSpots(scene, -1, Map.of());
    }

    /** One complete batch per running tick. A missing actor or destination loses its old claim. */
    public Optional<EngagementSpots> propose(String key, long now, List<Request> requests) {
        if (now < 0) throw new IllegalArgumentException("Negative clock");
        if (!scene.equals(key) || now <= tick) return Optional.empty();

        var ordered = new ArrayList<>(requests);
        ordered.sort(Comparator.comparingLong(Request::waitingSince).thenComparing(Request::actor));
        Map<UUID, List<String>> choices = new HashMap<>();
        Map<UUID, String> result = new TreeMap<>();
        Map<String, UUID> occupants = new HashMap<>();
        for (Request request : ordered) {
            UUID actor = request.actor;
            if (request.waitingSince > now || choices.containsKey(actor)) {
                throw new IllegalArgumentException("Future or duplicate request");
            }
            var ranked = new ArrayList<>(request.choices);
            String prior = assigned.get(actor);
            if (prior != null && ranked.remove(prior)) ranked.add(0, prior);
            choices.put(actor, ranked);
            assign(actor, choices, result, occupants);
        }
        return Optional.of(new EngagementSpots(scene, now, result));
    }

    /** Find a shortest reassignment chain to a free spot. Never evict an earlier actor to make room. */
    private static void assign(UUID actor, Map<UUID, List<String>> choices,
                               Map<UUID, String> result, Map<String, UUID> occupants) {
        var queue = new ArrayDeque<UUID>();
        Map<String, UUID> via = new HashMap<>();
        queue.add(actor);
        while (!queue.isEmpty()) {
            UUID current = queue.remove();
            for (String spot : choices.get(current)) {
                if (via.putIfAbsent(spot, current) != null) continue;
                UUID occupant = occupants.get(spot);
                if (occupant != null) {
                    queue.add(occupant);
                    continue;
                }
                // Only change the assignment after finding room for everyone in the chain.
                for (String next = spot; next != null; ) {
                    UUID moving = via.get(next);
                    occupants.put(next, moving);
                    next = result.put(moving, next);
                }
                return;
            }
        }
    }
}
