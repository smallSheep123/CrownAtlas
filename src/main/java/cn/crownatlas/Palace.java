package cn.crownatlas;

import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import static net.minecraft.world.level.block.Blocks.*;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.*;
import static java.lang.Math.*;

/** A local painter for provincial seats. Positive v is inland; h=0 is the
 * raised yard. Bounds are clipped before iterating, including rotated chunks. */
final class Palace {
    static final int[] BOTH={-1,1};
    final Painter p;
    final int x,z,y,x1,x2,v1,v2;
    final PalacePlan plan;
    final Block stone,wall,light,wood,roof,edge,stair,flag,window,metal,frame;
    private record Kit(Block stone,Block wall,Block light,Block wood,Block roof,Block edge,
                       Block stair,Block flag,Block window,Block metal,Block frame){}
    private static Kit materials(Tradition t){
        return switch(t){
            case FIR -> new Kit(STONE_BRICKS,CALCITE,QUARTZ_PILLAR,BIRCH_PLANKS,WAXED_OXIDIZED_CUT_COPPER,
                WAXED_WEATHERED_CUT_COPPER,POLISHED_DIORITE_STAIRS,GREEN_WOOL,
                LIGHT_BLUE_STAINED_GLASS,GOLD_BLOCK,PRISMARINE_BRICKS);
            case FROST -> new Kit(COBBLESTONE,STRIPPED_SPRUCE_WOOD,CALCITE,SPRUCE_PLANKS,DEEPSLATE_TILES,
                DARK_OAK_PLANKS,SPRUCE_STAIRS,BLUE_WOOL,CYAN_STAINED_GLASS,SMOOTH_SANDSTONE,SPRUCE_LOG);
            case IRON -> new Kit(POLISHED_BLACKSTONE_BRICKS,DEEPSLATE_BRICKS,POLISHED_ANDESITE,
                DARK_OAK_PLANKS,DEEPSLATE_TILES,WAXED_WEATHERED_CUT_COPPER,DEEPSLATE_BRICK_STAIRS,
                BLACK_WOOL,ORANGE_STAINED_GLASS,WAXED_CUT_COPPER,BRICKS);
            case RIVER -> new Kit(STONE_BRICKS,WHITE_TERRACOTTA,SMOOTH_SANDSTONE,DARK_OAK_PLANKS,
                DARK_PRISMARINE,DARK_OAK_PLANKS,DARK_OAK_STAIRS,CYAN_WOOL,LIGHT_BLUE_STAINED_GLASS,
                WAXED_EXPOSED_CUT_COPPER,STRIPPED_DARK_OAK_LOG);
            case BAY -> new Kit(CUT_SANDSTONE,CALCITE,SMOOTH_SANDSTONE,JUNGLE_PLANKS,BRICKS,
                TERRACOTTA,SMOOTH_SANDSTONE_STAIRS,LIGHT_BLUE_WOOL,BLUE_STAINED_GLASS,GOLD_BLOCK,WARPED_PLANKS);
            case SAND -> new Kit(CUT_SANDSTONE,SANDSTONE,SMOOTH_SANDSTONE,ACACIA_PLANKS,
                WAXED_OXIDIZED_CUT_COPPER,WAXED_WEATHERED_CUT_COPPER,SMOOTH_SANDSTONE_STAIRS,
                YELLOW_WOOL,CYAN_STAINED_GLASS,GOLD_BLOCK,RED_SANDSTONE);
            case GRAIN -> new Kit(STONE_BRICKS,WHITE_TERRACOTTA,CALCITE,OAK_PLANKS,MUD_BRICKS,
                DARK_OAK_PLANKS,MUD_BRICK_STAIRS,YELLOW_WOOL,YELLOW_STAINED_GLASS,GOLD_BLOCK,STRIPPED_DARK_OAK_LOG);
            default -> throw new IllegalArgumentException("No provincial seat in "+t);
        };
    }
    static void paint(Painter p,CityPlan c){
        int x=c.t.x()+72,z=c.t.z();
        if(!p.intersects(x-66,z-135,x+63,z-6))return;
        var estate=new Palace(p,c,x,z);
        PalaceApproach.paint(estate);
        PalaceCourt.paint(estate);
        PalacePlan q=estate.plan;
        if(estate.hit(q.left,q.front,q.right,q.back))PalaceBuildings.paint(estate);
    }
    private Palace(Painter p,CityPlan c,int x,int z){
        this.p=p;this.x=x;this.z=z;
        plan=PalacePlan.of(c);y=plan.floorY(c);
        x1=max(-66,p.x0-x);x2=min(63,p.x0+15-x);
        v1=max(6,z-p.z0-15);v2=min(135,z-p.z0);
        Kit k=materials(c.style);
        wall=k.wall;light=k.light;wood=k.wood;roof=k.roof;edge=k.edge;
        stair=k.stair;flag=k.flag;window=k.window;metal=k.metal;frame=k.frame;stone=k.stone;
    }
    boolean hit(int a,int b,int c,int d){return a<=x2&&b<=v2&&c>=x1&&d>=v1;}
    boolean owns(int u,int v){return u>=x1&&u<=x2&&v>=v1&&v<=v2;}
    int ground(int u,int v){return p.ground(x+u,z-v)-y;}
    void set(int u,int h,int v,Block b){if(owns(u,v))p.set(x+u,y+h,z-v,b);}
    void set(int u,int h,int v,BlockState s){if(owns(u,v))p.set(x+u,y+h,z-v,s);}
    void post(int u,int v,int bottom,int top,Block b){
        if(bottom<=top&&owns(u,v))p.box(x+u,y+bottom,z-v,x+u,y+top,z-v,b);
    }
    void box(int a,int h,int b,int c,int k,int d,Block block){
        if(k<h)return;
        int i=max(x1,min(a,c)),j=min(x2,max(a,c)),m=max(v1,min(b,d)),n=min(v2,max(b,d));
        if(i<=j&&m<=n)p.box(x+i,y+h,z-m,x+j,y+k,z-n,block);
    }
    void grade(int u,int v,int floor,Block b){
        int g=ground(u,v);
        if(g>floor)post(u,v,floor+1,g+1,AIR);
        if(g<floor)post(u,v,g,floor-1,stone);
        set(u,floor,v,b);
    }
    void flag(int u,int v,int h,int size){
        post(u,v,h,h+size+3,DARK_OAK_FENCE);
        set(u,h+size+4,v,metal);
        for(int d=1;d<=size;d++){
            int hi=h+size+3-(d>size/2?1:0);
            post(u+d,v,hi-(d==size?1:3),hi,d==2?light:flag);
        }
    }
    void lantern(int u,int v,int lo,int hi){
        if(!owns(u,v))return;
        post(u,v,lo+1,hi,CHAIN);
        set(u,lo,v,LANTERN.defaultBlockState().setValue(HANGING,true));
    }
}
