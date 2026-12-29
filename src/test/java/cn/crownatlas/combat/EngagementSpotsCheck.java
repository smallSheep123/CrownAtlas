package cn.crownatlas.combat;

import cn.crownatlas.combat.EngagementSpots.Request;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class EngagementSpotsCheck {
    private static final String SCENE = "qa/road/3";
    private static final UUID A = new UUID(1, 1);
    private static final UUID B = new UUID(1, 2);
    private static final UUID C = new UUID(1, 3);
    private static final String X = "-4/81/6";
    private static final String Y = "-1/81/6";
    private static final String Z = "-2/81/8";
    private static final EngagementSpots EMPTY = EngagementSpots.empty(SCENE);

    private static void check(boolean ok) {
        if (!ok) throw new AssertionError();
    }

    private static void reject(Runnable test, Class<? extends RuntimeException> expected) {
        try {
            test.run();
            throw new AssertionError("Accepted malformed input or mutable state");
        } catch (RuntimeException actual) {
            if (!expected.isInstance(actual)) throw actual;
        }
    }

    private static Request bid(UUID actor, String... choices) {
        return new Request(actor, 5, List.of(choices));
    }

    private static EngagementSpots plan(EngagementSpots old, long tick, Request... requests) {
        return old.propose(SCENE, tick, List.of(requests)).orElseThrow();
    }

    private static EngagementSpots load(EngagementSpots state) {
        return new EngagementSpots(state.scene(), state.tick(), new HashMap<>(state.assigned()));
    }

    // Independent search, each actor may wait or take any unused candidate.
    private static int best(List<Request> bids, int i, HashSet<String> taken) {
        if (i == bids.size()) return 0;
        int max = best(bids, i + 1, taken);
        for (String spot : bids.get(i).choices()) {
            if (taken.add(spot)) {
                max = Math.max(max, 1 + best(bids, i + 1, taken));
                taken.remove(spot);
            }
        }
        return max;
    }

    private static void exhaustive() {
        for (int mask = 0; mask < 512; mask++) {
            List<Request> bids = new ArrayList<>();
            int edge = 1;
            for (UUID actor : List.of(A, B, C)) {
                List<String> choices = new ArrayList<>();
                for (String spot : List.of(X, Y, Z)) {
                    if ((mask & edge) != 0) choices.add(spot);
                    edge <<= 1;
                }
                bids.add(new Request(actor, 1, choices));
            }
            var first = EMPTY.propose(SCENE, 1, bids).orElseThrow();
            var result = first.assigned();
            check(result.size() == best(bids, 0, new HashSet<>()));
            check(result.size() == new HashSet<>(result.values()).size());
            for (Request bid : bids) {
                if (result.containsKey(bid.actor())) check(bid.choices().contains(result.get(bid.actor())));
            }
            Collections.reverse(bids);
            check(EMPTY.propose(SCENE, 1, bids).orElseThrow().equals(first));
            check(load(first).propose(SCENE, 2, bids).orElseThrow().assigned().equals(result));
        }
    }

    public static void main(String[] args) {
        var two = plan(EMPTY, 5, bid(B, X), bid(A, X, Y));
        check(two.assigned().equals(Map.of(A, Y, B, X)));
        check(List.copyOf(two.assigned().keySet()).equals(List.of(A, B)));
        check(two.propose(SCENE, 5, List.of()).isEmpty());
        check(load(two).propose(SCENE, 4, List.of()).isEmpty());
        check(two.propose("qa/road/4", 6, List.of()).isEmpty());
        var stable = plan(load(two), 6, bid(B, Y, X), bid(A, X, Y));
        check(stable.assigned().equals(two.assigned()));
        check(plan(stable, 7, bid(A, X), bid(B), bid(C, X)).assigned().equals(Map.of(A, X)));
        check(plan(stable, 7).assigned().isEmpty());
        check(plan(EMPTY, 5, bid(A, X, Y), bid(B, Y, Z), bid(C, X))
                .assigned().equals(Map.of(A, Y, B, Z, C, X)));
        check(plan(EMPTY, 5, bid(C, X), bid(B, X), bid(A, X, Y))
                .assigned().equals(Map.of(A, Y, B, X)));
        var longest = new Request(C, 4, List.of(X));
        check(plan(EMPTY, 5, bid(A, X), longest).assigned().equals(Map.of(C, X)));
        check(plan(EMPTY, 0, new Request(A, 0, List.of(X))).assigned().containsKey(A));
        check(plan(two, Long.MAX_VALUE, bid(A, Z)).propose(SCENE, Long.MAX_VALUE, List.of()).isEmpty());

        var options = new ArrayList<>(List.of(X));
        var immutable = new Request(A, 1, options);
        options.clear();
        check(immutable.choices().equals(List.of(X)));
        var saved = new HashMap<>(two.assigned());
        var copy = new EngagementSpots(SCENE, 5, saved);
        saved.clear();
        check(copy.equals(two));
        reject(() -> immutable.choices().clear(), UnsupportedOperationException.class);
        reject(() -> copy.assigned().entrySet().iterator().next().setValue(Z), UnsupportedOperationException.class);
        reject(() -> bid(null, X), NullPointerException.class);
        reject(() -> bid(A, " "), IllegalArgumentException.class);
        reject(() -> bid(A, X, X), IllegalArgumentException.class);
        reject(() -> new Request(A, -1, List.of()), IllegalArgumentException.class);
        reject(() -> plan(EMPTY, 4, bid(A, X)), IllegalArgumentException.class);
        reject(() -> plan(EMPTY, 5, bid(B, X), bid(B, Y)), IllegalArgumentException.class);
        reject(() -> plan(EMPTY, -1), IllegalArgumentException.class);
        reject(() -> EngagementSpots.empty(" "), IllegalArgumentException.class);
        reject(() -> new EngagementSpots(SCENE, -2, Map.of()), IllegalArgumentException.class);
        reject(() -> new EngagementSpots(SCENE, -1, Map.of(A, X)), IllegalArgumentException.class);
        reject(() -> new EngagementSpots(SCENE, 5, Map.of(A, X, C, X)), IllegalArgumentException.class);
        reject(() -> new EngagementSpots(SCENE, 5, Map.of(A, " ")), IllegalArgumentException.class);
        exhaustive();
        System.out.println("EngagementSpotsCheck OK 512 graphs, priority, blocked spots, replay, reload");
    }
}
