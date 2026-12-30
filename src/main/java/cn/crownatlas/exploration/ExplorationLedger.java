package cn.crownatlas.exploration;

import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.OptionalLong;
import java.util.UUID;

/** One world, owned by the server thread. Only confirmed visits to fixed places belong here. */
public final class ExplorationLedger {
    public static final int VERSION = 1;

    public record Key(UUID player, String dimension, String placeId) {
        public Key {
            Objects.requireNonNull(player, "player");
            if (!dimension.matches("[a-z0-9_.-]+:[a-z0-9_./-]+")) {
                throw new IllegalArgumentException("Expected a namespaced dimension");
            }
            if (placeId.isEmpty() || placeId.codePoints().anyMatch(c ->
                    Character.isWhitespace(c) || Character.isSpaceChar(c) || Character.isISOControl(c)
                    || Character.getType(c) == Character.SURROGATE)) {
                throw new IllegalArgumentException("Invalid stable place ID");
            }
        }
    }

    public record Visit(Key key, long firstTick) {
        public Visit {
            Objects.requireNonNull(key, "key");
            if (firstTick < 0) throw new IllegalArgumentException("Negative game tick");
        }
    }

    private static final Comparator<Key> ORDER = Comparator.comparing(Key::player)
            .thenComparing(Key::dimension).thenComparing(Key::placeId);

    /** Canonicalize imports too. Even identical duplicate keys indicate a damaged snapshot. */
    public record Snapshot(int version, List<Visit> visits) {
        public Snapshot {
            if (version != VERSION) throw new IllegalArgumentException("Unknown version " + version);
            visits = List.copyOf(visits).stream().sorted(Comparator.comparing(Visit::key, ORDER)).toList();
            for (int i = 1; i < visits.size(); i++) {
                if (visits.get(i - 1).key().equals(visits.get(i).key())) {
                    throw new IllegalArgumentException("Duplicate visit key");
                }
            }
        }
    }

    private final Map<Key, Long> firstTicks = new HashMap<>();

    /** Called only after the server confirms physical arrival. A replay never rewrites history. */
    public boolean arrive(Key key, long gameTick) {
        Visit visit = new Visit(key, gameTick);
        return firstTicks.putIfAbsent(visit.key(), visit.firstTick()) == null;
    }

    public OptionalLong firstVisit(Key key) {
        Long tick = firstTicks.get(Objects.requireNonNull(key, "key"));
        return tick == null ? OptionalLong.empty() : OptionalLong.of(tick);
    }

    public Snapshot snapshot() {
        return new Snapshot(VERSION, firstTicks.entrySet().stream()
                .map(entry -> new Visit(entry.getKey(), entry.getValue())).toList());
    }

    public static ExplorationLedger restore(Snapshot snapshot) {
        ExplorationLedger ledger = new ExplorationLedger();
        for (Visit visit : snapshot.visits()) ledger.firstTicks.put(visit.key(), visit.firstTick());
        return ledger;
    }
}
