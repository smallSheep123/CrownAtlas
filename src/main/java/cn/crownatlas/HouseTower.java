package cn.crownatlas;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.properties.BellAttachType;

import static cn.crownatlas.HouseFrame.*;
import static net.minecraft.world.level.block.Blocks.*;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.BELL_ATTACHMENT;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING;

/** A tapering tower mill, and the stair turret, open lantern and roof of
 * the meeting house. Both top storeys are accessible from the inside. */
final class HouseTower {
    private HouseTower(){}
    private static boolean within(int x,int z,int radius){
        return Math.max(Math.abs(x),Math.abs(z))<=radius&&Math.abs(x)+Math.abs(z)<=radius*3/2;
    }
    private static void deck(HouseFrame f,int y,int r,Block material){
        for(int i=-r;i<=r;i++)for(int j=-r;j<=r;j++)
            if(within(i,j,r))f.put(i,y,j,material);
    }
    static void mill(HouseHall h){
        var f=h.f;
        int lift=f.city||f.kind==0&&f.dice(5,-1,3)==1?5:0;
        int deck=20+lift,axle=16+lift;
        for(int story=0;story<deck/5;story++){
            int y=story*5,r=story==0?6:story==1?5:4;
            deck(f,y,r,story==0?STONE_BRICKS:f.wood);
            for(int i=-r;i<=r;i++)for(int j=-r;j<=r;j++){
                if(!within(i,j,r)||within(i,j,r-1))continue;
                int end=Math.max(Math.abs(i),Math.abs(j)),side=Math.min(Math.abs(i),Math.abs(j));
                boolean upright=end==r&&side==r/2;
                for(int k=1;k<=4;k++){
                    Block brick=story==0?f.rubble(i,y+k,j):y==deck-5?f.wood:f.light;
                    if(upright)f.put(i,y+k,j,f.post);
                    else if(end==r&&side==0&&(k==2||k==3)&&j!=-r)
                        f.put(i,y+k,j,j==0?f.sidePane:f.pane);
                    else f.put(i,y+k,j,brick);
                }
                f.put(i,y+5,j,story==0?STONE_BRICKS:f.trim);
            }
            f.railU(-r,r==6?5:y+5,0,r);
            HouseRooms.lamp(f,-2,y,1);
        }
        for(int i:HouseHall.BOTH){
            f.upright(i,6,1,3);
            f.put(i*2,1,7,STONE_BRICKS);f.upright(i*2,7,2,3);
            f.put(i*2,4,7,stair(f.stairs,f.face(-1),false));
        }
        f.railU(-2,3,6,2);f.fill(-2,4,6,2,4,7,f.trim);
        f.door(0,1,6,f.front,true);
        f.light(1,3,7);
        f.fill(3,1,1,4,1,2,HAY_BLOCK);f.put(4,2,1,HAY_BLOCK);
        f.fill(-4,1,-2,-3,1,-2,BARREL);f.put(-4,2,-2,BARREL);
        f.fill(-2,1,3,-1,1,4,WHITE_WOOL);
        f.put(-1,2,4,BROWN_WOOL);
        f.fill(-1,1,-1,1,1,1,POLISHED_ANDESITE);
        for(int i:HouseHall.BOTH){
            f.put(i,2,0,SMOOTH_STONE_SLAB);
            f.put(0,2,i,SMOOTH_STONE_SLAB);
            f.fill(i*3,6,-1,i*3,6,2,HAY_BLOCK);
            f.put(i*3,7,2,HAY_BLOCK);
            f.put(i*2,11,-1,BARREL);
        }
        f.upright(0,0,1,axle);
        f.railU(-2,7,0,2);
        f.upright(0,-3,1,deck-1);
        f.fill(0,1,-2,0,deck-1,-2,LADDER.defaultBlockState().setValue(HORIZONTAL_FACING,f.front));
        // Two-storey corbels carry the gallery. Recess the opening into the
        // straight section of the wall so the threshold is a full plank.
        deck(f,10,6,SPRUCE_PLANKS);
        f.put(0,10,-2,LADDER.defaultBlockState().setValue(HORIZONTAL_FACING,f.front));
        f.put(0,10,0,f.post);f.put(0,10,-3,f.post);
        for(int i:HouseHall.BOTH){
            for(int j=-3;j<=3;j++){
                f.put(j,11,i*6,Math.abs(j)==3?SPRUCE_LOG.defaultBlockState():rail(SPRUCE_FENCE,f.side));
                f.put(i*6,11,j,Math.abs(j)==3?SPRUCE_LOG.defaultBlockState():rail(SPRUCE_FENCE,f.front));
                if((j&1)==0){
                    f.put(j,9,i*6,stair(SPRUCE_STAIRS,f.face(-i),true));
                    f.put(i*6,9,j,stair(SPRUCE_STAIRS,f.edge(-i),true));
                }
            }
            for(int j:HouseHall.BOTH){
                f.put(i*5,11,j*4,f.branch(SPRUCE_FENCE,-i,-j));
                f.put(i*4,11,j*5,f.branch(SPRUCE_FENCE,-i,-j));
                f.put(i*5,11,j*3,f.branch(SPRUCE_FENCE,i,j));
                f.put(i*3,11,j*5,f.branch(SPRUCE_FENCE,i,j));
                f.put(i*4,11,j*4,f.branch(SPRUCE_FENCE,i,j));
            }
        }
        f.door(1,11,4,f.front,true);f.put(1,11,3,AIR);f.put(1,12,3,AIR);
        deck(f,deck,5,f.trim);
        for(int y=deck+1;y<=deck+5;y++){
            int r=deck+6-y;
            deck(f,y,r,DEEPSLATE_TILES);
            for(int i:HouseHall.BOTH){
                int q=r/2;
                f.fill(-q,y,i*r,q,y,i*r,stair(DEEPSLATE_TILE_STAIRS,f.face(-i),false));
                f.fill(i*r,y,-q,i*r,y,q,stair(DEEPSLATE_TILE_STAIRS,f.edge(-i),false));
            }
        }
        f.put(0,deck+6,0,WAXED_EXPOSED_CUT_COPPER);f.put(0,deck+7,0,LIGHTNING_ROD);
        // The backs of the sailcloths sit outside both the cornice and the
        // gallery. Each arm has a solid elbow wherever the raster changes.
        f.railV(0,axle,0,9);
        for(int n=0;n<4;n++)for(int i=1;i<=10;i++){
            int y=-(i+1)/3;
            if(y!=-i/3)wing(f,axle,n,i,y+1,DARK_OAK_WOOD);
            wing(f,axle,n,i,y,DARK_OAK_WOOD);
            if(i<3)continue;
            int width=i==3||i==10?2:3;
            for(int j=1;j<=width;j++){
                Block cloth=i==9?(f.coast?CYAN_WOOL:RED_WOOL):j==width?SMOOTH_SANDSTONE:WHITE_WOOL;
                wing(f,axle,n,i,y+j,cloth);
            }
        }
        f.put(0,axle,10,WAXED_CUT_COPPER);
    }
    private static void wing(HouseFrame f,int axle,int n,int x,int y,Block b){
        for(int i=0;i<n;i++){int old=x;x=-y;y=old;}
        f.put(x,axle+y,9,b);
    }

