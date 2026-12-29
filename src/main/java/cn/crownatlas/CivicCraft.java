package cn.crownatlas;

import net.minecraft.world.level.block.Block;
import static cn.crownatlas.Civic.SIDES;
import static java.lang.Math.*;
import static net.minecraft.core.Direction.*;
import static net.minecraft.world.level.block.Blocks.*;

/** The furnace does not decide a workshop's footprint. Leave room for
 * the ship on its stocks, a windshaft, lifting tackle or a casting mould. */
final class CivicCraft extends CivicArcade {
    private CivicCraft(RelicSite s){super(s,false);}
    static boolean paint(RelicSite s){
        var purpose=CivicForm.trade(s.variant);
        if(purpose==null)return false;
        new CivicCraft(s).build(purpose);
        return true;
    }
    private void build(CivicForm.Trade purpose){
        switch(purpose){
            case SALT -> {
                // Three short vaults feed a single white chimney. The brine
                // pans are flush with the forecourt, clear of the rear slope.
                shed(-6,-9,6,3,7,BRICK_STAIRS);
                for(int i=0;i<3;i++){
                    int x=-10+4*i;
                    s.box(x-1,rear+1,-11,x+1,rear+4,-7,BRICKS);
                    s.put(x,rear+1,-6,POLISHED_BLACKSTONE);
                    s.put(x,rear+2,-7,SHROOMLIGHT);
                    s.put(x,rear+2,-6,ORANGE_STAINED_GLASS);
                    s.box(x-1,rear+5,-9,x+1,rear+6,-9,CALCITE);
                }
                flue(-6,-9,19,CALCITE,BRICKS);
                stack(5,-10,CALCITE);stack(9,-9,CALCITE);
                q.hoist(11,-5,-6,12,WHITE_WOOL);
                for(int k:SIDES){
                    q.basin(k*8,4,4,3);
                    for(int i=-4;i<=4;i++){
                        s.put(k*8+i,1,1,CALCITE);
                        s.put(k*8+i,1,7,i%3==0?QUARTZ_SLAB:WHITE_CONCRETE);
                    }
                }
                bench(-8,-2);
            }
            case SHIP -> {
                hull(8);
                mast(8,-8,20,BLUE_WOOL);
                shed(-7,-9,5,3,7,DEEPSLATE_TILE_STAIRS);
                furnace(-8,-9,15,BRICKS,COBBLESTONE);
                q.hoist(-11,4,7,14,IRON_BLOCK);
                bench(-7,0);stack(-7,7,SPRUCE_WOOD);
            }
            case AMBER -> {
                wheel(6,-6,6,5,DARK_OAK_WOOD,HONEYCOMB_BLOCK);
                shed(-8,-8,4,4,6,SPRUCE_STAIRS);
                furnace(-8,-9,12,BRICKS,GRANITE);
                CivicInstruments.amber(q);
                q.counter(8,4,4,HONEY_BLOCK,SPRUCE_PLANKS);
                q.rack(8,8,3,ORANGE_STAINED_GLASS);
            }
            case REFUGE -> {
                // The tall ventilator rises behind a short open operating
                // bay. A wash tank and an instrument rack face each other.
                gate(0,-8,5,9,true);
                for(int k:SIDES){
                    int x=9*k;
                    furnace(x,-9,k==1?14:19,POLISHED_DIORITE,WAXED_WEATHERED_CUT_COPPER);
                    s.box(x-2,rear+1,-5,x+2,rear+2,-4,QUARTZ_PILLAR);
                    for(int j=-1;j<=1;j++)s.put(x+j,rear+3,-4,IRON_BARS);
                }
                q.basin(8,4,4,3);
                q.canopy(-8,3,4,4,WHITE_WOOL);
                CivicInstruments.treatment(q);q.rack(-8,-2,4,IRON_BARS);
            }
            case ASSAY -> {
                // Twin smelters, a sloping ore conveyor and a suspended
                // bucket. Both shafts can be approached beneath the trestle.
                furnace(-8,-9,23,COBBLED_DEEPSLATE,DEEPSLATE_BRICKS);
                furnace(8,-9,15,BRICKS,POLISHED_BLACKSTONE_BRICKS);
                for(int i=-11;i<=11;i++){
                    int h=high+10+(11-i)/3;
                    for(int z=-5;z<=-3;z++){
                        s.put(i,h,z,DEEPSLATE_BRICKS);
                        if(z!=-4)s.put(i,h+1,z,IRON_BARS);
                        else if(floorMod(i,4)==0)s.put(i,h+1,z,RAW_COPPER_BLOCK);
                    }
                    if(abs(i)==10||abs(i)==5){
                        q.post(i,-4,h);
                        for(int k:SIDES)s.column(i+k,-4,h-3,h-1,timber);
                    }
                }
                s.column(1,-4,high+7,high+12,CHAIN);
                s.box(0,high+5,-5,2,high+6,-3,POLISHED_BLACKSTONE);
                s.put(1,high+6,-3,RAW_IRON_BLOCK);
                CivicInstruments.assay(q);
                stack(10,1,COAL_BLOCK);
            }
            case ABBEY -> {
                for(int z:new int[]{-10,1})gate(0,z,6,10,true);
                for(int k:SIDES){
                    s.box(k*6,high+9,-11,k*6,high+10,2,s.aligned(timber,false));
                    for(int j=0;j<=6;j++){
                        int y=high+11+j;
                        s.box(k*(6-j),y,-11,k*(6-j),y,2,s.aligned(timber,false));
                        if(j<6)s.box(k*(6-j),y+1,-11,k*(6-j),y+1,2,
                            s.tile(q.stair,k<0?EAST:WEST,RoofTile.Profile.PITCH));
                    }
                }
                // The unfinished bell hangs in the open casting frame.
                bell(0,-3,high+16,3);
                furnace(-10,-9,14,STONE_BRICKS,BRICKS);
                stack(10,-8,WAXED_COPPER_BLOCK);
                bench(9,4);q.rack(-8,5,4,CHAIN);
            }
            case CLOTH -> {
                q.basin(-8,4,5,3);
                wheel(-8,4,6,5,SPRUCE_WOOD,WAXED_OXIDIZED_CUT_COPPER);
                shed(4,-9,8,3,7,WAXED_OXIDIZED_CUT_COPPER_STAIRS);
                furnace(8,-9,15,BRICKS,DARK_PRISMARINE);
                loom(8,0,4,9,CYAN_WOOL);
                CivicInstruments.mending(q);stack(-9,-9,WHITE_WOOL);
            }
            case SHEAF -> {
                windmill();
                q.counter(8,5,4,HAY_BLOCK,OAK_PLANKS);
                furnace(-10,-9,10,STONE_BRICKS,BRICKS);
                bench(-8,2);
                q.rack(-8,7,4,IRON_BARS);
                stack(10,-10,HAY_BLOCK);
            }
            case LIBRARY -> {
                shed(-5,-9,7,3,9,WAXED_WEATHERED_CUT_COPPER_STAIRS);
                furnace(9,-9,14,STONE_BRICKS,QUARTZ_PILLAR);
                press(-8,2);
                q.counter(7,4,4,BOOKSHELF,SPRUCE_PLANKS);
                bench(9,-2);
                for(int x=-10;x<=0;x++)s.column(x,-10,rear+1,rear+3,BOOKSHELF);
            }
            case GARRISON -> {
                engine(7);
                gate(-8,-2,4,7,false);
                furnace(-8,-9,14,STONE_BRICKS,POLISHED_BLACKSTONE_BRICKS);
                bench(-8,3);q.rack(-9,7,3,IRON_BARS);
            }
            case CARAVAN -> {
                // Kiln body and high vented collar behind a low working
                // awning. A suspended kettle faces the furnace mouth.
                potKiln(-7,-7);
                q.canopy(8,-5,4,6,ORANGE_WOOL);
                q.counter(8,-2,4,POTTED_CACTUS,CUT_SANDSTONE);
                stack(10,-10,WAXED_COPPER_BLOCK);
                kettle(8,4,WAXED_COPPER_BLOCK);
                bench(-8,4);
            }
            case APIARY -> {
                shed(5,-8,7,4,8,SPRUCE_STAIRS);
                furnace(-9,-9,12,POLISHED_DIORITE,BRICKS);
                for(int x:new int[]{3,9})hives(x,-9);
                kettle(-8,2,HONEY_BLOCK);
                q.counter(8,4,4,HONEYCOMB_BLOCK,BIRCH_PLANKS);
                bench(7,-2);
            }
            case EXCHANGE -> {
                // The anchor's shank and flukes are built out on the gantry.
                for(int k:SIDES)q.post(7*k,-4,high+16);
                int h=high+15;
                s.box(-8,h,-4,8,h,-4,s.aligned(timber,true));
                s.column(0,-4,h-3,h-1,CHAIN);
                s.column(0,-4,h-11,h-4,POLISHED_BLACKSTONE);
                s.box(-3,h-6,-4,3,h-6,-4,POLISHED_BLACKSTONE);
                s.box(-2,h-11,-4,2,h-11,-4,POLISHED_BLACKSTONE);
                for(int k:SIDES)for(int i=2;i<=4;i++)
                    s.column(k*i,-4,h-13+i,h-12+i,POLISHED_BLACKSTONE);
                furnace(-9,-10,13,BRICKS,STONE_BRICKS);
                stack(9,-9,IRON_BLOCK);
                q.hoist(11,4,-6,12,CHAIN);
                bench(-8,3);
            }
            case STARS -> {
                sphere();
                furnace(-10,-9,13,RED_SANDSTONE,CUT_SANDSTONE);
                CivicInstruments.stars(q);
                q.hoist(12,-9,-3,10,WAXED_CUT_COPPER);
            }
            case SIGNAL -> {
                // A trial lantern cage, open above a low, copper-framed hearth.
                for(int k:SIDES){
                    int h=high+(k<0?18:12),x=8*k;
                    furnace(x,-9,h,RED_SANDSTONE,SMOOTH_SANDSTONE);
                    s.box(x-2,h+1,-11,x+2,h+1,-7,WAXED_CUT_COPPER);
                    for(int i:SIDES)for(int j:SIDES)
                        s.column(x+2*i,-9+2*j,h+2,h+5,timber);
                    s.box(x-1,h+2,-10,x+1,h+4,-8,ORANGE_STAINED_GLASS);
                    s.column(x,-9,h+2,h+4,SHROOMLIGHT);
                    for(int i=0;i<=2;i++)
                        s.box(x-2+i,h+6+i,-11+i,x+2-i,h+6+i,-7-i,WAXED_OXIDIZED_CUT_COPPER);
                    s.put(x,h+9,-9,LANTERN);
                }
                mast(-8,5,13,LIGHT_BLUE_WOOL);
                q.hoist(11,6,-6,10,SHROOMLIGHT);
                bench(8,0);
            }
        }
    }
    private void bench(int x,int z){
        int y=q.level(z);
        for(int i=-2;i<=2;i++){
            s.put(x+i,y+1,z,abs(i)==2?timber:i==0?SMITHING_TABLE:stone);
            if(i==0||i==1)s.put(x+i,y+2,z,s.face(ANVIL,i==0?EAST:NORTH));
        }
        s.put(x-2,y+2,z,LANTERN);
        s.put(x+2,q.level(z+1)+1,z+1,WATER_CAULDRON);
    }
    private void furnace(int x,int z,int height,Block wall,Block band){
        int y=q.level(z);
        s.box(x-2,y+1,z-2,x+2,y+5,z+2,wall);
        s.box(x-2,y+5,z-2,x+2,y+5,z+2,band);
        for(int i=-1;i<=1;i++){
            s.put(x+i,y+1,z+2,POLISHED_BLACKSTONE);
            s.column(x+i,z+1,y+2,y+3,SHROOMLIGHT);
            s.column(x+i,z+2,y+2,y+3,i==0?ORANGE_STAINED_GLASS:IRON_BARS);
            s.put(x+i,y+4,z+2,band);
        }
        flue(x,z,height,wall,band);
    }
    private void flue(int x,int z,int height,Block wall,Block band){
        int y=q.level(z);
        for(int i=y+6;i<=height;i++){
            s.box(x-1,i,z-1,x+1,i,z+1,i==height||i==height-2||i%7==0?band:wall);
            if(i==height)s.put(x,i,z,POLISHED_BLACKSTONE);
        }
    }
    private void hull(int x){
        for(int z=-12;z<=7;z++){
            int w=min(5,min(z+13,8-z)),y=high+2;
            s.column(x,z,q.level(z)+1,y+2,timber);
            for(int k:SIDES){
                int v=x+k*w;
                if(z%3==0||w<3){
                    for(int i=0;i<=w;i++){
                        int h=y+i/2+(5-w)/2;
                        s.column(x+k*i,z,h-1,h,SPRUCE_WOOD);
                    }
                    s.column(v,z,y+1,y+8,timber);
                }
                s.column(v,z,y+4,y+5,SPRUCE_PLANKS);
                if(w<5)s.column(v-k,z,y+4,y+5,SPRUCE_PLANKS);
                if(w==5&&z%4==0)s.column(v,z,q.level(z)+1,y+2,STONE_BRICKS);
            }
        }
    }
    private void wheel(int x,int z,int y,int radius,Block rim,Block spokes){
        y+=high;
        int support=q.style==Tradition.RIVER?4:3;
        for(int k:SIDES)q.post(x,z+k*support,y+1);
        s.box(x,y,z-support,x,y,z+support,s.aligned(timber,false));
        for(int i=-radius;i<=radius;i++)for(int j=-radius;j<=radius;j++){
            double d=hypot(i,j);
            if(abs(d-radius)<.78){
                s.put(x+i,y+j,z,rim);
                if(i%2==0||j%2==0)s.put(x+i,y+j,z+1,rim);
            }else if(d<radius&&(i==0||j==0))s.put(x+i,y+j,z,spokes);
        }
    }
    private void bell(int x,int z,int h,int r){
        s.column(x,z,h-2,h+1,CHAIN);
        s.put(x,h-3,z,WAXED_CUT_COPPER);
        for(int j=0;j<=4;j++){
            int size=j==0?1:j<4?r-1:r;
            int y=h-4-j;
            for(int a=-size;a<=size;a++)for(int b=-size;b<=size;b++){
                if(!RelicSite.oct(a,b,size))continue;
                if(j<2||!RelicSite.oct(a,b,size-1))
                    s.put(x+a,y,z+b,j==4||j==1?WAXED_EXPOSED_CUT_COPPER:WAXED_CUT_COPPER);
                if(j==4&&RelicSite.oct(a,b,size-1)&&!RelicSite.oct(a,b,size-2))
                    s.put(x+a,y,z+b,WAXED_CUT_COPPER);
            }
        }
        s.column(x,z,h-9,h-6,CHAIN);
        s.put(x,h-10,z,POLISHED_BLACKSTONE);
    }
    private void windmill(){
        int y=rear;
        for(int h=1;h<=17;h++){
            // The reducing stages share a floor slab with the wider drum.
            int r=h<=5?5:h<=12?4:3;
            for(int i=-r;i<=r;i++)for(int j=-r;j<=r;j++){
                if(!RelicSite.oct(i,j,r))continue;
                if(h<=4&&j>0&&abs(i)<=1)continue;
                if(h==5||h==12||!RelicSite.oct(i,j,r-1))
                    s.put(i,y+h,-8+j,h<5?STONE_BRICKS:i%3==0?timber:OAK_PLANKS);
            }
        }
        for(int i=0;i<=4;i++)s.box(i-4,y+18+i,i-12,4-i,y+18+i,-4-i,SPRUCE_PLANKS);
        s.box(0,y+14,-8,0,y+14,-1,s.aligned(timber,false));
        for(int d=0;d<4;d++)for(int i=1;i<=10;i++){
            int a=Routes.DX[d],b=Routes.DZ[d];
            int u=i*a-b*(i/3),h=y+14+i*b+a*(i/3);
            s.put(u,h,-1,DARK_OAK_WOOD);
            if(i%3==0)s.put(u+b,h-a,-1,DARK_OAK_WOOD);
            if(i>=4)for(int w=1;w<=2;w++)
                s.put(u-b*w,h+a*w,-1,i==4||i==10?timber:WHITE_WOOL);
        }
        s.put(0,y+14,0,WAXED_COPPER_BLOCK);
    }
    private void press(int x,int z){
        int h=high+11;
        for(int k:SIDES){
            q.post(x+k*3,z,h);
            s.box(x+k*3,1,z-2,x+k*3,2,z+2,s.aligned(timber,false));
        }
        s.box(x-3,3,z-1,x+3,3,z+1,STONE_BRICKS);
        s.box(x-2,4,z-1,x+2,4,z+1,WHITE_WOOL);
        s.box(x-2,5,z-1,x+2,5,z+1,SPRUCE_PLANKS);
        s.box(x-4,h,z,x+4,h,z,s.aligned(timber,true));
        s.column(x,z,6,h+2,POLISHED_BLACKSTONE);
        s.box(x-4,8,z,x+4,8,z,s.aligned(STRIPPED_BIRCH_LOG,true));
        for(int i=0;i<4;i++)s.put(x+(i%2==0?1:-1),6+i,z,WAXED_CUT_COPPER_SLAB);
    }
    private void engine(int x){
        int y=high+2;
        for(int k:SIDES){
            int u=x+3*k;
            s.box(u,y,-8,u,y,5,s.aligned(timber,false));
            for(int j:new int[]{-7,3}){
                s.column(u,j,q.level(j)+1,y,BLACKSTONE);
                s.put(u+k,y,j,s.aligned(SPRUCE_LOG,true));
            }
            for(int j=0;j<=5;j++)for(int a:SIDES)
                s.column(u,-2+j*a,y+10-2*j,y+12-2*j,timber);
        }
        s.box(x-3,y+11,-2,x+3,y+11,-2,s.aligned(SPRUCE_LOG,true));
        s.box(x-3,y,-7,x+3,y,-7,s.aligned(SPRUCE_LOG,true));
        s.box(x-3,y,3,x+3,y,3,s.aligned(SPRUCE_LOG,true));
        for(int i=-7;i<=8;i++)s.column(x,i-2,y+10+i,y+11+i,DARK_OAK_WOOD);
        s.box(x-1,y+1,-10,x+1,y+4,-8,ANDESITE);
        s.column(x,6,y+13,y+17,CHAIN);
        s.put(x,y+12,6,BLACK_WOOL);
    }
    private void potKiln(int x,int z){
        for(int i=-5;i<=5;i++)for(int j=-5;j<=5;j++){
            if(!RelicSite.oct(i,j,5))continue;
            int ring=max(max(abs(i),abs(j)),(2*(abs(i)+abs(j))+2)/3);
            int top=high+7+2*(5-ring);
            int u=x+i,v=z+j;
            s.column(u,v,q.level(v)+1,top,RED_TERRACOTTA);
            s.put(u,top,v,ring%2==0?CHISELED_RED_SANDSTONE:ORANGE_TERRACOTTA);
            if(ring==5)for(int d:new int[]{4,6})s.put(u,high+d,v,CUT_SANDSTONE);
        }
        for(int i=-1;i<=1;i++){
            s.column(x+i,z+4,high+2,high+4,SHROOMLIGHT);
            s.column(x+i,z+5,high+2,high+4,i==0?ORANGE_STAINED_GLASS:IRON_BARS);
        }
        s.box(x-1,high+16,z-1,x+1,high+17,z+1,SMOOTH_SANDSTONE);
        s.put(x,high+17,z,BLACKSTONE);
    }
    private void kettle(int x,int z,Block load){
        int h=high+9;
        for(int k:SIDES)q.post(x+4*k,z,h);
        s.box(x-4,h,z,x+4,h,z,s.aligned(timber,true));
        for(int k:SIDES)s.column(x+k*2,z,5,h-1,CHAIN);
        s.box(x-2,4,z-2,x+2,4,z+2,WAXED_CUT_COPPER);
        s.box(x-1,3,z-1,x+1,3,z+1,WAXED_EXPOSED_CUT_COPPER);
        s.box(x-1,4,z-1,x+1,4,z+1,load);
        for(int k:SIDES)s.box(x-2,1,z+k,x+2,1,z+k,POLISHED_BLACKSTONE);
        s.box(x-1,1,z,x+1,1,z,SHROOMLIGHT);
    }
    private void sphere(){
        // Three intersecting rings share the same pivot. The tilted band is
        // two cells thick so the diagonal stays connected at every crossing.
        int z=-5,h=high+11,r=6;
        for(int i=0;i<3;i++)s.box(i-2,high+i+1,z-2+i,2-i,high+i+1,z+2-i,CUT_SANDSTONE);
        for(int i=-2;i<=2;i++)for(int j=-2;j<=2;j++)
            s.column(i,z+j,q.level(z+j)+1,high+1,CUT_SANDSTONE);
        s.column(0,z,high+4,h+r+1,WAXED_EXPOSED_CUT_COPPER);
        for(int i=-r;i<=r;i++)for(int j=-r;j<=r;j++){
            if(abs(hypot(i,j)-r)>=.78)continue;
            s.put(i,h+j,z,WAXED_CUT_COPPER);
            s.put(0,h+j,z+i,WAXED_OXIDIZED_CUT_COPPER);
            s.put(i,h,z+j,WAXED_CUT_COPPER);
            int t=(int)Math.round(.7*j);
            s.put(i,h+t,z+t,GOLD_BLOCK);
            s.put(i,h+t,z+t+(j<0?1:-1),WAXED_CUT_COPPER);
        }
        s.put(0,h+r+2,z,RAW_GOLD_BLOCK);
        for(int k:SIDES){
            s.put(k,h,z,SHROOMLIGHT);
            s.put(0,h,z+k,SHROOMLIGHT);
        }
    }
}
