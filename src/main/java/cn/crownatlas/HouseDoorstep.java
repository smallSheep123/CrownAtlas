package cn.crownatlas;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LayeredCauldronBlock;
import static cn.crownatlas.HouseFrame.*;
import static cn.crownatlas.HouseResidence.base;
import static net.minecraft.world.level.block.Blocks.*;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.PERSISTENT;
import static java.lang.Math.*;

/** The two-block setback beside each home belongs to its inhabitants.
 * Ground it locally and never build over the three files of the front walk. */
final class HouseDoorstep {
    private HouseDoorstep(){}
    static void paint(HouseRoofline r,int s){
        HouseFrame f=r.f;
        int a=r.a,b=r.b,z=b+2,x=s*a;
        if(!f.hit(4*s,-b-2,s*(a+2),b+2))return;
        Block floor=switch(f.tradition){
            case SAND->SMOOTH_SANDSTONE;
            case BAY,FIR->POLISHED_DIORITE;
            case FROST,IRON->COBBLED_DEEPSLATE;
            case MAPLE,RIVER->f.wood;
            case RED->BRICKS;
            case GRAIN->PACKED_MUD;
        };
        if(r.poor)floor=COARSE_DIRT;
        for(int i=4;i<=a+1;i++){
            int u=s*i;
            base(f,u,z-1,floor);
            base(f,u,z,floor);
        }
        switch(f.tradition){
            case RED -> {
                f.fill(x,1,z,x,4,z,BRICKS);
                f.fill(3*s,4,z,x,4,z,BRICKS);
                f.put(x-s,3,z,stair(BRICK_STAIRS,f.edge(s),true));
                if(r.rich){
                    f.put(x,1,z,CHISELED_STONE_BRICKS);
                    f.fill(4*s,1,z-1,(a-1)*s,1,z-1,BOOKSHELF);
                    f.candle(4*s,2,z-1,3);
                }else{
                    f.put(x-s,1,z,f.wood);
                    f.put(x-s,2,z,r.poor?FLOWER_POT:POTTED_RED_TULIP);
                }
            }
            case RIVER -> {
                f.upright(x,z,1,4);
                f.railU(3*s,4,z,x);
                for(int i=4;i<a;i++)f.put(i*s,1,z,axis(STRIPPED_OAK_LOG,f.front));
                f.put(4*s,2,z,r.rich?POTTED_BLUE_ORCHID:LIGHT_BLUE_CARPET);
                if(s==r.down){
                    f.put(s*(a+1),1,z,BARREL);
                    f.put(s*(a+1),2,z,SPRUCE_TRAPDOOR);
                }
            }
            case FIR -> {
                f.fill(x,1,z,x,4,z,r.poor?f.beams:QUARTZ_PILLAR);
                f.fill(3*s,4,z,x,4,z,f.trim);
                f.put(x-s,3,z,stair(SMOOTH_QUARTZ_STAIRS,f.edge(s),true));
                f.put(x-s*2,4,z,CHISELED_QUARTZ_BLOCK);
                f.put(4*s,1,z-1,SMOOTH_QUARTZ);
                f.put(4*s,2,z-1,r.rich?POTTED_LILY_OF_THE_VALLEY:POTTED_SPRUCE_SAPLING);
            }
            case IRON -> {
                f.put(x,1,z,POLISHED_BLACKSTONE);
                if(s==r.down){
                    f.put(x,2,z,r.rich?CHISELED_POLISHED_BLACKSTONE:COAL_BLOCK);
                    f.put(x-s,1,z,CAULDRON);
                }else{
                    f.put(x,2,z,IRON_BARS);
                    f.put(x,3,z,LANTERN);
                    f.put(x-s,1,z,STRIPPED_DARK_OAK_LOG);
                }
                f.fill(x-1,4,z-1,x+1,4,z-1,DEEPSLATE_TILE_SLAB);
            }
            case FROST -> {
                for(int i=4;i<=a;i++){
                    f.fill(i*s,1,z-1,i*s,1+(i+1)%2,z-1,axis(SPRUCE_LOG,f.front));
                    f.put(i*s,1,z,axis(SPRUCE_LOG,f.front));
                    f.put(i*s,3,z-1,SPRUCE_PLANKS);
                    f.put(i*s,3,z,stair(SPRUCE_STAIRS,f.face(-1),false));
                }
                f.upright(x+s,z,1,3);f.railU(3*s,4,z,x+s);
            }
            case BAY -> {
                f.fill(x,1,z,x,4,z,QUARTZ_PILLAR);
                f.fill(3*s,4,z,x,4,z,SMOOTH_QUARTZ);
                f.put(x-s,3,z,stair(SMOOTH_QUARTZ_STAIRS,f.edge(s),true));
                f.put(4*s,1,z-1,f.wood);
                f.put(4*s,2,z-1,s==r.down?POTTED_CORNFLOWER:POTTED_ORANGE_TULIP);
                if(r.rich)f.light(x-2*s,3,z);
            }
            case SAND -> {
                for(int i=4;i<=a;i++)f.put(i*s,4,z,i%2==0?ORANGE_WOOL:WHITE_WOOL);
                f.fill(x,1,z,x,3,z,CUT_SANDSTONE);
                if(s!=r.down){
                    f.put(4*s,1,z,WATER_CAULDRON.defaultBlockState().setValue(LayeredCauldronBlock.LEVEL,3));
                }else{
                    f.put(4*s,1,z,RED_TERRACOTTA);f.put(4*s,2,z,POTTED_CACTUS);
                }
            }
            case MAPLE -> {
                f.upright(x,z,1,4);f.railU(3*s,4,z,x);
                f.light(x-s,3,z);
                for(int i=4;i<a;i++)f.put(i*s,1,z-1,top(f.slab));
                f.put(x-s,2,z-1,r.rich?POTTED_CHERRY_SAPLING:POTTED_BAMBOO);
            }
            case GRAIN -> {
                for(int i=4;i<=a;i++){
                    f.put(i*s,1,z-1,HAY_BLOCK);
                    if(r.rich||i==a)f.put(i*s,2,z-1,HAY_BLOCK);
                    f.put(i*s,3,z-1,f.wood);
                    f.put(i*s,3,z,stair(f.roof,f.face(-1),false));
                }
                f.put(4*s,1,z,s==r.down?COMPOSTER:r.variant==1?PUMPKIN:MELON);
                f.upright(x+s,z,1,3);f.railU(3*s,4,z,x+s);
            }
        }
        if(f.tradition==Tradition.RIVER&&s==r.down)return;
        if(r.rich)garden(r,s);
        else if(s==r.down)work(r,s);
        else if(r.variant%2==0)line(r,s);
    }
    private static void garden(HouseRoofline r,int s){
        var f=r.f;
        int x=s*(r.a+2);
        var plant=switch(f.tradition){
            case MAPLE->CHERRY_LEAVES;
            case FROST,FIR->SPRUCE_LEAVES;
            case BAY,SAND->FLOWERING_AZALEA_LEAVES;
            default->f.leaves;
        };
        Block stone=switch(f.tradition){
            case SAND->CHISELED_SANDSTONE;
            case IRON,FROST->CHISELED_POLISHED_BLACKSTONE;
            case MAPLE,RIVER,GRAIN->f.beams;
            case BAY,FIR->CHISELED_QUARTZ_BLOCK;
            case RED->BRICKS;
        };
        for(int v=1-r.b;v<r.b;v++){
            if(!f.local(x,v))continue;
            int y=f.grade(x,v);
            if(abs(v)==r.b-1||v==0){
                f.fill(x,y,v,x,y+2,v,stone);f.put(x,y+3,v,LANTERN);
            }else{
                f.put(x,y,v,ROOTED_DIRT);
                f.put(x,y+1,v,plant.defaultBlockState().setValue(PERSISTENT,true));
            }
        }
    }
    private static void work(HouseRoofline r,int s){
        HouseFrame f=r.f;
        int x=s*(r.a+2);
        Block cargo=switch(f.tradition){
            case RED->BRICKS;
            case SAND->TERRACOTTA;
            case MAPLE->BAMBOO_BLOCK;
            case FROST,FIR->SPRUCE_LOG;
            case IRON->COAL_BLOCK;
            case GRAIN->HAY_BLOCK;
            case RIVER,BAY->STRIPPED_DARK_OAK_LOG;
        };
        for(int v=-2;v<=2;v++){
            base(f,x,v,COARSE_DIRT);
            f.put(x,1,v,cargo);
            if(v<0&&r.variant!=0)f.put(x,2,v,cargo);
            if(r.poor){
                if(abs(v)==2)f.upright(x,v,1,3);
                f.put(x-s,4,v,f.wood);
                f.put(x,3,v,stair(f.stairs,f.edge(-s),false));
            }
        }
    }
    private static void line(HouseRoofline r,int s){
        HouseFrame f=r.f;
        int x=s*(r.a+2);
        for(int v=-3;v<=3;v++){
            if(abs(v)==3){
                base(f,x,v,COBBLESTONE);
                f.upright(x,v,1,4);
            }else{
                f.put(x,4,v,axis(CHAIN,f.front));
                if((v&1)==0)f.put(x,3,v,v==0?Civic.colour(f.tradition):WHITE_WOOL);
            }
        }
    }
}
