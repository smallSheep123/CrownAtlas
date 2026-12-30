package cn.crownatlas;

import java.util.List;

/** Surveyed paving stones on the clerk's side of the road. Having a fixed
 * address also means the sign cannot move into a player's garden if its
 * original spot is no longer clear. Coordinates refer to the first air cell. */
record CoachStand(int from,int to,int x,int y,int z) {
    static final List<CoachStand> ALL=List.of(
            new CoachStand(0,1,-4,79,-121),
            new CoachStand(1,0,-85,108,-645),
            new CoachStand(1,2,-92,118,-887),
            new CoachStand(2,1,-65,152,-1340));
}
