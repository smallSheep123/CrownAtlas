package cn.crownatlas.growth;

import java.util.Objects;
import java.util.UUID;

/** Confirmed instruction for one learner and one skill, in server runtime ticks. */
public record Training(UUID learner, String skill, long required, long attended, long through) {
    public Training {
        Objects.requireNonNull(learner);
        if (skill.isBlank() || required <= 0 || attended < 0 || attended > required || through < attended) {
            throw new IllegalArgumentException("Invalid training record");
        }
    }

    public boolean learned() {
        return attended == required;
    }

    /** Process disjoint attendance intervals in order. A gap never grants training. */
    public Training practice(UUID student, String subject, long from, long until,
                             boolean volunteered, boolean mentorPresent) {
        if (from < 0 || until < from) throw new IllegalArgumentException("Reversed lesson");
        if (!learner.equals(student) || !skill.equals(subject) || learned()
                || until <= through || from == until) return this;
        if (from < through) throw new IllegalArgumentException("Overlapping lessons");
        long credit = volunteered && mentorPresent ? Math.min(required - attended, until - from) : 0;
        return new Training(learner, skill, required, attended + credit, until);
    }
}
