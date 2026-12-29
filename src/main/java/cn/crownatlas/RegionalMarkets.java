package cn.crownatlas;

import static net.minecraft.world.level.block.Blocks.*;
import static net.minecraft.core.Direction.*;
import static java.lang.Math.*;
import static cn.crownatlas.Civic.SIDES;

/** The shape of the exchange follows the goods on sale. The raised end
 * is surveyed once per court, not inferred from the current chunk. */
final class RegionalMarkets {
    private RegionalMarkets(){}
    static void paint(PublicCourt q){
        switch(q.style){
            case RIVER -> fish(q);
            case FIR -> herbs(q);
            case FROST -> winter(q);
            case GRAIN -> grain(q);
            case BAY -> sails(q);
            case SAND -> spice(q);
            case IRON -> auction(q);
            case MAPLE -> cloth(q);
            case RED -> throw new IllegalArgumentException("Clock court already assigned");
        }
    }
    // Boat basin, a second reach across the rear, fishmongers along the high side.
    private static void fish(PublicCourt q){
        var s=q.s;
        int dock=-q.high;
        q.basin(8*dock,5,4,4);
        q.basin(0,-10,11,3);
        q.wing(-dock,-5,7,false);
        q.counter(-8*dock,5,3,BARREL,SPRUCE_PLANKS);
        q.counter(-8*dock,0,3,SMOKER,SPRUCE_PLANKS);
        q.hoist(12*dock,0,-4*dock,10+q.tier,BARREL);
        // The three-wide bridge ends on both rims. Two additional quays
        // cantilever partway over the water for weighing and unloading.
        bridge(q,-10);
        for(int d:SIDES){
            for(int z=-10;z<=-7;z++){
                s.box(d*6,q.rear+1,z,d*8,q.rear+1,z,s.aligned(SPRUCE_LOG,true));
                if(z==-10)q.post(d*8,z,q.rear+3);
            }
            s.put(d*8,q.rear+4,-10,LANTERN);
        }
        q.rack(7*dock,-4,3,LIGHT_GRAY_WOOL);
        for(int x=4;x<8;x++)s.put(-x*dock,1,8,x==5?PACKED_ICE:BARREL);
    }
    private static void bridge(PublicCourt q,int mid){
        var s=q.s;
        int y=q.rear+1;
        for(int i=-1;i<=1;i++){
            s.box(i,y,mid-3,i,y,mid+3,s.aligned(STRIPPED_SPRUCE_LOG,false));
            s.stair(i,y,mid+4,q.stair,NORTH);
        }
        for(int k:SIDES)for(int j=-3;j<=3;j++){
            int x=2*k,z=mid+j;
            s.put(x,y,z,q.wood);
            if(abs(j)==3){
                s.put(x,y+1,z,q.wood);
                s.put(x,y+2,z,LANTERN);
            }else s.rail(x,y+1,z,SPRUCE_FENCE,false);
        }
    }
    // Cloister garths. A court herb market overlooks a small votive pavilion.
    private static void herbs(PublicCourt q){
        var s=q.s;
        int r=q.rear;
        q.wing(q.high,-11,7,true);
        q.wing(-q.high,-11,-3+q.tier*4,false);
        for(int k:SIDES){
            q.counter(9*k,-6,3,POTTED_FERN,BIRCH_PLANKS);
            if(k==q.high||q.tier>0)q.counter(8*k,1,3,POTTED_FERN,BIRCH_PLANKS);
            for(int i=4;i<=10;i++)for(int j=4;j<=6;j++){
                if(!s.owns(i*k,j))continue;
                if(i==4||i==10||j==4||j==6)s.put(i*k,1,j,POLISHED_DIORITE_SLAB);
                else {
                    s.put(i*k,0,j,GRASS_BLOCK);
                    s.put(i*k,1,j,i%2==0?LILY_OF_THE_VALLEY:CORNFLOWER);
                }
            }
            for(int j:SIDES)q.post(2*k,-9+2*j,r+6);
        }
        Civic.helm(s,0,-9,r+7,3,true);
        s.put(0,r+12,-9,LANTERN);
        s.put(0,r+1,-9,CHISELED_QUARTZ_BLOCK);
        s.put(0,r+2,-9,SOUL_LANTERN);
    }
    // A single high, closed winter exchange with paired benches and a warm
    // stone chimney. Pelts hang from crossbeams beside the rear windows.
    private static void winter(PublicCourt q){
        var s=q.s;
        int r=q.rear,w=8+q.tier;
        q.hall(0,w,-12,6,true);
        for(int k:SIDES){
            q.rack(k*5,-10,2,LIGHT_GRAY_WOOL);
            q.counter(k*5,3,2,WHITE_WOOL,SPRUCE_PLANKS);
            for(int z=-6;z<=0;z++){
                int y=q.level(z);
                s.stair(4*k,y+1,z,SPRUCE_STAIRS,k>0?EAST:WEST);
                s.put(6*k,y+1,z,STRIPPED_SPRUCE_LOG);
                if(z%3==0)s.put(6*k,y+2,z,z==0?LANTERN:FLOWER_POT);
            }
        }
        s.box(-1,r+1,-9,1,r+4,-7,COBBLED_DEEPSLATE);
        s.put(0,r+2,-7,SHROOMLIGHT);s.put(0,r+3,-7,OCHRE_FROGLIGHT);
        int top=21+q.tier*2+max(r,0);
        s.box(-1,r+5,-9,1,top,-8,DEEPSLATE_BRICKS);
        s.box(-1,top+1,-9,1,top+1,-8,BLACKSTONE_SLAB);
    }
    private static void grain(PublicCourt q){
        var s=q.s;
        int k=q.high,r=q.rear;
        // The elevator is off axis so carts can circle the threshing floor.
        int cx=8*k,top=r+10+q.tier*3;
        for(int i=-3;i<=3;i++)for(int j=-3;j<=3;j++){
            int x=cx+i,z=-10+j;
            if(!s.owns(x,z))continue;
            if(abs(i)==3||abs(j)==3){
                boolean leg=abs(i)==3&&abs(j)==3;
                s.column(x,z,r+(leg?1:4),top,leg?DARK_OAK_LOG:OAK_PLANKS);
                if(j==3&&abs(i)<2)s.column(x,z,top-4,top-2,HAY_BLOCK);
            }
            s.put(x,r+4,z,SPRUCE_PLANKS);
            int up=3-max(abs(i),abs(j));
            s.column(x,z,top+up,top+up+1,SPRUCE_PLANKS);
        }
        q.hoist(5*k,-7,-3*k,top-r,HAY_BLOCK);
        q.counter(-7*k,2,3,PUMPKIN,SPRUCE_PLANKS);
        q.canopy(-7*k,1,4,3,YELLOW_WOOL);
        for(int x=-10;x<=-3;x++)for(int z=-12;z<=-8;z++){
            int h=s.roll(x,1,z,3)+1;
            s.column(x*k,z,r+1,r+h,HAY_BLOCK);
        }
        for(int x=-5;x<=5;x++)for(int z=-5;z<=6;z++){
            if(!s.owns(x,z)||z<0||abs(x)<2)continue;
            int d=x*x+(z-1)*(z-1);
            if(d<=25)s.put(x,0,z,d>=16?OAK_PLANKS:PACKED_MUD);
        }
        CivicMarket.dray(s,7*k,6);
        s.put(-10*k,1,6,s.face(GRINDSTONE,SOUTH));
        s.put(-9*k,1,6,COMPOSTER);
    }
    private static void sails(PublicCourt q){
        var s=q.s;
        int k=q.high;
        // A sloping sheet of three-coloured canvas over a weighing quay.
        int h=12+q.tier*2+max(q.rear,0);
        q.post(8*k,-9,h+4);
        q.post(-9*k,-7,h);
        q.post(-8*k,5,9);
        for(int x=-8;x<=8;x++){
            int lo=-8,hi=4-(x+8)*11/16;
            int y=h-(8-x)/3;
            for(int z=lo;z<=hi;z++){
                int height=y-(z+8)/3;
                s.column(x*k,z,height,height+1,x%4==0?BLUE_WOOL:x%4==1?LIGHT_BLUE_WOOL:WHITE_WOOL);
            }
        }
        s.box(-9*k,h-6,-8,-9*k,h-6,-7,s.aligned(q.wood,false));
        s.box(-9,h-6,-8,9,h-6,-8,s.aligned(q.wood,true));
        s.box(-8*k,8,4,-8*k,8,5,s.aligned(q.wood,false));
        s.put(k*8,h+5,-9,LANTERN);
        s.box(k*8,h+2,-9,k*12,h+2,-9,BLUE_WOOL);
        q.counter(-7*k,3,3,BARREL,SPRUCE_PLANKS);
        q.counter(-7*k,-5,3,BLUE_WOOL,SPRUCE_PLANKS);
        q.hoist(12*k,5,-5*k,10+q.tier,STRIPPED_OAK_WOOD);
        for(int i=3;i<=9;i++){
            s.column(i*k,-11,q.rear+1,q.rear+s.roll(i,1,0,3)+1,BARREL);
            if(i%2==0)s.put(i*k,1,7,WHITE_WOOL);
        }
    }
    private static void spice(PublicCourt q){
        var s=q.s;
        int r=q.rear;
        q.basin(0,-9,4,3);
        s.column(0,-9,r+1,r+5,CHISELED_SANDSTONE);
        s.box(-1,r+5,-10,1,r+5,-8,SMOOTH_SANDSTONE_SLAB);
        s.put(0,r+5,-9,CHISELED_SANDSTONE);
        s.put(0,r+6,-9,SEA_LANTERN);
        for(int k:SIDES){
            q.canopy(k*8,2,5,4,k==q.high?RED_WOOL:ORANGE_WOOL);
            q.counter(k*8,3,3,POTTED_CACTUS,SMOOTH_SANDSTONE);
            q.counter(k*8,-8,2,POTTED_CACTUS,SMOOTH_SANDSTONE);
            for(int i=6;i<=12;i++)s.column(k*i,-12,r+1,r+5,CUT_SANDSTONE);
            for(int z=-11;z<=7;z+=6){
                q.post(k*12,z,9);
                s.put(k*12,10,z,SEA_LANTERN);
            }
        }
    }
    private static void auction(PublicCourt q){
        var s=q.s;
        int d=q.high,r=q.rear;
        // Stepped bidders' gallery across the rear and a high travelling crane.
        for(int i=0;i<4;i++)for(int x=-11;x<=11;x++){
            s.column(x,-8-i,r+1,r+i,DEEPSLATE_BRICKS);
            s.stair(x,r+i+1,-8-i,POLISHED_ANDESITE_STAIRS,NORTH);
        }
        int height=11+2*q.tier;
        for(int k:SIDES){
            for(int z:new int[]{-5,4}){
                q.post(k*11,z,height);
                s.column(k*11,z,q.level(z)+1,q.level(z)+3,POLISHED_BLACKSTONE_BRICKS);
            }
            s.box(k*11,height,-5,k*11,height,4,s.aligned(q.wood,false));
            for(int i=5;i<=9;i++){
                s.column(k*i,5,1,1+s.roll(i,k,5,3),k==d?RAW_IRON_BLOCK:COAL_BLOCK);
            }
        }
        s.box(-12,height+1,2,12,height+1,2,s.aligned(q.wood,true));
        s.column(5*d,2,4,height,CHAIN);
        s.box(5*d-1,3,1,5*d+1,3,3,WAXED_COPPER_BLOCK);
        q.counter(-6*d,-3,3,WAXED_COPPER_BLOCK,POLISHED_BLACKSTONE);
        s.put(0,r+1,-6,s.face(LECTERN,SOUTH));
    }
    private static void cloth(PublicCourt q){
        var s=q.s;
        int k=q.high;
        q.basin(0,-10,12,3);
        bridge(q,-10);
        q.wing(k,-5,7,true);
        q.rack(k*9,-2,3,MAGENTA_WOOL);
        q.counter(k*8,4,3,PINK_WOOL,MANGROVE_PLANKS);
        for(int x=4;x<=11;x+=3){
            s.put(-k*x,1,6,WATER_CAULDRON);
            s.put(-k*x,1,5,s.face(LOOM,SOUTH));
        }
        q.rack(-8*k,-3,4,PINK_WOOL);
        q.rack(-7*k,1,3,RED_WOOL);
    }
}
