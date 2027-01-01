package cn.crownatlas;

import net.minecraft.world.phys.Vec3;

/** Independent endpoints and server-accepted foot positions from two single-player surveys. */
public final class HouseStepsCheck {
    private static int checks;

    private static void require(boolean passed) {
        if (!passed) throw new AssertionError("house step case " + (checks + 1));
        checks++;
    }

    private static void bounds() {
        var zero = Vec3.ZERO;
        for (int side : new int[]{-1, 1}) {
            for (double distance : new double[]{Math.nextDown(1d), 1, Math.nextUp(1d)}) {
                var east = new Vec3(distance * side, 0, 0);
                var south = new Vec3(0, 0, distance * side);
                require(AtlasSmokeHouseSteps.coast(east,zero) == (distance >= 1));
                require(AtlasSmokeHouseSteps.coast(south,zero) == (distance >= 1));
            }
        }
        require(!AtlasSmokeHouseSteps.coast(new Vec3(0, 3, 0),zero));
        require(AtlasSmokeHouseSteps.coast(new Vec3(.6, 0, -.8),zero));
        require(!AtlasSmokeHouseSteps.coast(zero,zero));
        require(new Vec3(0, Math.nextDown(2d), 0).lengthSqr() < 4);
        require(!(new Vec3(0, 2, 0).lengthSqr() < 4));
        require(!(new Vec3(Double.NaN, 0, 0).lengthSqr() < 4));
    }

    private static void fourthCrossing() {
        // Original report from 6fba740, with no packet trace.
        var old = new Vec3(72.18751672896987,83.75,1.1659372425340861);
        var end = new Vec3(74.21097884233458,83.84375,1.1712081617168764);
        require(Math.abs(old.distanceTo(end) - 2.025639595118399) < 1e-12);
        require(!(old.distanceToSqr(end) < 4));

        // BRegHouseStall02, server END 8548 to 8549. Eleven ordinary moves in the same interval.
        var start = new Vec3(71.95026999645093,83.75,1.1677228311876435);
        var moves = new Vec3[]{
                new Vec3(72.11219866603479,83.75,1.1685308464781181),
                new Vec3(72.29861041898218,83.75,1.1690382083835071),
                new Vec3(72.4983900771889,83.75,1.1695173837217312),
                new Vec3(72.70546870597508,83.75,1.1699777680151786),
                new Vec3(72.91653266077937,83.75,1.1704193612638494),
                new Vec3(73.12977268561987,83.75,1.1708421634221087),
                new Vec3(73.34420092077447,83.75,1.1712461744899565),
                new Vec3(73.55927799477224,83.75,1.171631394421758),
                new Vec3(73.774709299772,83.78125,1.1720260099215827),
                new Vec3(73.9903338980962,83.8125,1.172448812079842),
                new Vec3(74.20606390608019,83.84375,1.172899800850901)
        };
        var previous = start;
        for (int i = 0; i < moves.length; i++) {
            var here = moves[i];
            require(previous.distanceTo(here) < .218);
            require(!AtlasSmokeHouseSteps.coast(here,previous));
            require(AtlasSmokeHouseSteps.coast(here,start) == (i >= 5));
            require(!AtlasSmokeHouseSteps.coast(here,here));
            previous = here;
        }
        require(start.distanceToSqr(moves[8]) < 4);
        require(!(start.distanceToSqr(moves[9]) < 4));
        require(!(start.distanceToSqr(moves[10]) < 4));
        require(Math.abs(start.distanceTo(previous) - 2.2577471129945805) < 1e-12);
    }

    public static void main(String[] args) {
        bounds();
        fourthCrossing();
        System.out.println("HouseStepsCheck " + checks + " checks");
    }
}
