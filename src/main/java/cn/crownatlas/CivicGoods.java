package cn.crownatlas;

import net.minecraft.world.level.block.Block;
import static cn.crownatlas.Civic.SIDES;
import static java.lang.Math.*;
import static net.minecraft.core.Direction.*;
import static net.minecraft.world.level.block.Blocks.*;

/** Sales floors and working displays follow the product. A trade can be
 * identified from the street, without a floating icon over every stall. */
final class CivicGoods extends CivicArcade {
    private CivicGoods(RelicSite s){super(s,false);}
    static boolean paint(RelicSite s){
        var purpose=CivicForm.trade(s.variant);
        if(purpose==null)return false;
        new CivicGoods(s).build(purpose);
        return true;
    }
    private void build(CivicForm.Trade purpose){
        switch(purpose){
            case SALT -> {
                for(int k:SIDES){
                    q.basin(7*k,-10,5,3);
                    q.canopy(8*k,4,4,3,k<0?LIGHT_BLUE_WOOL:WHITE_WOOL);
                    q.counter(k*8,5,3,CALCITE,OAK_PLANKS);
                    for(int j=0;j<3;j++){
                        int x=(7+2*j)*k;
                        s.column(x,-4,q.level(-4)+1,q.level(-4)+2+j,CALCITE);
                        s.put(x,q.level(-3)+1,-3,QUARTZ_SLAB);
                    }
                }
                q.hoist(-4,-4,6,13,WHITE_WOOL);
            }
            case SHIP -> {
                // Raised drying racks face the low fish counters. A steep
                // smokehouse has its own flue, away from the crowded stalls.
                q.hall(-8,4,-12,5,true);
                for(int z:new int[]{-9,-4,1})q.rack(-8,z,3,GRAY_WOOL);
                s.box(-8,rear+1,-11,-6,rear+4,-10,COBBLESTONE);
                s.column(-7,-10,rear+5,20,BRICKS);
                s.put(-7,21,-10,STONE_BRICK_SLAB);
                q.basin(8,-10,4,3);
                for(int j=0;j<2;j++){
                    q.counter(8,-3+7*j,4,BARREL,SPRUCE_PLANKS);
                    for(int x:new int[]{5,8,11})s.put(x,q.level(-4+7*j)+1,-4+7*j,PACKED_ICE);
                }
                mast(8,7,13,LIGHT_BLUE_WOOL);
            }
            case AMBER -> {
                // Small gilded canopy with a suspended amber chandelier.
                rotunda(0,-6,6,8,YELLOW_WOOL);
                s.column(0,-6,high+7,high+12,CHAIN);
                s.put(0,high+6,-6,HONEY_BLOCK);
                s.put(0,high+5,-6,SHROOMLIGHT);
                for(int k:SIDES){
                    s.put(k,high+6,-6,WAXED_CUT_COPPER);
                    s.hang(k,high+5,-6);
                    q.rack(k*9,-9,3,HONEY_BLOCK);
                    q.counter(k*9,-4,3,HONEYCOMB_BLOCK,SPRUCE_PLANKS);
                }
                q.canopy(8,4,4,3,ORANGE_WOOL);
                q.counter(8,5,4,RAW_GOLD_BLOCK,SPRUCE_PLANKS);
                q.counter(-8,3,4,HONEY_BLOCK,SPRUCE_PLANKS);
            }
            case REFUGE -> {
                // Open herb beds with a high drying wall on the sunny side.
                q.wing(1,-12,6,false);
                for(int z:new int[]{-10,-3,4})q.counter(9,z,3,POTTED_FERN,BIRCH_PLANKS);
                loom(-8,-11,5,9,GREEN_WOOL);
                for(int z:new int[]{-6,3})garden(-8,z,4,2);
                q.rack(-8,7,4,MOSS_BLOCK);
                for(int x=-11;x<=-5;x++)if(x%2!=0)s.put(x,1,6,POTTED_FERN);
            }
            case ASSAY -> {
                balance(-7,7,15,RAW_COPPER_BLOCK,RAW_IRON_BLOCK);
                for(int k:SIDES){
                    gate(k*8,4,4,6,false);
                    q.counter(k*8,2,3,WAXED_COPPER_BLOCK,SMOOTH_STONE);
                    for(int j:new int[]{-11,-2}){
                        stack(k*10,j,k==1?COAL_BLOCK:RAW_IRON_BLOCK);
                        stack(k*6,j,k==1?RAW_COPPER_BLOCK:TUFF);
                    }
                }
            }
            case ABBEY -> {
                // The two arcades face each other across a procession aisle.
                for(int k:SIDES){
                    for(int z=-10;z<=4;z+=7){
                        gate(8*k,z,4,6,true);
                        candles(8*k,z,2);
                    }
                    for(int x:new int[]{4,8,12})
                        s.box(k*x,high+(x==8?12:8),-11,k*x,high+(x==8?12:8),5,
                            s.aligned(timber,false));
                }
                q.rack(0,-11,3,WHITE_WOOL);
            }
            case CLOTH -> {
                // Two blue dye pools and high bands of cloth span the back.
                // These are fully lined baths, not water sources on the slope.
                for(int k:SIDES){
                    q.basin(k*8,4,4,3);
                    loom(k*8,-11,5,13,k==1?BLUE_WOOL:CYAN_WOOL);
                    q.counter(8*k,-3,4,k==1?LIGHT_BLUE_WOOL:PURPLE_WOOL,SPRUCE_PLANKS);
                    q.post(k*12,6,10+high);
                    q.post(k*12,-8,10+high);
                    s.box(k*12,10+high,-8,k*12,10+high,6,s.aligned(timber,false));
                    for(int z=-7;z<=5;z++)if(z%4!=0)
                        s.column(k*12,z,5+high+abs(z%2),9+high,
                            z<0?WHITE_WOOL:k==1?CYAN_WOOL:BLUE_WOOL);
                }
                for(int k:SIDES)stack(4*k,-7,k<0?WHITE_WOOL:CYAN_WOOL);
            }
            case SHEAF -> {
                // Separate slatted grain bins raised above damp soil.
                for(int x:new int[]{-9,0,9})bin(x,-9,x==0?10:7);
                balance(-3,5,10,HAY_BLOCK,IRON_BLOCK);
                for(int k:SIDES)q.counter(k*8,4,4,PUMPKIN,OAK_PLANKS);
                stack(11,7,HAY_BLOCK);stack(-9,7,PUMPKIN);
            }
            case LIBRARY -> {
                gate(0,-10,6,10,true);
                for(int k:SIDES){
                    q.wing(k,-6,5,true);
                    for(int z=-4;z<=2;z++){
                        int y=q.level(z),x=11*k;
                        s.column(x,z,y+1,y+4,BOOKSHELF);
                        s.put(x,y+5,z,SPRUCE_SLAB);
                        if(z%3==0)s.put(x-k,y+1,z,CARTOGRAPHY_TABLE);
                    }
                    q.counter(9*k,6,4,BOOKSHELF,OAK_PLANKS);
                }
                for(int i=-3;i<=3;i++)s.column(i,-12,rear+1,rear+3,BOOKSHELF);
            }
            case GARRISON -> {
                // Crenelled exchange gate. The shields are on full stands
                // with three rows of arrow shafts for sale behind them.
                for(int k:SIDES){
                    int x=k*9;
                    for(int z=-12;z<=-7;z++)for(int i=-3;i<=3;i++){
                        if(abs(i)!=3&&z!=-7&&z!=-12)continue;
                        int top=high+12+(i%2==0&&z%2==0?1:0);
                        s.column(x+i,z,rear+1,top,stone);
                        if(z==-7&&abs(i)==1)s.column(x+i,z,high+7,high+10,IRON_BARS);
                    }
                    s.box(x-3,high+11,-12,x+3,high+11,-7,trim);
                    mast(x,-10,18,k>0?PURPLE_WOOL:BLACK_WOOL);
                    q.rack(x,-3,3,IRON_BARS);
                    q.counter(x,2,4,SMITHING_TABLE,DEEPSLATE_BRICKS);
                    shield(x,6,k>0?PURPLE_WOOL:RED_WOOL);
                }
                gate(0,-9,6,7,false);
            }
            case CARAVAN -> {
                // One large tent and two lower rug stalls with open ends.
                q.canopy(-8,-4,4,8,YELLOW_WOOL);
                loom(-8,-10,4,5,RED_WOOL);
                q.counter(-8,2,4,POTTED_CACTUS,ACACIA_PLANKS);
                for(int z:new int[]{-8,3}){
                    q.canopy(8,z,4,4,z>0?ORANGE_WOOL:RED_WOOL);
                    q.counter(8,z+1,3,POTTED_CACTUS,ACACIA_PLANKS);
                }
                for(int x=-12;x<=-4;x++)for(int v=5;v<=8;v++)
                    s.put(x,1,v,(x+v)%3==0?YELLOW_CARPET:RED_CARPET);
            }
            case APIARY -> {
                // Three open skep roofs, with their lower example in front.
                for(int k:SIDES){
                    skep(8*k,-8,5,8);
                    hives(8*k,-8);
                    garden(k*10,3,2,3);
                }
                skep(0,0,4,6);
                q.counter(0,-4,3,HONEYCOMB_BLOCK,BIRCH_PLANKS);
                hives(-6,7);hives(6,7);
            }
            case EXCHANGE -> {
                // A covered negotiating floor behind two open cargo courts.
                shed(0,-8,11,4,10,SMOOTH_RED_SANDSTONE_STAIRS);
                for(int k:SIDES){
                    q.counter(7*k,-7,4,CARTOGRAPHY_TABLE,DARK_OAK_PLANKS);
                    stack(10*k,1,k==1?BLUE_WOOL:LIGHT_BLUE_WOOL);
                }
                gate(0,-2,6,8,false);
                q.hoist(-11,6,7,12,BARREL);
                s.box(6,1,4,12,1,7,ACACIA_PLANKS);
                for(int x=7;x<=11;x+=2)s.put(x,2,6,BARREL);
            }
            case STARS -> {
                // A pierced ring, with coloured reference marks in the floor.
                rotunda(7,-7,6,9,SMOOTH_SANDSTONE);
                for(int i=-5;i<=5;i++)for(int j=-5;j<=5;j++){
                    int r=i*i+j*j;
                    if(r>=16&&r<=26)s.put(7+i,q.level(-7+j),-7+j,
                        abs(i)==abs(j)||i*j==0?WAXED_CUT_COPPER:BLUE_TERRACOTTA);
                }
                q.counter(7,4,4,WAXED_COPPER_BLOCK,CUT_SANDSTONE);
                for(int z:new int[]{-10,-2,6}){
                    gate(-8,z,4,6,false);
                    q.counter(-8,z,2,CARTOGRAPHY_TABLE,SMOOTH_SANDSTONE);
                }
            }
            case SIGNAL -> {
                // The pole and the hanging fabrics form a broad, stepped fan.
                for(int i=-1;i<=1;i++){
                    mast(i*9,-11,i==0?20:14,i==0?BLUE_WOOL:WHITE_WOOL);
                    loom(8*i,-6,4,7,i==0?LIGHT_BLUE_WOOL:CYAN_WOOL);
                }
                for(int k:SIDES){
                    q.canopy(8*k,4,4,3,k==1?BLUE_WOOL:WHITE_WOOL);
                    q.counter(8*k,5,3,LIGHT_BLUE_WOOL,SPRUCE_PLANKS);
                }
            }
        }
    }
    private void garden(int x,int z,int a,int b){
        for(int i=-a;i<=a;i++)for(int j=-b;j<=b;j++){
            int y=q.level(z+j);
            boolean edge=abs(i)==a||abs(j)==b;
            s.put(x+i,y+1,z+j,edge?timber:MOSS_BLOCK);
            if(!edge)s.put(x+i,y+2,z+j,i%3==0?CORNFLOWER:j%2==1?AZURE_BLUET:OXEYE_DAISY);
        }
    }
    private void candles(int x,int z,int w){
        for(int i=-w;i<=w;i++){
            int y=q.level(z)+1;
            s.put(x+i,y,z,BIRCH_PLANKS);
            s.put(x+i,y+1,z,i==0?LANTERN:i%2==0?WHITE_CANDLE:YELLOW_CANDLE);
        }
    }
    private void bin(int x,int z,int h){
        int y=rear+h;
        for(int k:SIDES)for(int j:SIDES)q.post(x+2*k,z+2*j,y);
        s.box(x-2,rear+3,z-2,x+2,y,z+2,OAK_PLANKS);
        for(int i=-2;i<=2;i++){
            if(i%2==0)s.column(x+i,z+2,rear+4,y,timber);
            else s.column(x+i,z+2,rear+4,y-1,HAY_BLOCK);
        }
        for(int i=0;i<=3;i++)s.box(x-3+i,y+1+i,z-3+i,x+3-i,y+1+i,z+3-i,i==3?timber:trim);
        s.put(x,y+5,z,LANTERN);
    }
    private void shield(int x,int z,Block colour){
        q.post(x,z,6);
        for(int i=-2;i<=2;i++)for(int j=0;j<=4;j++){
            if(j<abs(i))continue;
            s.put(x+i,2+j,z+1,i==0||j==3?WHITE_WOOL:colour);
        }
        s.put(x,5,z+2,RAW_IRON_BLOCK);
    }
    private void skep(int x,int z,int r,int height){
        // The double eave still leaves four clear blocks on a falling site.
        int h=max(7,height+high);
        for(int k:SIDES)for(int j:SIDES)q.post(x+k*(r-1),z+2*j,h);
        for(int i=-r;i<=r;i++)for(int j=-r;j<=r;j++){
            if(!RelicSite.oct(i,j,r))continue;
            int d=r-max(max(abs(i),abs(j)),(2*(abs(i)+abs(j))+2)/3);
            int top=h+d+min(d,2);
            s.column(x+i,z+j,top-2,top,d==0||d==2?DARK_OAK_PLANKS:HAY_BLOCK);
        }
        s.put(x,h+r+3,z,LANTERN);
    }
}
