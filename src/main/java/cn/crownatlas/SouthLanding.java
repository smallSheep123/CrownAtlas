package cn.crownatlas;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.LevelChunk;
import static java.lang.Math.abs;
import static net.minecraft.world.level.block.Blocks.*;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.*;

/** Vineyard's river landing, below the first south arch. A footpath leaves
 * the dry west abutment approach, following the ridge to a flight of shallow
 * steps. Neither the road nor the shipping channel is regraded. */
final class SouthLanding {
    private SouthLanding(){}
    static final int X=5706,Y=66,Z=2754,ROOT=5686,TURN=5570,FORK=2700;
    // Easting, centre on the hillside, walking height in half-blocks.
    private static final int[] WAY={
        5570,2720,170, 5578,2724,170, 5580,2725,168, 5585,2730,168,
        5588,2732,166, 5591,2735,166, 5596,2736,166, 5599,2737,168,
        5614,2739,168, 5616,2739,166, 5626,2744,166, 5630,2746,164,
        5634,2748,164, 5638,2750,162, 5643,2753,160, 5645,2754,159,
        5650,2754,154, 5654,2754,152, 5660,2754,148, 5666,2754,142,
        5668,2754,142, 5672,2754,138, 5676,2754,137, 5684,2754,132
    };
    private static int sample(int x,int field){
        if(x<=TURN)return WAY[field];
        for(int i=3;i<WAY.length;i+=3){
            if(x>WAY[i])continue;
            int v=WAY[i-3+field];
            return v+(int)Math.round((WAY[i+field]-v)*(x-WAY[i-3])/(double)(WAY[i]-WAY[i-3]));
        }
        return WAY[WAY.length-3+field];
    }
    static int centre(int x){return sample(x,1);}
    static int tread(int x,int z){
        if(x<TURN-1||x>=ROOT||z<FORK)return 0;
        if(x<=TURN+1&&z<=WAY[1]+1){
            // The first cell on the west edge still belongs to the highway.
            return x<TURN&&z==FORK?0:WAY[2];
        }
        if(x<TURN||abs(z-centre(x))>(x<5645||x>=5683?2:1))return 0;
        return sample(x,2);
    }
    static boolean deck(int x,int z){
        return deck(x,z,X,Z);
    }
    static boolean deck(int x,int z,int east,int mid){
        return x>=east-20&&x<=east&&abs(z-mid)<=(x>=east-4?11:2);
    }
    static boolean leaveOpen(int x,int z){
        if(x<TURN-9||x>X+6||z<FORK-6||z>Z+17)return false;
        if(x<=TURN+9&&z<=WAY[1]+8)return true;
        return abs(z-centre(x))<=(x>=X-10?17:9);
    }
    static void paint(Painter p){
        if(p.intersects(TURN-3,FORK,X+1,Z+11))Works.paint(p);
    }

