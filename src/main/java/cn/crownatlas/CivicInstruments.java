package cn.crownatlas;

import static cn.crownatlas.Civic.SIDES;
import static java.lang.Math.*;
import static net.minecraft.core.Direction.*;
import static net.minecraft.world.level.block.Blocks.*;

/** The two instrument yards share the flat apron at the foot of the ramp.
 * Floor marks are flush inlays. Leave the centre five files, z=9 walk,
 * outer strips and stepped rear entirely to PublicCourt and Civic. */
final class CivicInstruments {
    private CivicInstruments(){}

    static void assay(PublicCourt q){
        var s=q.s;
        if(s.near(-8,4,4))balance(q);
        if(s.near(8,4,4))testBay(q);
    }

    // The two pans hang clear of the loading deck. A single post takes
    // the load, with the axle captured between the two copper cheeks.
    private static void balance(PublicCourt q){
        var s=q.s;
        s.box(-12,0,2,-4,0,4,SPRUCE_PLANKS);
        for(int k:SIDES){
            s.box(-12,0,3+k,-4,0,3+k,s.aligned(q.wood,true));
            s.stair(-8,1,3+k,DEEPSLATE_BRICK_STAIRS,k<0?SOUTH:NORTH);
            s.put(-8,5,3+k,WAXED_CUT_COPPER);
        }
        s.box(-9,1,3,-7,1,3,q.base);
        s.column(-8,3,2,5,q.wood);
        s.box(-12,6,3,-4,6,3,s.aligned(q.wood,true));
        s.put(-8,6,3,WAXED_EXPOSED_CUT_COPPER);
        s.put(-8,7,3,WAXED_CUT_COPPER_SLAB);
        for(int k:SIDES){
            int x=-8+3*k;
            for(int j:SIDES)s.column(x+j,3,3,5,CHAIN);
            s.box(x-1,2,3,x+1,2,3,POLISHED_BLACKSTONE);
            s.stair(x,2,2,POLISHED_BLACKSTONE_STAIRS,SOUTH);
            s.stair(x,2,4,POLISHED_BLACKSTONE_STAIRS,NORTH);
            s.put(x,3,3,k<0?RAW_COPPER_BLOCK:IRON_BLOCK);
        }
        s.put(-11,1,1,q.base);
        s.put(-11,2,1,LANTERN);
        // Leave a full aisle at z=5 behind the pans. Bound the copper
        // with two sleepers, keeping the lamp on the old shipment.
        for(int z=6;z<=7;z++){
            s.box(-9,1,z,-6,1,z,s.aligned(q.wood,true));
            s.box(-8,2,z,-7,2,z,RAW_COPPER_BLOCK);
            s.put(-9,2,z,DEEPSLATE_TILE_SLAB);
            s.put(-6,2,z,DEEPSLATE_TILE_SLAB);
        }
        s.put(-7,3,6,RAW_COPPER_BLOCK);
        s.put(-7,4,6,LANTERN);
    }

    // Dry testing under a low, one-way tiled roof. A brick rectangle
    // separates the hot work and the quench pot from the cart lane.
    private static void testBay(PublicCourt q){
        var s=q.s;
        s.box(6,0,4,11,0,7,BRICKS);
        s.box(7,0,5,10,0,6,ANDESITE);
        for(int x:new int[]{5,12}){
            q.post(x,4,6);q.post(x,7,4);
            s.box(x,4,4,x,4,7,s.aligned(q.wood,false));
            s.box(x,5,4,x,5,6,s.aligned(q.wood,false));
        }
        s.box(5,6,4,12,6,4,s.aligned(q.wood,true));
        s.box(5,4,7,12,4,7,s.aligned(q.wood,true));
        for(int z=3;z<=8;z++){
            int y=5+(8-z)/2;
            if((z&1)==0)s.box(5,y,z,12,y,z,s.face(z==8?WAXED_CUT_COPPER_STAIRS:q.stair,NORTH));
            else s.box(5,y,z,12,y,z,q.cap);
        }
        s.box(9,1,4,11,1,4,q.base);
        s.put(9,2,4,RAW_IRON_BLOCK);
        s.put(10,2,4,s.face(GRINDSTONE,SOUTH));
        s.put(11,2,4,WAXED_COPPER_BLOCK);
        s.put(6,1,6,q.wood);
        s.put(6,2,6,LANTERN);
        s.put(7,1,6,SMITHING_TABLE);
        s.put(8,1,6,q.base);
        s.put(8,2,6,s.face(ANVIL,EAST));
        s.put(10,1,7,WATER_CAULDRON);
        q.hang(10,6,6,2);
    }

    static void stars(PublicCourt q){
        var s=q.s;
        if(s.near(-8,4,4))sightingCircle(q);
        if(s.near(8,4,4))standard(q);
    }

    // In the amber works a low backlit sample is checked against the
    // original raw lump before wet polishing on the adjacent stone.
    static void amber(PublicCourt q){
        var s=q.s;
        if(!s.near(-8,4,4))return;
        s.box(-10,1,2,-7,1,2,s.aligned(q.wood,true));
        s.put(-10,2,2,LANTERN);
        s.put(-8,2,2,s.face(GRINDSTONE,SOUTH));
        s.put(-6,1,3,WATER_CAULDRON);
        s.box(-10,1,6,-8,1,6,POLISHED_ANDESITE);
        s.put(-9,1,6,SHROOMLIGHT);
        s.put(-10,2,6,HONEYCOMB_BLOCK);
        s.put(-9,2,6,ORANGE_STAINED_GLASS);
        s.put(-8,2,6,WAXED_CUT_COPPER_SLAB);
    }

