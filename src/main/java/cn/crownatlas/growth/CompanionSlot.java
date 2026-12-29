package cn.crownatlas.growth;

import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/** A voluntary travelling companion, independent of any army roster. */
public record CompanionSlot(UUID player, long sequence, Optional<UUID> companion, Mode mode) {
    public enum Mode { ALONE, FOLLOW, STAY }
    public enum Request { INVITE, FOLLOW, STAY, PART }
    public enum Choice { ACCEPT, DECLINE, REFUSE_DANGER }

    public CompanionSlot {
        Objects.requireNonNull(player);
        Objects.requireNonNull(mode);
        if (sequence < 0 || companion.isEmpty() != (mode == Mode.ALONE)
                || companion.filter(player::equals).isPresent()) {
            throw new IllegalArgumentException("Invalid companion slot");
        }
    }

    public static CompanionSlot empty(UUID player) {
        return new CompanionSlot(player, 0, Optional.empty(), Mode.ALONE);
    }

    /** A issues one ordered stream per player, including declined attempts. */
    public CompanionSlot apply(long event, UUID person, Request request, Choice decision) {
        Objects.requireNonNull(person);
        Objects.requireNonNull(request);
        Objects.requireNonNull(decision);
        if (event <= sequence) return this;
        if (event - sequence != 1 || player.equals(person)) throw new IllegalArgumentException("Invalid request");

        if (request == Request.INVITE && companion.isEmpty() && decision == Choice.ACCEPT) {
            return new CompanionSlot(player, event, Optional.of(person), Mode.FOLLOW);
        }
        if (companion.filter(person::equals).isEmpty() || request == Request.INVITE) {
            return new CompanionSlot(player, event, companion, mode);
        }
        if (request == Request.PART) return new CompanionSlot(player, event, Optional.empty(), Mode.ALONE);

        Mode next = switch (decision) {
            case ACCEPT -> request == Request.FOLLOW ? Mode.FOLLOW : Mode.STAY;
            case REFUSE_DANGER -> Mode.STAY;
            case DECLINE -> mode;
        };
        return new CompanionSlot(player, event, companion, next);
    }
}
