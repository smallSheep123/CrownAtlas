package cn.crownatlas;

import static cn.crownatlas.Civic.SIDES;
import static net.minecraft.world.level.block.Blocks.*;
import static net.minecraft.core.Direction.*;
import static java.lang.Math.*;

/** The sheltered occupation and its yard are designed together. All flames
 * are solid light sources. Heat and wind do not require ticking blocks. */
final class GuildForge {
    private GuildForge(){}
    static void paint(PublicCourt q){
        var s=q.s;
        int k=q.high,r=q.rear;
        switch(q.style){
            case RED -> {
                // Drill yard backed by the smiths' range and a gallery of blades.
                q.wing(k,-12,6,true);
                hearth(q,9*k,-9,19);
                work(q,8*k,2);
                q.rack(-8*k,-9,4,IRON_BARS);
                for(int j=-1;j<=1;j++){
                    int x=(7+j*4)*-k;
                    shield(q,x,4);
                }
                for(int side:SIDES){
                    q.post(3*side,-10,r+11);
                    Civic.colours(s,3*side,-10,r+6,r+10);
                }
            }
            case RIVER -> {
                // The millrace and wheel lie below the hammer floor.
                q.basin(-k*8,4,4,4);
                q.wing(k,-12,7,false);
                hearth(q,8*k,-9,16+q.tier);
                work(q,8*k,1);
                for(int side:SIDES){
                    q.post((-8+2*side)*k,0,6);
                    q.post((-8+2*side)*k,8,6);
                    s.box((-8+2*side)*k,6,0,(-8+2*side)*k,6,8,s.aligned(q.wood,false));
                }
                // Wheel and fork hang on an axle over the towpath.
                for(int y=-4;y<=4;y++)for(int z=-4;z<=4;z++){
                    int d=y*y+z*z;
                    if(d>19)continue;
                    if(d>=8)s.put(-k*8,y+6,z+4,STRIPPED_OAK_WOOD);
                    else if(y==0||z==0||abs(y)==abs(z))s.put(-k*8,y+6,z+4,SPRUCE_PLANKS);
                }
                s.box(-10*k,6,4,6*k,6,4,s.aligned(q.wood,true));
                s.column(6*k,4,3,6,IRON_BLOCK);
                s.put(6*k,1,4,s.face(ANVIL,EAST));
                q.rack(-7*k,-8,3,SPRUCE_LOG);
            }
            case FIR -> {
                // Casting platform and bell frame on the upper terrace.
                int top=r+11+q.tier;
                for(int i:SIDES){
                    q.post(i*4,-10,top);
                    q.post(i*4,-6,top);
                    s.box(i*4,top,-10,i*4,top,-6,s.aligned(q.wood,false));
                }
                s.box(-5,top,-8,5,top,-8,s.aligned(q.wood,true));
                s.column(0,-8,top-3,top-1,CHAIN);
                for(int y=0;y<=4;y++){
                    int a=y==0?3:y<3?2:1;
                    for(int u=-a;u<=a;u++)for(int v=-a;v<=a;v++){
                        if(!RelicSite.oct(u,v,a))continue;
                        if(max(abs(u),abs(v))>=a-1||y==4)
                            s.put(u,top-7+y,-8+v,y==0?WAXED_CUT_COPPER:WAXED_EXPOSED_CUT_COPPER);
                    }
                }
                s.column(0,-8,top-8,top-3,POLISHED_BLACKSTONE);
                q.wing(k,-10,6,true);
                hearth(q,9*k,-8,16+q.tier);
                work(q,8*k,4);
                int mold=-k*(6+s.roll(3,5,13,4));
                int row=s.roll(11,8,19,5)+1;
                q.counter(mold,row,3,WAXED_COPPER_BLOCK,STONE_BRICKS);
                for(int i=0;i<=q.tier;i++){
                    int u=-k*(4+3*i),h=q.level(row-4);
                    s.column(u,row-4,h+1,h+2+i,WAXED_CUT_COPPER);
                    s.put(u,h+3+i,row-4,WAXED_CUT_COPPER_SLAB);
                }
            }
            case FROST -> {
                q.hall(0,10,-12,6,true);
                hearth(q,0,-10,23+q.tier);
                work(q,k*6,0);
                for(int i=2;i<=8;i++)for(int j=0;j<2;j++){
                    int hi=2+s.roll(i,j,3,3);
                    s.box(-i*k,1,4+j,-i*k,hi,4+j,s.aligned(SPRUCE_LOG,false));
                }
                q.rack(-k*6,-5,3,IRON_BARS);
            }
            case BAY -> {
                q.wing(k,-11,6,false);
                hearth(q,k*9,-9,15+q.tier);
                work(q,8*k,-2);
                q.hoist(-12*k,4,6*k,12+q.tier,POLISHED_BLACKSTONE);
                int a=-6*k;
                // Stock, shank, arms and flukes of a suspended ship anchor.
                s.column(a,4,2,9,POLISHED_BLACKSTONE);
                s.box(a-2,8,4,a+2,8,4,IRON_BLOCK);
                for(int side:SIDES){
                    for(int i=1;i<=3;i++)s.column(a+side*i,4,1+i,2+i,POLISHED_BLACKSTONE_BRICKS);
                    s.put(a+3*side,5,4,POLISHED_BLACKSTONE);
                    s.put(a+2*side,4,4,POLISHED_BLACKSTONE);
                }
                s.box(-12*k,r+1,-11,-5*k,r+2,-10,s.aligned(STRIPPED_SPRUCE_LOG,true));
                q.rack(-7*k,-6,4,IRON_BARS);
            }
            case SAND -> {
                // Low desert kilns on a masonry platform, shade to either side.
                for(int side:SIDES){
                    hearth(q,side*7,-9,12+(side==k?q.tier+2:0));
                    q.canopy(side*8,3,4,4,side==k?ORANGE_WOOL:RED_WOOL);
                    work(q,side*8,2);
                    q.counter(side*8,6,3,WAXED_COPPER_BLOCK,SMOOTH_SANDSTONE);
                }
                q.basin(0,-9,3,2);
            }
            case MAPLE -> {
                q.wing(k,-11,4,true);
                hearth(q,k*9,-9,16+q.tier);
                work(q,k*8,0);
                q.basin(-7*k,5,4,2);
                q.rack(-8*k,-7,4,IRON_BARS);
                for(int i=4;i<=12;i+=2){
                    s.column(-k*i,-11,r+1,r+5+s.roll(i,1,2,4),BAMBOO_BLOCK);
                    s.put(-k*i,r+2,-10,CHERRY_SLAB);
                }
                q.rack(7*k,7,3,IRON_BARS);
            }
            case GRAIN -> {
                q.hall(-k*8,4,-12,7,false);
                hearth(q,-8*k,-10,18+q.tier);
                work(q,-7*k,1);
                CivicMarket.dray(s,k*8,6);
                for(int i=4;i<=10;i+=3){
                    q.post(i*k,-8,r+5);
                    s.put(i*k,r+6,-8,LANTERN);
                }
                s.box(4*k,r+4,-8,10*k,r+4,-8,s.aligned(STRIPPED_OAK_LOG,true));
                for(int i=-3;i<=3;i++)for(int j=-3;j<=3;j++){
                    int d=i*i+j*j;
                    if(d>12)continue;
                    if(d>=5||i==0||j==0||abs(i)==abs(j))
                        s.put(7*k+i,r+4+j,-7,d>=8?STRIPPED_DARK_OAK_WOOD:OAK_PLANKS);
                }
                q.counter(7*k,0,3,GRINDSTONE,SPRUCE_PLANKS);
            }
            case IRON -> throw new IllegalArgumentException("High furnace already assigned");
        }
    }
    private static void work(PublicCourt q,int x,int z){
        var s=q.s;
        int y=q.level(z);
        s.put(x,y+1,z,SMITHING_TABLE);
        s.put(x-2,y+1,z,s.face(ANVIL,EAST));
        s.put(x+2,y+1,z,s.face(GRINDSTONE,SOUTH));
        s.put(x+2,y+1,z+1,WATER_CAULDRON);
    }
    private static void hearth(PublicCourt q,int x,int z,int top){
        var s=q.s;
        int y=q.level(z);
        s.box(x-2,y+1,z-1,x+2,y+5,z+1,q.base);
        s.box(x-1,y+2,z+1,x+1,y+3,z+1,AIR);
        for(int i=-1;i<=1;i++){
            s.put(x+i,y+1,z+1,POLISHED_BLACKSTONE);
            s.put(x+i,y+2,z,SHROOMLIGHT);
            s.put(x+i,y+3,z,ORANGE_STAINED_GLASS);
        }
        s.put(x,y+1,z+1,s.face(BLAST_FURNACE,SOUTH));
        for(int i=-1;i<=1;i++)for(int j=-1;j<=1;j++){
            s.column(x+i,z+j,y+6,top,i*j==0?BRICKS:q.base);
            for(int h:new int[]{y+6,top-2,top})s.put(x+i,h,z+j,POLISHED_BLACKSTONE_BRICKS);
            if(i*j!=0)s.put(x+i,top+1,z+j,BLACKSTONE_SLAB);
        }
    }
    private static void shield(PublicCourt q,int x,int z){
        var s=q.s;
        q.post(x,z,5);
        for(int i=-1;i<=1;i++){
            s.column(x+i,z,2+abs(i),5,i==0?WHITE_WOOL:RED_WOOL);
            s.put(x+i,5,z,s.aligned(q.wood,true));
        }
        s.put(x,4,z+1,WAXED_CUT_COPPER_SLAB);
    }
}
