package cn.crownatlas.service;

import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/** One player's current in-person application. The authority still owns the actual service record. */
public record ServiceConsent(UUID player, long lastSession, Optional<Form> pending) {
    public enum Action { ENLIST, RETIRE }

    /** Stable camp and legion identifiers. A revision changes when the disclosed terms change. */
    public record Desk(String camp, String legion, long revision) {
        public Desk {
            if (camp.isBlank() || legion.isBlank() || revision < 1) {
                throw new IllegalArgumentException("Invalid recruiting desk");
            }
        }
    }

    /** The term is new for enlistment and the existing term for retirement. */
    public record Form(UUID player, long session, Desk desk, UUID term, Action action) {
        public Form {
            Objects.requireNonNull(player);
            Objects.requireNonNull(desk);
            Objects.requireNonNull(term);
            Objects.requireNonNull(action);
            if (session < 1) throw new IllegalArgumentException("Invalid session");
        }
    }

    public record Posting(String legion, UUID term) {
        public Posting {
            Objects.requireNonNull(term);
            if (legion.isBlank()) throw new IllegalArgumentException("Invalid legion");
        }
    }

    /** Empty desk means the meeting ended. Routine offers and travel never count as a binding duty. */
    public record Visit(UUID player, Optional<Desk> desk, Optional<Posting> serving,
                        boolean atPeace, boolean bindingDuty) {
        public Visit {
            Objects.requireNonNull(player);
            Objects.requireNonNull(desk);
            Objects.requireNonNull(serving);
        }

        private boolean permits(Form form) {
            if (!player.equals(form.player) || bindingDuty || !form.desk.equals(desk.orElse(null))) return false;
            return switch (form.action) {
                case ENLIST -> serving.isEmpty();
                case RETIRE -> atPeace && serving.filter(p -> p.legion.equals(form.desk.legion)
                        && p.term.equals(form.term)).isPresent();
            };
        }
    }

    /** Commit the consumed session and, if present, the permitted change in the same server operation. */
    public record Decision(ServiceConsent after, Optional<Form> approved) {}

    public ServiceConsent {
        Objects.requireNonNull(player);
        Objects.requireNonNull(pending);
        if (lastSession < 0 || pending.filter(f -> !player.equals(f.player) || f.session != lastSession).isPresent()) {
            throw new IllegalArgumentException("Inconsistent session");
        }
    }

    /** Restore only the per-player counter. An open conversation does not survive disconnection. */
    public static ServiceConsent resume(UUID player, long lastSession) {
        return new ServiceConsent(player, lastSession, Optional.empty());
    }

    /** Server-issued session numbers increase even for refused presentations. Showing a form never signs it. */
    public ServiceConsent present(Form form, Visit now, boolean recallDutyShown) {
        if (!player.equals(form.player) || !player.equals(now.player) || form.session <= lastSession) return this;
        boolean informed = form.action == Action.RETIRE || recallDutyShown;
        return new ServiceConsent(player, form.session,
                informed && now.permits(form) ? Optional.of(form) : Optional.empty());
    }

    /** Call on departure, loss of the meeting or a change in eligibility, including a formal recall. */
    public ServiceConsent refresh(Visit now) {
        if (!player.equals(now.player) || pending.isEmpty() || now.permits(pending.get())) return this;
        return resume(player, lastSession);
    }

    /** Empty selection closes the form. A matching session has at most one answer, including a refusal. */
    public Decision answer(UUID sender, long session, Optional<Action> selection, Visit now) {
        Objects.requireNonNull(selection);
        if (!player.equals(sender) || !player.equals(now.player) || pending.isEmpty() || session != lastSession) {
            return new Decision(this, Optional.empty());
        }
        var accepted = pending.filter(form -> selection.filter(form.action::equals).isPresent() && now.permits(form));
        return new Decision(resume(player, lastSession), accepted);
    }
}