    // Keep Minecraft block states and notice text out of the chart survey.
    static final class Works {
        static void paint(Painter p){
            for(int x=p.x0;x<p.x0+16;x++)for(int z=p.z0;z<p.z0+16;z++){
                int h=tread(x,z);
                if(h!=0)path(p,x,z,h);
            }
            // Copper caps mark the same line from the road to the landing.
            lamp(p,5573,85,2702);
            notice(p,5573,86,2701,Direction.NORTH,"slope","南下坡道","vineyard","往葡萄谷渡口");
            lamp(p,5567,85,2720);
            for(int x:LIGHTS){
                int z=centre(x)+(x==5612||x==5650||x==5683?-3:3);
                if(p.intersects(x,z,x,z))lamp(p,x,p.ground(x,z)+1,z);
            }
            if(!p.intersects(ROOT,Z-11,X+1,Z+11))return;
            pier(p,X,Z,CYAN_WOOL,HAY_BLOCK);
            notice(p,5687,Y+1,Z+2,Direction.WEST,"pier","客船码头","bay","渡往南汐湾");
        }
        // Two east-facing slips share the same boarding edge, step and
        // water ladders. The path, signs and cargo belong to each town.
        static void pier(Painter p,int east,int mid,net.minecraft.world.level.block.Block stripe,
                         net.minecraft.world.level.block.Block cargo){
            for(int x=p.x0;x<p.x0+16;x++)for(int z=p.z0;z<p.z0+16;z++)
                if(deck(x,z,east,mid))timber(p,x,z,east,mid);
            for(int side:new int[]{-1,1}){
                int edge=mid+2*side;
                cap(p,east-18,Y,edge);
                cap(p,east-6,Y,edge);
                p.set(east-12,Y,edge,STRIPPED_DARK_OAK_LOG);
                p.set(east-12,Y+1,edge,DARK_OAK_SLAB);
                cap(p,east-4,Y,mid+10*side);
                int z=mid+9*side;
                p.box(east+1,Y-2,z,east+1,Y-1,z,LADDER.defaultBlockState().setValue(HORIZONTAL_FACING,Direction.EAST));
            }
            // Covered freight rack to the north, a bench facing the river to
            // the south. Keep the two outer aisles open to both rescue ladders.
            for(int z=mid-8;z<=mid-4;z++){
                p.box(east-4,Y+3,z,east-3,Y+3,z,(z&1)==0?WHITE_WOOL:stripe);
                if(z==mid-8||z==mid-4)p.box(east-4,Y,z,east-4,Y+2,z,STRIPPED_SPRUCE_LOG);
                else p.set(east-4,Y,z,z==mid-6?cargo:STRIPPED_OAK_LOG);
            }
            p.box(east-4,Y,mid+5,east-4,Y,mid+8,SPRUCE_STAIRS.defaultBlockState().setValue(HORIZONTAL_FACING,Direction.WEST));
        }
        private static final int[] LIGHTS={5588,5612,5632,5650,5664,5683};
        private static void path(Painter p,int x,int z,int h){
            int y=h/2;
            int d=x<=TURN+1&&z<=WAY[1]?abs(x-TURN):abs(z-centre(x));
            boolean stairs=x>=5645;
            var top=stairs?(d==0?STONE_BRICKS:ANDESITE):
                    d>=2?ROOTED_DIRT:d==1?COARSE_DIRT:PACKED_MUD;
            p.box(x,y-3,z,x,y-2,z,stairs?COBBLESTONE:DIRT);
            p.set(x,y-1,z,top);
            p.box(x,y,z,x,y+4,z,AIR);
            if((h&1)!=0)p.set(x,y,z,stairs?STONE_BRICK_SLAB:MUD_BRICK_SLAB);
        }
        private static void timber(Painter p,int x,int z,int east,int mid){
            int d=abs(z-mid);
            boolean ladder=x==east&&d==9;
            boolean brace=x==east-18||x==east-12||x==east-6;
            if(brace&&d==2||ladder||x==east-4&&d==10||d==3&&(x==east||x==east-4))
                p.box(x,Math.min(Y-2,p.cell(x,z).bed()),z,x,Y-2,z,SPRUCE_LOG);
            else if(brace||x==east||x==east-4)
                p.set(x,Y-2,z,SPRUCE_LOG.defaultBlockState().setValue(AXIS,Direction.Axis.Z));
            else if(d==2&&x<east-4)
                p.set(x,Y-2,z,STRIPPED_DARK_OAK_LOG.defaultBlockState().setValue(AXIS,Direction.Axis.X));
            p.set(x,Y-1,z,ladder?SPRUCE_LOG:x==east||d==2?OAK_PLANKS:SPRUCE_PLANKS);
            p.box(x,Y,z,x,Y+4,z,AIR);
        }
        private static void lamp(Painter p,int x,int y,int z){
            if(x<ROOT)p.set(x,y-1,z,COBBLESTONE);
            cap(p,x,y,z);
        }
        static void cap(Painter p,int x,int y,int z){
            p.box(x,y,z,x,y+1,z,STRIPPED_SPRUCE_LOG);
            p.set(x,y+2,z,WAXED_WEATHERED_CUT_COPPER);
            p.set(x,y+3,z,LANTERN);
        }
        private static Component line(String key,String fallback){
            return Component.translatableWithFallback("journey.crownatlas.south_landing."+key,fallback);
        }
        private static void notice(Painter p,int x,int y,int z,Direction side,String a,String first,String b,String second){
            if(!p.intersects(x,z,x,z))return;
            var state=SPRUCE_WALL_SIGN.defaultBlockState().setValue(HORIZONTAL_FACING,side);
            p.roadSign(x,y,z,state,RoadBoard.panel(line(a,first),line(b,second),Component.empty()));
        }
    }

    // Inspect the built pier, including the swimmer's route round both
    // tapered ends. Never generate a missing chunk or patch an old pier.
    enum Tile { DECK, POST, RUNG, WATER, AIR, OTHER }
    interface Survey { Tile read(int x,int y,int z); }
    static boolean ready(ServerLevel level){return inspect(new Loaded(level));}
    static boolean ready(ServerLevel level,int east,int mid){
        var actual=new Loaded(level);
        return inspect((x,y,z)->actual.read(x-X+east,y,z-Z+mid));
    }
    static boolean inspect(Survey s){
        for(int x=ROOT;x<=X;x++){
            int width=x>=X-1?9:1;
            for(int z=Z-width;z<=Z+width;z++){
                boolean post=x==X&&abs(z-Z)==9;
                if(s.read(x,Y-1,z)!=(post?Tile.POST:Tile.DECK))return false;
                for(int y=Y;y<Y+4;y++)if(s.read(x,y,z)!=Tile.AIR)return false;
                if(post)for(int y=Y-3;y<=Y-2;y++)if(s.read(x,y,z)!=Tile.POST)return false;
            }
        }
        for(int z=Z-13;z<=Z+13;z++){
            for(int y=Y-4;y<Y-2;y++)if(s.read(X+1,y,z)!=Tile.WATER)return false;
            for(int y=Y-2;y<Y+4;y++){
                boolean rung=abs(z-Z)==9&&y<Y;
                if(s.read(X+1,y,z)!=(rung?Tile.RUNG:Tile.AIR))return false;
            }
        }
        return true;
    }
    private static final class Loaded implements Survey {
        private final ServerLevel level;
        private final BlockPos.MutableBlockPos pos=new BlockPos.MutableBlockPos();
        private LevelChunk chunk;
        Loaded(ServerLevel level){this.level=level;}
        @Override public Tile read(int x,int y,int z){
            int cx=x>>4,cz=z>>4;
            if(chunk==null||chunk.getPos().x!=cx||chunk.getPos().z!=cz)
                chunk=level.getChunkSource().getChunkNow(cx,cz);
            if(chunk==null)return Tile.OTHER;
            var b=chunk.getBlockState(pos.set(x,y,z));
            if(b.isAir())return Tile.AIR;
            if(b.is(SPRUCE_PLANKS)||b.is(OAK_PLANKS))return Tile.DECK;
            if(b.is(SPRUCE_LOG))return Tile.POST;
            if(b.is(LADDER)&&b.getValue(HORIZONTAL_FACING)==Direction.EAST&&!b.getValue(WATERLOGGED))return Tile.RUNG;
            if(b.is(WATER)&&b.getFluidState().isSource())return Tile.WATER;
            return Tile.OTHER;
        }
    }
}