    // Folded linen and the wash pot sit below the canvas, with a
    // separate shelf facing the existing row of iron instruments.
    static void treatment(PublicCourt q){
        var s=q.s;
        if(!s.near(-8,4,4))return;
        s.box(-10,1,4,-7,1,4,POLISHED_DIORITE);
        s.put(-10,2,4,LANTERN);
        s.put(-9,2,4,SMOOTH_QUARTZ_SLAB);
        s.put(-8,2,4,WHITE_CARPET);
        s.put(-7,2,4,LIGHT_BLUE_CARPET);
        s.put(-6,1,5,WATER_CAULDRON);
        s.box(-10,1,1,-8,1,1,s.aligned(q.wood,true));
        s.put(-9,2,1,FLOWER_POT);
        s.put(-8,2,1,POTTED_OXEYE_DAISY);
    }

    // A working loom, the draped end of the bolt and a rinse bucket.
    static void mending(PublicCourt q){
        var s=q.s;
        if(!s.near(8,4,4))return;
        s.put(6,1,5,q.wood);
        s.put(6,2,5,LANTERN);
        s.put(7,1,5,s.face(LOOM,SOUTH));
        s.box(8,1,4,10,1,5,SPRUCE_PLANKS);
        s.box(8,2,4,10,2,4,CYAN_WOOL);
        s.put(8,2,5,LIGHT_BLUE_CARPET);
        s.put(9,2,5,WHITE_CARPET);
        s.put(10,2,5,LIGHT_BLUE_CARPET);
        s.put(8,1,6,CYAN_WOOL);
        s.put(8,2,6,LIGHT_BLUE_CARPET);
        s.put(10,1,6,WATER_CAULDRON);
    }

    // A calibrated ring beneath the sight tube. The brass sight pivots
    // above a stone tripod and the plumb bob falls over the inner tick.
    private static void sightingCircle(PublicCourt q){
        var s=q.s;
        for(int i=-4;i<=4;i++)for(int j=-4;j<=4;j++){
            if(!s.owns(i-8,j+4))continue;
            int rr=i*i+j*j;
            boolean axis=i==0||j==0,diagonal=abs(i)==abs(j);
            if(rr>=13&&rr<=20)
                s.put(i-8,0,j+4,axis||diagonal?WAXED_CUT_COPPER:RED_SANDSTONE);
            else if(rr<=12&&(axis||diagonal))
                s.put(i-8,0,j+4,axis?WAXED_OXIDIZED_CUT_COPPER:CUT_SANDSTONE);
        }
        s.box(-9,1,4,-7,1,4,CUT_SANDSTONE);
        s.stair(-8,1,3,SMOOTH_SANDSTONE_STAIRS,SOUTH);
        s.stair(-8,1,5,SMOOTH_SANDSTONE_STAIRS,NORTH);
        s.column(-8,4,2,4,CHISELED_SANDSTONE);
        s.put(-8,4,4,WAXED_OXIDIZED_CUT_COPPER);
        // Overlap the rising runs by one column to avoid diagonal gaps.
        for(int i=0;i<4;i++){
            int x=-11+2*i;
            s.box(x,4+i,4,x+(i==3?1:2),4+i,4,WAXED_CUT_COPPER);
        }
        s.put(-11,4,4,POLISHED_BLACKSTONE);
        s.put(-8,5,4,GOLD_BLOCK);
        s.put(-5,7,4,WAXED_OXIDIZED_CUT_COPPER);
        s.put(-4,7,4,TINTED_GLASS);
        s.column(-6,4,3,5,CHAIN);
        s.put(-6,2,4,WAXED_EXPOSED_CUT_COPPER);
        s.put(-10,1,4,CHISELED_SANDSTONE);
        s.put(-10,2,4,LANTERN);
    }

    // Two sights share the same baseline. The long standard and the
    // drawing desk stand apart, leaving a path between their working faces.
    private static void standard(PublicCourt q){
        var s=q.s;
        s.box(9,0,1,11,0,8,CUT_SANDSTONE);
        for(int z=1;z<=8;z++){
            s.put(10,0,z,WAXED_CUT_COPPER);
            if((z&1)==0)s.put(9,0,z,RED_SANDSTONE);
        }
        for(int z:new int[]{2,7}){
            s.box(9,1,z,11,1,z,CHISELED_SANDSTONE);
            for(int x:new int[]{9,11})s.column(x,z,2,3,WAXED_EXPOSED_CUT_COPPER);
            s.put(10,3,z,WAXED_OXIDIZED_CUT_COPPER);
        }
        s.box(10,1,3,10,1,6,s.aligned(q.wood,false));
        s.box(10,2,2,10,2,7,WAXED_CUT_COPPER_SLAB);
        s.box(5,1,4,7,1,5,BIRCH_PLANKS);
        s.box(5,2,4,7,2,4,WHITE_CARPET);
        s.put(5,1,5,CARTOGRAPHY_TABLE);
        s.put(6,2,5,WHITE_CARPET);
        s.put(7,2,5,CYAN_CARPET);
        s.put(12,1,5,q.wood);
        s.put(12,2,5,LANTERN);
    }
}
