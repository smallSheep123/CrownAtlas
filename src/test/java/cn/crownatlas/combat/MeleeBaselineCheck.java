package cn.crownatlas.combat;

import java.util.HashSet;
import java.util.List;

/** Public BlockCrown d32a0c2 observations only. Nothing here is shipped in the mod. */
public final class MeleeBaselineCheck {
    private record Swing(String name, int contact, int end, double reach, double cosine) {
        Swing {
            if (name.isBlank() || contact <= 0 || contact >= end || !Double.isFinite(reach)
                    || reach <= 0 || !(cosine >= -1 && cosine <= 1)) {
                throw new IllegalArgumentException("Invalid observation");
            }
        }
    }

    private static final List<Swing> OBSERVED = List.of(
            new Swing("CUT", 8, 18, 2.78, .15),
            new Swing("REVERSE", 8, 18, 2.78, .15),
            new Swing("CHOP", 11, 21, 2.78, .58),
            new Swing("THRUST", 7, 17, 3.65, .55),
            new Swing("BASH", 6, 16, 2.47, .15),
            new Swing("RIPOSTE", 6, 16, 2.95, .55),
            new Swing("BREAK", 14, 27, 3.08, .90),
            new Swing("JAB", 8, 18, 2.72, .67));

    public static void main(String[] args) throws ReflectiveOperationException {
        var names = new HashSet<String>();
        for (Swing s : OBSERVED) {
            check(names.add(s.name), "duplicate action");
            check(s.end - s.contact == (s.name.equals("BREAK") ? 13 : 10), s.name);
        }
        check(names.size() == 8, "missing sample");
        reject(() -> new Swing("invalid", 8, 8, 1, 0));
        reject(() -> new Swing("invalid", 1, 2, Double.NaN, 0));
        reject(() -> new Swing("invalid", 1, 2, 1, Double.POSITIVE_INFINITY));
        if (args.length == 0) {
            System.out.println("MeleeBaselineCheck: 8 fixture invariants OK, legacy comparison not requested");
        } else if (args.length == 1 && args[0].equals("--legacy")) {
            comparePublicBuild();
            System.out.println("MeleeBaselineCheck: 8 actions, contact edges, guard, reply and reattach OK");
        } else {
            throw new IllegalArgumentException("Expected no arguments or --legacy");
        }
    }

    /** Reflection keeps this optional test free of compile-time links to the old project. */
    private static void comparePublicBuild() throws ReflectiveOperationException {
        var motion = Class.forName("cn.blockcrown.sim.Motion");
        var fencing = Class.forName("cn.blockcrown.sim.Fencing");
        var delay = motion.getMethod("delay", int.class);
        var duration = motion.getMethod("duration", int.class);
        var reach = motion.getMethod("reach", int.class);
        var hit = motion.getMethod("within", int.class, double.class, double.class);
        var stamp = motion.getMethod("stamp", long.class, long.class, int.class);
        var elapsed = motion.getMethod("elapsedOnAttach", long.class, long.class);
        for (Swing s : OBSERVED) {
            int code = motion.getField(s.name).getInt(null);
            check(delay.invoke(null, code).equals(s.contact), s.name + " delay");
            check(duration.invoke(null, code).equals(s.end), s.name + " duration");
            check(reach.invoke(null, code).equals(s.reach), s.name + " reach");
            double edge = s.reach * s.reach;
            check((boolean) hit.invoke(null, code, edge, s.cosine), s.name + " inclusive");
            check(!(boolean) hit.invoke(null, code, Math.nextUp(edge), 1d), s.name + " outside");
            check(!(boolean) hit.invoke(null, code, edge, Math.nextDown(s.cosine)), s.name + " turned");
            check(!(boolean) hit.invoke(null, code, Double.NaN, 1d), s.name + " bad distance");
            check((boolean) hit.invoke(null, code, Math.nextDown(.36), -1d), s.name + " close exception");
            check(!(boolean) hit.invoke(null, code, .36d, -1d), s.name + " close boundary");
            long first = (long) stamp.invoke(null, 0L, 700L, code);
            check(!stamp.invoke(null, first, 700L, code).equals(first), s.name + " repeated swing");
            check(elapsed.invoke(null, first, 704L).equals(4), s.name + " reattach");
            check(elapsed.invoke(null, first, 900L).equals(s.end), s.name + " expired");
        }

        int cut = motion.getField("CUT").getInt(null);
        var guard = fencing.getMethod("canCheck", int.class, int.class, double.class);
        for (int held : new int[]{1, 2, 10, 11}) {
            check(guard.invoke(null, cut, held, 1d).equals(held == 2 || held == 10), "held " + held);
        }
        check(!(boolean) guard.invoke(null, cut, 5, .48d), "guard at threshold");
        check((boolean) guard.invoke(null, cut, 5, Math.nextUp(.48)), "guard just inside");
        check(!(boolean) guard.invoke(null, cut, 5, Double.NaN), "invalid facing");
        var window = Class.forName("cn.blockcrown.sim.Fencing$Window");
        var exchange = window.getConstructor().newInstance();
        var block = window.getMethod("check", int.class, int.class, int.class, int.class, double.class);
        var ready = window.getMethod("ready", int.class, int.class);
        var answer = window.getMethod("answer", int.class, int.class, float.class);
        check((boolean) block.invoke(exchange, 40, 71, cut, 5, 1d), "first guard");
        check((boolean) ready.invoke(exchange, 63, 71), "last return tick");
        check(!(boolean) ready.invoke(exchange, 64, 71), "expired return");
        check(answer.invoke(exchange, 44, 72, 8f).equals(0f), "wrong opponent");
        check(answer.invoke(exchange, 45, 71, 8f).equals(4f), "capped answer");
        check(answer.invoke(exchange, 45, 71, 8f).equals(0f), "duplicate answer");
        check(!(boolean) block.invoke(exchange, 54, 72, cut, 5, 1d), "cooldown");
        check((boolean) block.invoke(exchange, 55, 72, cut, 5, 1d), "cooldown over");
    }

    private static void check(boolean ok, String label) {
        if (!ok) throw new AssertionError(label);
    }

    private static void reject(Runnable action) {
        try {
            action.run();
            throw new AssertionError("Bad sample accepted");
        } catch (IllegalArgumentException expected) {
            // A malformed row cannot become a baseline.
        }
    }
}