    /** Upper workroom of a guild house, or the charter room below a
     * council watch. Its stair arrives at the same side as the bedrooms. */
    static void garret(HouseHall h){
        HouseFrame f=h.f;
        int west=1-h.a;
        boolean council=h.use==SettlementPlan.Use.HALL;
        boolean inn=h.use==SettlementPlan.Use.LODGE;
        f.fill(west,11,-h.b+3,west,13,-1,council?BOOKSHELF:f.wood);
        f.fill(west,11,2,west,11,h.b-2,STRIPPED_OAK_LOG);
        f.put(west,12,2,council?LECTERN:inn?CAKE:LOOM);
        f.candle(west,12,3,2);
        for(int i=-1;i<2;i++){
            f.put(i,11,-h.b+1,SPRUCE_PLANKS);
            f.put(i,12,-h.b+1,council?BOOKSHELF:inn?BARREL:i==0?CYAN_WOOL:RED_WOOL);
        }
        for(int i=0;i<=h.b-2;i++)f.put(0,11,i,council?RED_CARPET:LIGHT_GRAY_CARPET);
        HouseRooms.lamp(f,1,10,1);
        if(!council){
            if(inn){
                for(int i:new int[]{-3,-1})f.bed(i,11,-h.b+3,i==-1?BROWN_BED:CYAN_BED);
                f.fill(-2,11,-h.b+3,-2,13,-h.b+5,f.wood);
                f.put(-2,14,-h.b+5,f.post);
            }else{
                f.fill(-3,11,0,-2,11,0,BARREL);
                f.fill(-3,12,0,-2,12,0,h.use==SettlementPlan.Use.WEAVE?WHITE_WOOL:HAY_BLOCK);
            }
            return;
        }
        int x=-2,z=0,y=h.eave+12;
        boolean castle=f.kind==4;
        // A solid stone chimney-like shaft carries the watch room past
        // the ridge; the opening on the lower floor is under the ladder.
        f.fill(x-2,15,z-2,x+2,y,z+2,castle?STONE_BRICKS:f.trim);
        f.fill(x-1,15,z-1,x+1,y-1,z+1,AIR);
        f.upright(x,z-2,11,y);
        for(int j:HouseHall.BOTH){
            f.fill(x+j*2,y-3,z,x+j*2,y-1,z,f.sidePane);
            f.fill(x+1,y-3,z+j*2,x+1,y-1,z+j*2,f.pane);
            for(int i:HouseHall.BOTH)f.upright(x+i*2,z+j*2,15,y);
        }
        f.fill(x-3,y,z-3,x+3,y,z+3,castle?POLISHED_ANDESITE:SPRUCE_PLANKS);
        // The steep copper gables would otherwise seal the ladder exit.
        f.fill(x-2,y+1,z-2,x+2,y+4,z+2,AIR);
        f.fill(x,11,z-1,x,y,z-1,LADDER.defaultBlockState().setValue(HORIZONTAL_FACING,f.front));
        for(int i:HouseHall.BOTH){
            for(int j=-3;j<=3;j++){
                if(castle){
                    int crest=(j&1)==0?1:2;
                    f.fill(x+j,y+1,z+i*3,x+j,y+crest,z+i*3,STONE_BRICKS);
                    f.fill(x+i*3,y+1,z+j,x+i*3,y+crest,z+j,STONE_BRICKS);
                }else{
                    f.put(x+j,y+1,z+i*3,rail(SPRUCE_FENCE,f.side));
                    f.put(x+i*3,y+1,z+j,rail(SPRUCE_FENCE,f.front));
                }
            }
            for(int j:HouseHall.BOTH){
                f.put(x+i*2,y-1,z+j*3,stair(f.stairs,f.face(-j),true));
                f.put(x+i*3,y-1,z+j*2,stair(f.stairs,f.edge(-i),true));
                if(!castle)f.upright(x+i*3,z+j*3,y+1,y+5);
            }
        }
        if(castle){
            for(int i:HouseHall.BOTH)f.put(x+i*3,y+3,z+3,LANTERN);
            f.upright(x-2,z+2,y+1,y+8);
            f.fill(x-1,y+6,z+2,x+1,y+8,z+2,RED_WOOL);
            f.fill(x+2,y+7,z+2,x+2,y+8,z+2,RED_WOOL);
            f.put(x,y+7,z+2,YELLOW_WOOL);
        }else{
            for(int i=-4;i<=4;i++){
                int top=y+5+(4-Math.abs(i));
                f.fill(x+i,top-1,z-4,x+i,top-1,z+4,SPRUCE_PLANKS);
                f.fill(x+i,top,z-4,x+i,top,z+4,i==0?f.along:stair(f.roof,f.edge(-i),false));
            }
            for(int i:HouseHall.BOTH)f.railU(x-3,y+5,z+i*3,x+3);
            f.railU(x-3,y+5,z,x+3);f.put(x,y+4,z,CHAIN);f.light(x,y+3,z);
            f.fill(x,y+10,z-4,x,y+10,z+4,f.cap);
        }
    }

