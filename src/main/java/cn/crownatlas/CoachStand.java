package cn.crownatlas;

import java.util.List;

/** Surveyed ground on the clerk's side of the road. Having a fixed
 * address also means the sign cannot move into a player's garden if its
 * original spot is no longer clear. Coordinates refer to the first air cell. */
record CoachStand(int from,int to,int x,int y,int z,boolean unpaved) {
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
            new CoachStand(158,3,2046,71,42,false),
            new CoachStand(115,123,7753,107,8778,false),
            new CoachStand(123,115,9304,88,8930,false),
            new CoachStand(123,134,9543,83,8922,true),
            new CoachStand(134,123,11601,71,8000,true),
            new CoachStand(134,135,11725,71,8116,false),
            new CoachStand(135,134,12053,82,10641,false),
            new CoachStand(135,136,12051,82,10951,false),
            new CoachStand(136,135,12688,210,12461,false),
            new CoachStand(107,115,5303,86,8249,true),
            new CoachStand(115,107,7385,92,8854,false));
}
