package cn.crownatlas;

import java.util.List;

/** Surveyed ground on the clerk's side of the road. Having a fixed
 * address also means the sign cannot move into a player's garden if its
 * original spot is no longer clear. Coordinates refer to the first air cell. */
record CoachStand(int from,int to,int x,int y,int z,boolean turf) {
    static final List<CoachStand> ALL=List.of(
            new CoachStand(0,1,-4,79,-121,false),
            new CoachStand(1,0,-85,108,-645,false),
            new CoachStand(1,2,-92,118,-887,false),
            new CoachStand(2,1,-65,152,-1340,false),
            new CoachStand(0,5,-119,79,4,true),
            new CoachStand(5,0,-711,109,-109,true),
            new CoachStand(5,78,-943,119,-112,false),
            new CoachStand(78,5,-2877,72,-268,false),
            new CoachStand(0,3,188,74,-4,true),
            new CoachStand(3,0,697,71,42,true),
            new CoachStand(3,158,950,69,34,false),
            new CoachStand(158,3,2046,71,42,false));
}
