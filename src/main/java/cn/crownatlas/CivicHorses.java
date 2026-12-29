package cn.crownatlas;

import net.minecraft.world.level.block.Block;
import static cn.crownatlas.Civic.SIDES;
import static java.lang.Math.*;
import static net.minecraft.core.Direction.*;
import static net.minecraft.world.level.block.Blocks.*;

/** A coach, a mine train and a messenger arrive with different needs. */
final class CivicHorses extends CivicArcade {
    private CivicHorses(RelicSite s){super(s,true);}
    static boolean paint(RelicSite s){
        var purpose=CivicForm.trade(s.variant);
        if(purpose==null)return false;
        new CivicHorses(s).build(purpose);
        return true;
    }
    private void build(CivicForm.Trade purpose){
        switch(purpose){
            case SALT -> {
                // The mounts face a low, pale freight platform. The upper
                // deck is deliberately open so the salt can dry in the wind.
                shed(0,-9,11,3,7,SPRUCE_STAIRS);
                pen(-7,-9);pen(0,-9);pen(7,-9);
                for(int i=-12;i<=-5;i++)for(int z=0;z<=6;z++)
                    s.put(i,1,z,z==0||i==-5?STONE_BRICKS:SPRUCE_PLANKS);
                for(int z:new int[]{1,4}){
                    for(int x=-11;x<=-8;x++)s.column(x,z,2,3+s.roll(x,0,z,2),CALCITE);
                    s.stair(-4,1,z,STONE_BRICK_STAIRS,WEST);
                }
                q.hoist(12,3,-6,12,CALCITE);
                hitch(8,-3,0);
                stack(10,7,WHITE_WOOL);
            }
            case SHIP -> {
                // A tow team waiting on the landward side of the slip.
                q.wing(-1,-12,6,true);bays(-1,-11,3);
                q.basin(8,4,4,3);
                mast(8,-10,17,BLUE_WOOL);
                hitch(8,-7,-2);
                for(int k:SIDES){
                    s.box(5,rear+1,-11+k,7,rear+1,-11+k,s.aligned(SPRUCE_LOG,true));
                    s.put(9,1,4+k,LILY_PAD);
                }
                s.put(-5,1,7,BARREL);
            }
            case AMBER -> {
                // The imposing gold-and-amber scale is visible along the
                // approach. Its two pans hang clear of the pack animals.
                balance(-10,8,13,HONEY_BLOCK,RAW_GOLD_BLOCK);
                s.box(-11,rear,-11,11,rear,-9,POLISHED_ANDESITE);
                for(int k:SIDES){
                    pen(9*k,-2);
                    q.canopy(9*k,-2,4,4,k>0?YELLOW_WOOL:ORANGE_WOOL);
                }
                q.basin(-8,6,4,2);
                q.counter(8,6,3,HONEYCOMB_BLOCK,STRIPPED_SPRUCE_LOG);
            }
            case REFUGE -> {
                // Sheltered boxes near the trough, a pair of waiting litters.
                shed(-5,-9,7,3,8,WAXED_WEATHERED_CUT_COPPER_STAIRS);
                pen(-8,-9);pen(-1,-9);
                q.basin(-9,3,3,3);
                q.wing(1,-10,2,false);
                bays(1,-9,1);
                for(int i:new int[]{6,10}){
                    for(int k:SIDES)s.box(i+k,1,3,i+k,1,8,s.aligned(timber,false));
                    s.box(i,1,4,i,1,7,WHITE_WOOL);s.put(i,2,4,GREEN_CARPET);
                }
                q.counter(8,-1,3,POTTED_FERN,SPRUCE_PLANKS);
            }
            case ASSAY -> {
                // Stone goods pass above riders on the inspection gantry.
                bays(1,-11,3);
                q.wing(1,-12,5,true);
                for(int z:new int[]{-10,3})gate(-8,z,4,7,false);
                for(int i=-11;i<=-5;i++){
                    s.box(i,high+10,-11,i,high+10,4,i==-8?POLISHED_BLACKSTONE:DEEPSLATE_BRICKS);
                    if(abs(i+8)==3)s.box(i,high+11,-11,i,high+11,4,IRON_BARS);
                }
                q.hoist(-12,7,6,15,RAW_IRON_BLOCK);
                stack(-8,-6,COAL_BLOCK);stack(10,7,RAW_IRON_BLOCK);
            }
            case ABBEY -> {
                for(int k:SIDES){
                    pen(k*8,-9);
                    rotunda(k*8,-9,4,8,WAXED_OXIDIZED_CUT_COPPER);
                    hitch(k*9,-3,5);
                }
                gate(0,4,5,8,true);
                gate(0,-8,4,7,true);
                for(int k:SIDES)s.column(k*5,4,high+10,high+13,QUARTZ_PILLAR);
                q.rack(-9,7,3,GREEN_WOOL);
            }
            case CLOTH -> {
                // Horses on one side of the tow lane, a fenced drying green
                // and rolled, labelled bales on the other side.
                q.wing(1,-12,-1,true);bays(1,-11,2);
                q.basin(-8,-10,5,3);hitch(-7,-4,5);
                for(int x:new int[]{-12,-10})for(int z=-4;z<=6;z++){
                    int y=q.level(z);
                    if(z==-4||z==6)q.post(x,z,10);
                    s.put(x,10,z,s.aligned(timber,false));
                    if(z%3!=0)s.column(x,z,6,9,z>0?CYAN_WOOL:BLUE_WOOL);
                    if(z%3==0)s.put(x,y+1,z,BARREL);
                }
                stack(7,4,WHITE_WOOL);stack(11,6,CYAN_WOOL);
            }
            case SHEAF -> {
                // The roof is a tied straw stack on a tall central sill.
                shed(4,-8,8,4,6,SPRUCE_STAIRS);
                pen(0,-8);pen(8,-8);
                for(int i=0;i<4;i++)
                    s.box(-12+i,rear+1+i,-12+i,-6-i,rear+1+i,-6-i,HAY_BLOCK);
                q.hoist(-9,-4,5,9,HAY_BLOCK);
                hitch(9,0,7);
                for(int x=-12;x<=-6;x++){
                    int d=3-abs(x+9);
                    s.box(x,5+d,0,x,6+d,7,HAY_BLOCK);
                    if(d==1){q.post(x,1,5);q.post(x,6,5);}
                    if(x%3==0)s.box(x,1,1,x,2,6,HAY_BLOCK);
                }
            }
            case LIBRARY -> {
                // The courier changes mounts outside a tall covered mail gate.
                gate(0,-5,5,9,true);
                for(int k:SIDES){
                    q.wing(k,-12,-7,false);
                    bays(k,-12,1);
                    q.post(k*5,2,12);
                    s.box(k*5,11,-5,k*5,11,2,s.aligned(timber,false));
                    q.hang(k*5,0,11,3);
                    for(int i=0;i<=5;i++){
                        int y=11+i;
                        s.box(k*(5-i),y,-5,k*(5-i),y,3,s.aligned(timber,false));
                        if(i<5)s.box(k*(5-i),y+1,-5,k*(5-i),y+1,3,
                            s.tile(q.stair,k>0?WEST:EAST,RoofTile.Profile.PITCH));
                    }
                }
                q.counter(8,5,4,BOOKSHELF,SPRUCE_PLANKS);
                hitch(-9,-2,7);
            }
            case GARRISON -> {
                // The ring is entered along its diameter. Keep the end
                // pentices low enough to see the banner beyond the posts.
                shed(0,-9,12,3,7,DEEPSLATE_TILE_STAIRS);
                pen(-7,-9);pen(0,-9);pen(7,-9);
                for(int i=0;i<=10;i++)for(int k:SIDES){
                    int a=3+i;
                    int b=7-max(0,i-5);
                    rail(k*a,b,true);
                    if(i>=6)rail(k*a,b-1,true);
                }
                for(int k:SIDES){
                    mast(k*10,-2,11,BLACK_WOOL);
                    for(int i=0;i<4;i++)s.put(k*6,1,i,i%2==0?WHITE_WOOL:RED_WOOL);
                }
            }
            case CARAVAN -> {
                q.basin(0,-10,7,3);
                q.wing(-1,-6,6,true);bays(-1,-5,2);
                rotunda(8,0,5,6,ORANGE_WOOL);pen(8,0);
                for(int x:new int[]{-10,6,10}){
                    q.post(x,7,3);s.put(x,4,7,POTTED_CACTUS);
                }
                stack(10,-10,RED_TERRACOTTA);
            }
            case APIARY -> {
                // The two cart openings are separate. The roof over the
                // winter hive stands is only half the height of the hayloft.
                q.hall(8,4,-12,1,false);bays(1,-11,2);
                shed(-7,-8,5,3,6,SPRUCE_STAIRS);
                pen(-7,-8);hitch(-11,0,7);
                hives(8,6);hives(-6,4);
                s.put(-6,1,1,POTTED_RED_TULIP);
                q.hoist(12,4,-5,10,HONEYCOMB_BLOCK);
            }
            case EXCHANGE -> {
                // Freight passes through a customs arch, with a winch above
                // the weights and a pen for waiting teams across the aisle.
                gate(0,-3,5,10,false);
                for(int k:SIDES)gate(8*k,-11,4,7,false);
                q.canopy(-9,2,4,5,BLUE_WOOL);
                pen(-9,2);pen(8,-7);
                mast(-8,-8,17,LIGHT_BLUE_WOOL);
                q.hoist(12,4,-6,13,BARREL);
                stack(8,7,BLUE_WOOL);
                q.counter(8,0,3,RAW_IRON_BLOCK,SMOOTH_SANDSTONE);
            }
            case STARS -> {
                shed(1,-9,10,3,8,SMOOTH_SANDSTONE_STAIRS);
                pen(-5,-9);pen(6,-9);
                q.basin(-8,4,4,3);
                // The shadow pin sits on a pavement dial, away from hooves.
                for(int i=-4;i<=4;i++)for(int j=-4;j<=4;j++){
                    if(!RelicSite.oct(i,j,4))continue;
                    s.put(8+i,q.level(4+j),4+j,i==j||i==-j||i==0||j==0?
                        WAXED_WEATHERED_CUT_COPPER:SMOOTH_SANDSTONE);
                }
                q.post(8,4,8);s.put(8,9,4,RAW_GOLD_BLOCK);
            }
            case SIGNAL -> {
                q.wing(1,-12,6,true);bays(1,-11,3);
                mast(-8,-8,15,CYAN_WOOL);
                q.rack(-8,-3,4,LIGHT_BLUE_WOOL);
                for(int i=0;i<3;i++)hitch(-11+3*i,1,6);
                q.canopy(-8,3,5,5,WHITE_WOOL);
            }
        }
    }
    private void rail(int x,int z,boolean across){
        int y=q.level(z)+1;
        if((across?x:z)%4==0)q.post(x,z,y+1);else s.rail(x,y,z,OAK_FENCE,across);
    }
    private void hitch(int x,int start,int end){
        for(int z=start;z<=end;z++){
            int y=q.level(z);
            if(z==start||z==end||z==(start+end)/2)q.post(x,z,y+2);
            else s.rail(x,y+1,z,SPRUCE_FENCE,false);
            if(z==start+1||z==end-1)
                s.put(x+Integer.signum(x),y+1,z,z==end-1?WATER_CAULDRON:HAY_BLOCK);
        }
    }
    // Freestanding boxes face the public aisle. A post every four blocks
    // takes a lead rope. No horizontal beam crosses the entry.
    private void pen(int x,int z){
        for(int i=-3;i<=3;i++){
            rail(x+i,z-3,true);
            for(int k:SIDES)rail(x+k*3,z+i,false);
        }
        for(int k:SIDES){
            q.post(x+k*3,z+3,q.level(z+3)+3);
            s.put(x+k*2,q.level(z-2)+1,z-2,k>0?HAY_BLOCK:WATER_CAULDRON);
        }
    }
    private void bays(int k,int back,int n){
        for(int i=0;i<=5*n;i++){
            int z=back+i,y=q.level(z);
            if(i%5==0){
                s.box(6*k,y+1,z,11*k,y+1,z,s.aligned(timber,true));
                for(int u=6;u<=11;u++)s.rail(k*u,y+2,z,OAK_FENCE,true);
            }else{
                s.rail(k*11,y+1,z,SPRUCE_FENCE,false);
                if(i%5!=3)s.put(k*10,y+1,z,i%5==1?WATER_CAULDRON:HAY_BLOCK);
            }
        }
    }
}