    static int bellFloor(HouseHall h){
        return (h.f.tradition==Tradition.BAY?5:h.f.tradition==Tradition.FIR?3:0)+switch(h.f.kind){
            case 1->22;
            case 2->19;
            case 3->21;
            case 4->24;
            default->h.f.dice(2,3,2)==0?17:16;
        };
    }
    static void belfry(HouseHall h){
        HouseFrame f=h.f;
        int x=h.a-3,z=h.b-3,deck=bellFloor(h);
        Block shaft=switch(f.tradition){
            case RED,IRON -> BRICKS;
            case BAY,FIR -> CALCITE;
            case SAND -> SMOOTH_SANDSTONE;
            case FROST,RIVER -> STRIPPED_SPRUCE_WOOD;
            default -> f.light;
        };
        f.fill(x-2,1,z-2,x+2,deck,z+2,shaft);
        f.fill(x-1,1,z-1,x+1,deck,z+1,AIR);
        for(int i:HouseHall.BOTH)for(int j:HouseHall.BOTH){
            int a=x+2*i,b=z+2*j;
            f.fill(a,1,b,a,deck,b,CHISELED_STONE_BRICKS);
            for(int y=2;y<=deck;y++)if(y%5!=0)f.put(a,y,b,
                    f.tradition==Tradition.FROST?SPRUCE_LOG:f.tradition==Tradition.BAY?SMOOTH_SANDSTONE:f.rubble(a,y,b));
        }
        f.fill(x-2,1,z,x-2,3,z,AIR);
        f.fill(x-2,2,z-1,x-2,2,z+1,STONE_BRICKS);
        f.put(x-2,2,z,AIR);
        for(int y=6;y<=deck;y+=5){
            if(y<deck-3)f.fill(x-1,y,z-1,x+1,y,z+1,f.wood);
            f.fill(x,y-2,z+2,x,y-1,z+2,f.pane);
            f.fill(x+2,y-2,z,x+2,y-1,z,f.sidePane);
        }
        if(f.tradition!=Tradition.GRAIN){
            for(int i:HouseHall.BOTH)for(int y=10;y<deck-1;y+=5){
                Block course=f.tradition==Tradition.BAY?CYAN_TERRACOTTA:f.trim;
                f.fill(x-2,y,z+i*2,x+2,y,z+i*2,course);
                f.fill(x+i*2,y,z-2,x+i*2,y,z+2,course);
            }
        }
        f.fill(x-3,deck,z-3,x+3,deck,z+3,f.mountain?SPRUCE_PLANKS:POLISHED_ANDESITE);
        for(int j:HouseHall.BOTH){
            f.railU(x-2,deck+5,z+j*2,x+2);
            f.railV(x+j*2,deck+5,z-2,z+2);
            f.fill(x-1,deck+1,z+j*2,x+1,deck+1,z+j*2,rail(SPRUCE_FENCE,f.side));
            f.fill(x+2*j,deck+1,z-1,x+2*j,deck+1,z+1,rail(SPRUCE_FENCE,f.front));
            for(int i:HouseHall.BOTH){
                f.upright(x+i*2,z+j*2,deck+1,deck+5);
                f.put(x+i*2,deck+4,z+j,stair(SPRUCE_STAIRS,f.face(j),true));
                f.put(x+i,deck+4,z+j*2,stair(SPRUCE_STAIRS,f.edge(i),true));
                if(f.kind==4){
                    f.fill(x+i*3,deck-1,z+j*3,x+i*3,deck+2,z+j*3,CHISELED_STONE_BRICKS);
                    f.put(x+i*3,deck+3,z+j*3,LANTERN);
                }
            }
        }
        f.fill(x,1,z-1,x,deck,z-1,LADDER.defaultBlockState().setValue(HORIZONTAL_FACING,f.front));
        f.railU(x-2,deck+4,z,x+2);
        f.put(x,deck+3,z,BELL.defaultBlockState().setValue(HORIZONTAL_FACING,f.front)
                .setValue(BELL_ATTACHMENT,BellAttachType.CEILING));
        for(int i:HouseHall.BOTH)f.light(x+i,deck+3,z);
        if(f.tradition==Tradition.SAND){
            HouseDetails.dome(f,x,deck+6,z,3);
            return;
        }
        int pitch=switch(f.tradition){
            case FIR -> 4;
            case FROST,RED -> 3;
            case MAPLE,IRON,RIVER -> 1;
            default -> 2;
        };
        int peak=deck+6+pitch*3;
        Block tile=f.tradition==Tradition.GRAIN?DEEPSLATE_TILES:f.shingle;
        Block shingles=f.tradition==Tradition.GRAIN?DEEPSLATE_TILE_STAIRS:f.roof;
        for(int r=3;r>=0;r--){
            int y=peak-r*pitch,end=y+pitch-1;
            f.fill(x-r,y,z-r,x+r,end,z+r,r==0?WAXED_EXPOSED_CUT_COPPER:tile);
            for(int j:HouseHall.BOTH)if(r>0){
                f.fill(x-r+1,end,z+r*j,x+r-1,end,z+r*j,stair(shingles,f.face(-j),false));
                f.fill(x+r*j,end,z-r+1,x+r*j,end,z+r-1,stair(shingles,f.edge(-j),false));
            }
        }
        int tip=peak+pitch+2;
        f.fill(x,tip-2,z,x,tip,z,SPRUCE_FENCE);
        Block flag=switch(f.tradition){
            case BAY,RIVER -> CYAN_WOOL;
            case FIR -> GREEN_WOOL;
            case FROST -> BLUE_WOOL;
            case IRON -> PURPLE_WOOL;
            case GRAIN -> YELLOW_WOOL;
            default -> RED_WOOL;
        };
        f.fill(x-2,tip,z,x-1,tip,z,flag);
        f.put(x-1,tip-1,z,ORANGE_WOOL);f.put(x,tip+1,z,LIGHTNING_ROD);
        if(f.kind==1||f.tradition==Tradition.BAY){
            // A pale dial, set between the two exposed floor courses.
            for(int a=-2;a<=2;a++)for(int b=-2;b<=2;b++){
                int r=a*a+b*b;
                if(r>5)continue;
                Block face=r>=4?WAXED_CUT_COPPER:(a==0&&b>=0||a==1&&b==0)?DEEPSLATE_TILES:SMOOTH_SANDSTONE;
                f.put(x+a,deck-4+b,z+3,face);
            }
        }
    }
}
