package cn.crownatlas;

import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import static cn.crownatlas.Civic.*;
import static java.lang.Math.*;
import static net.minecraft.core.Direction.*;
import static net.minecraft.world.level.block.Blocks.*;

/** Shared survey and joinery for public courts, in the same frame as Civic.
 * z=10 is the top of the existing entrance ramp. A three-file centre aisle
 * is left open to z=0. A second terrace follows the ground at the rear.
 * Coordinates are resolved independently for every intersecting chunk. */
final class PublicCourt {
    final RelicSite s;
    final Tradition style;
    final int tier,rear,high;
    final Block base,wood,cap,stair,fabric;
    PublicCourt(RelicSite s,boolean stable){
        this.s=s;
        style=s.tradition();
        tier=CityPlan.rank(s.variant).ordinal();
        int l=s.ground(-10,-7),r=s.ground(10,-7);
        high=l==r?(s.roll(6,2,1,2)==0?1:-1):l>r?-1:1;
        rear=max(-2,min(2,(int)round((l+r+s.ground(0,-12))/3.)));
        s.workingLevel=this::level;
        wood=switch(style){
            case MAPLE -> STRIPPED_MANGROVE_LOG;
            case GRAIN -> STRIPPED_OAK_LOG;
            case FIR -> STRIPPED_BIRCH_LOG;
            case SAND,BAY -> STRIPPED_ACACIA_LOG;
            case FROST -> SPRUCE_LOG;
            default -> STRIPPED_DARK_OAK_LOG;
        };
        base=switch(style){
            case SAND,BAY -> CUT_SANDSTONE;
            case MAPLE -> MUD_BRICKS;
            case IRON,FROST -> DEEPSLATE_BRICKS;
            case FIR -> POLISHED_DIORITE;
            case RED -> BRICKS;
            case RIVER,GRAIN -> STONE_BRICKS;
        };
        cap=switch(style){
            case SAND -> SMOOTH_SANDSTONE;
            case BAY -> RED_SANDSTONE;
            case MAPLE -> DARK_OAK_PLANKS;
            case FROST,IRON -> DEEPSLATE_TILES;
            case FIR -> WAXED_WEATHERED_CUT_COPPER;
            case RED -> BRICKS;
            case RIVER -> WAXED_OXIDIZED_CUT_COPPER;
            case GRAIN -> SPRUCE_PLANKS;
        };
        stair=switch(style){
            case SAND -> SMOOTH_SANDSTONE_STAIRS;
            case BAY -> RED_SANDSTONE_STAIRS;
            case MAPLE -> DARK_OAK_STAIRS;
            case FROST,IRON -> DEEPSLATE_TILE_STAIRS;
            case FIR -> WAXED_WEATHERED_CUT_COPPER_STAIRS;
            case RED -> BRICK_STAIRS;
            case RIVER -> WAXED_OXIDIZED_CUT_COPPER_STAIRS;
            case GRAIN -> SPRUCE_STAIRS;
        };
        fabric=colour(style);
        for(int x=max(-13,s.x1);x<=min(13,s.x2);x++)for(int z=max(-13,s.z1);z<=min(9,s.z2);z++){
            int y=level(z),roll=s.roll(x,0,z,31);
            Block stone=stable?(roll<4?COARSE_DIRT:PACKED_MUD):switch(style){
                case BAY,SAND -> roll<4?CUT_SANDSTONE:SMOOTH_SANDSTONE;
                case MAPLE,GRAIN -> roll<8?PACKED_MUD:MUD_BRICKS;
                case FIR -> roll<5?POLISHED_DIORITE:STONE_BRICKS;
                case RIVER -> z%6==0?DARK_OAK_PLANKS:SPRUCE_PLANKS;
                default -> roll<6?ANDESITE:COBBLESTONE;
            };
            if(abs(x)==13||z==-13||abs(x)==2&&z>=0||z==-6)stone=base;
            s.floor(x,y,z,stone);
            if(y<level(z-1))s.stair(x,y+1,z,stair,NORTH);
            if(y<level(z+1))s.stair(x,y+1,z,stair,SOUTH);
        }
    }
    int level(int z){
        if(z>=0)return 0;
        if(z<=-6)return rear;
        return (int)round(-z*rear/6.);
    }
    void post(int x,int z,int top){
        int y=level(z);
        s.column(x,z,y+1,top,wood);
        s.put(x,y+1,z,base);
    }
    void hang(int x,int z,int beam,int length){
        s.column(x,z,beam-length+1,beam-1,CHAIN);
        s.hang(x,beam-length,z);
    }
    // Each colonnade is a lean-to with a raised outboard wall. Columns
    // land on individual treads and the continuous lintel stays horizontal.
    void wing(int side,int back,int front,boolean wall){
        int inner=side*5,outer=side*12,h=7+max(0,rear)+tier;
        if(!s.near(side*9,(back+front)/2,max(5,(front-back+3)/2)))return;
        for(int z=back;z<=front;z++){
            int y=level(z);
            if(wall){
                s.column(outer,z,y+1,h+2,base);
                if(floorMod(z-back,5)==2)s.column(outer,z,y+3,h,LIGHT_BLUE_STAINED_GLASS);
            }
            if((z-back)%5==0||z==front){
                post(inner,z,h);post(outer,z,h+2);
                s.box(inner,h-1,z,outer,h-1,z,s.aligned(wood,true));
                if(z+2<front)hang(inner,z+2,h,2);
            }
        }
        for(int j=4;j<=13;j++){
            int y=h+(j-4)/3;
            s.box(j*side,y,back-1,j*side,y,front+1,cap);
            if((j-4)%3==2)s.box(j*side,y+1,back-1,j*side,y+1,front+1,s.face(stair,side>0?EAST:WEST));
        }
        s.box(inner,h,back-1,inner,h,front+1,s.aligned(wood,false));
        if(style==Tradition.MAPLE)for(int z:new int[]{back-1,front+1}){
            s.box(4*side,h+1,z,6*side,h+1,z,MANGROVE_PLANKS);
            s.put(4*side,h+2,z,DARK_OAK_SLAB);
        }
    }
    // Open truss hall. Width, depth, lateral position and roof pitch vary
    // with the business under it. The centre aisle is entirely post free.
    void hall(int x,int w,int a,int b,boolean closed){
        int y=8+tier+max(0,rear);
        boolean steep=style==Tradition.FROST||style==Tradition.FIR;
        for(int k:SIDES){
            int u=x+k*w;
            for(int z=a;z<=b;z++){
                if(closed){
                    int h=level(z);
                    s.column(u,z,h+1,y-1,SPRUCE_PLANKS);
                    if((z-a)%5!=0)s.column(u,z,h+3,h+5,YELLOW_STAINED_GLASS);
                }
                if((z-a)%5!=0&&z!=b)continue;
                post(u,z,y+1);
                for(int j=1;j<4;j++)s.column(u-k*j,z,y-4+j,y-3+j,wood);
                if(k==1){
                    s.box(x-w,y,z,x+w,y,z,s.aligned(wood,true));
                    hang(x,z,y,2);
                }
            }
            s.box(u,y+1,a,u,y+1,b,s.aligned(wood,false));
        }
        for(int i=-w-1;i<=w+1;i++){
            int d=w+1-abs(i),top=y+1+(steep?d:d/2);
            Block roof=i==0?wood:cap;
            s.box(x+i,top-1,a-1,x+i,top-1,b+1,s.aligned(wood,false));
            if(i!=0&&(steep||d%2==1))s.box(x+i,top,a-1,x+i,top,b+1,s.face(stair,i<0?EAST:WEST));
            else s.box(x+i,top,a-1,x+i,top,b+1,roof);
            if(abs(i)<=w){
                s.column(x+i,a,y,top-1,i%3==0?wood:SPRUCE_PLANKS);
                if(closed)s.column(x+i,a,level(a)+1,y,abs(i)%4==0?wood:SPRUCE_PLANKS);
            }
        }
        if(steep){
            s.column(x,b+1,y+w+3,y+w+4,wood);
            s.put(x,y+w+4,b+2,wood);s.put(x,y+w+5,b+2,style==Tradition.FROST?BONE_BLOCK:LANTERN);
        }
    }
    // Three-sided masonry collar and full stone bed. No exposed flowing
    // water at terrace changes. Call only on a level fore or rear platform.
    void basin(int x,int z,int a,int b){
        int y=level(z);
        for(int u=x-a;u<=x+a;u++)for(int v=z-b;v<=z+b;v++){
            if(!s.owns(u,v))continue;
            s.floor(u,y-1,v,base);
            boolean rim=abs(u-x)==a||abs(v-z)==b;
            s.put(u,y,v,rim?base:WATER);
            if(rim)s.put(u,y+1,v,style==Tradition.SAND?CUT_SANDSTONE_SLAB:SPRUCE_SLAB);
        }
    }
    void canopy(int x,int z,int a,int b,Block cloth){
        int top=7+tier+max(0,rear);
        for(int i:SIDES)for(int j:SIDES)post(x+i*a,z+j*b,top);
        for(int i=-a;i<=a;i++)for(int j=-b;j<=b;j++){
            int y=top-min(a-abs(i),b-abs(j));
            Block dye=abs((i+j)%3)==0?WHITE_WOOL:cloth;
            s.put(x+i,y,z+j,dye);
            if(abs(i)==a||abs(j)==b)s.put(x+i,y-1,z+j,dye);
            else s.put(x+i,y+1,z+j,dye);
        }
    }
    void counter(int x,int z,int radius,Block wares,Block timber){
        for(int i=-radius;i<=radius;i++){
            int u=x+i,y=level(z);
            s.put(u,y+1,z,abs(i)==radius?wood:timber);
            if(abs(i)<radius)s.put(u,y+2,z,i==0?wares:display(wares,i));
            else if(i>0)s.put(u,y+2,z,LANTERN);
        }
    }
    private Block display(Block b,int i){
        if(b==PUMPKIN)return i<0?MELON:HAY_BLOCK;
        if(b==BARREL)return i<0?PACKED_ICE:WHITE_WOOL;
        if(b==POTTED_FERN)return i<0?POTTED_RED_TULIP:POTTED_AZURE_BLUET;
        if(b==WAXED_COPPER_BLOCK)return i<0?RAW_IRON_BLOCK:COAL_BLOCK;
        if(b==POTTED_CACTUS)return i<0?FLOWER_POT:RED_TERRACOTTA;
        return i<0?fabric:WHITE_WOOL;
    }
    void rack(int x,int z,int radius,Block goods){
        int y=level(z);
        for(int k:SIDES)post(x+radius*k,z,y+5);
        s.box(x-radius,y+5,z,x+radius,y+5,z,s.aligned(wood,true));
        for(int i=1-radius;i<radius;i++)if((i&1)==0){
            s.put(x+i,y+4,z,CHAIN);
            s.column(x+i,z,y+2+s.roll(i,y,z,2),y+3,i==0?goods:fabric);
        }
    }
    void hoist(int x,int z,int dx,int height,Block load){
        int y=level(z),h=y+height;
        post(x,z,h+2);
        s.box(x-Integer.signum(dx),h,z,x+dx,h,z,s.aligned(wood,true));
        for(int i=1;i<abs(dx);i++)s.column(x+Integer.signum(dx)*i,z,h-abs(dx)+i,h-abs(dx)+i+1,wood);
        s.column(x+dx,z,y+3,h-1,CHAIN);
        s.put(x+dx,y+2,z,load);
        s.put(x,h+3,z,LANTERN);
    }
}
