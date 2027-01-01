package cn.crownatlas;

import cn.crownatlas.SouthLanding.Survey;
import cn.crownatlas.SouthLanding.Tile;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraftforge.common.util.BlockSnapshot;
import static java.lang.Math.*;
import static net.minecraft.world.level.block.Blocks.*;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.*;

/** Extensions of the unoccupied arm of the two T-heads. The White Sail
 * ship lies inside the loading pier. At South Bay it must berth outside,
 * beyond the packet's turning circle and the breakwater. */
final class LakeSpanLanding {
    private LakeSpanLanding(){}
    static final int Y=66,WHITE_X=2384,WHITE_Z=12,BAY_X=6612,BAY_Z=2262;
    private static final String KEY="crownatlas:span_landing_v1",TEXT="journey.crownatlas.span_landing.";
    private static final Slip WHITE=new Slip(false),BAY=new Slip(true);
    static Slip slip(boolean bay){return bay?BAY:WHITE;}

    // i is measured inward across the boards, d along the bow. The last
    // existing plank is v=203 at both ports. Never replace old quay blocks.
    record Slip(boolean bay){
        int x(int i,int d){return bay?BAY_X-i:WHITE_X+d;}
        int z(int i,int d){return bay?BAY_Z-d:WHITE_Z-i;}
        int i(int x,int z){return bay?BAY_X-x:WHITE_Z-z;}
        int d(int x,int z){return bay?BAY_Z-z:x-WHITE_X;}
        int first(){return bay?-51:-10;}
        boolean deck(int i,int d){return i>=0&&i<=4&&d>=first()&&d<=10;}
        boolean rung(int i,int d){return i== -1&&abs(d)==9;}
        boolean post(int i,int d){return i==0&&abs(d)==9;}
        boolean lamp(int i,int d){
            return i==4&&(d==10||d== -4||d== -10||bay&&d== -47)||
                    bay&&(i==0||i==4)&&(d== -18||d== -30||d== -42);
        }
        Direction out(){return bay?Direction.NORTH:Direction.EAST;}
        Direction water(){return bay?Direction.EAST:Direction.SOUTH;}
        BlockPos sign(int d,boolean back){
            int k=d+(back?1:-1);
            return new BlockPos(x(4,k),Y+1,z(4,k));
        }
    }
    static boolean patrolled(int x,int y,int z){
        if(y<Y-6||y>Y+6)return false;
        // The old merchant and cutter are made of real blocks. Their unlit
        // decks have a clear shot at both gangways, even across the water.
        // Keep the same 33-column open channel as HarbourPlan beyond the T.
        if(x>=2316&&x<=2403&&z>=-12&&z<=88)
            return x<=2348||abs(z-38)>16;
        if(x>=6530&&x<=6630&&z>=2244&&z<=2371)
            return z>=2339||x>=6597||x<=6563&&z>=2292;
        return false;
    }
    static void paint(Painter p){
        if(p.intersects(WHITE_X-10,WHITE_Z-4,WHITE_X+10,WHITE_Z+1))Works.pier(p,WHITE);
        if(p.intersects(BAY_X-4,BAY_Z-10,BAY_X+1,BAY_Z+51))Works.pier(p,BAY);
    }
    private static final class Works {
        private static void pier(Painter p,Slip a){
            for(int x=p.x0;x<p.x0+16;x++)for(int z=p.z0;z<p.z0+16;z++){
                int i=a.i(x,z),d=a.d(x,z);
                if(a.rung(i,d)){
                    p.box(x,Y-2,z,x,Y-1,z,LADDER.defaultBlockState().setValue(HORIZONTAL_FACING,a.water()));
                    continue;
                }
                if(!a.deck(i,d))continue;
                boolean post=a.post(i,d),lamp=a.lamp(i,d);
                if(post||lamp||(i==0||i==4)&&(d%6==0||d==10))
                    p.box(x,min(Y-2,p.cell(x,z).bed()),z,x,Y-2,z,SPRUCE_LOG);
                else if(d%6==0||d==10||d==a.first())
                    p.set(x,Y-2,z,STRIPPED_DARK_OAK_LOG.defaultBlockState().setValue(AXIS,a.water().getAxis()));
                else if(i==0||i==4)
                    p.set(x,Y-2,z,SPRUCE_LOG.defaultBlockState().setValue(AXIS,a.out().getAxis()));
                p.set(x,Y-1,z,post?SPRUCE_LOG:i==0||i==2?OAK_PLANKS:SPRUCE_PLANKS);
                if(lamp)SouthLanding.Works.cap(p,x,Y,z);
                // Narrow striped shelter on the back rail. The middle three
                // planks remain passable, including beside the rescue rungs.
                if(i>=3&&d>=3&&d<=7){
                    p.set(x,Y+3,z,d%2==0?(a.bay?CYAN_WOOL:LIGHT_BLUE_WOOL):WHITE_WOOL);
                    if(i==4){
                        if(d==3||d==7)p.box(x,Y,z,x,Y+2,z,STRIPPED_SPRUCE_LOG);
                        else p.set(x,Y,z,SPRUCE_STAIRS.defaultBlockState().setValue(HORIZONTAL_FACING,a.water().getOpposite()));
                    }
                }
            }
            boards(p,a,-4);
            if(a.bay)boards(p,a,-47);
        }
        private static void boards(Painter p,Slip a,int d){
            put(p,a.sign(d,false),a.out().getOpposite(),a.bay?"bay":"white",a.bay?"航往白帆港":"航往南汐湾");
            put(p,a.sign(d,true),a.out(),a.bay?"packet":"home",a.bay?"换乘平潮号":"白帆港内");
        }
        private static void put(Painter p,BlockPos pos,Direction face,String key,String fallback){
            int x=pos.getX(),z=pos.getZ();
            if(!p.intersects(x,z,x,z))return;
            var panel=RoadBoard.panel(Component.empty(),Component.translatableWithFallback(TEXT+key,fallback),Component.empty());
            var data=panel.getCompound("ForgeData");
            data.putLong(KEY,pos.asLong());panel.put("ForgeData",data);
            p.roadSign(x,pos.getY(),z,SPRUCE_WALL_SIGN.defaultBlockState().setValue(HORIZONTAL_FACING,face),panel);
        }
    }

    // Inspect the three walking files all the way to the existing T-head
    // arm. An isolated new end beside a missing old chunk is not a berth.
    static boolean inspect(boolean bay,Survey s){
        var a=slip(bay);
        for(int d=a.first()-1;d<=10;d++)for(int i=abs(d)<=10?0:1;i<=3;i++){
            int x=a.x(i,d),z=a.z(i,d);
            if(s.read(x,Y-1,z)!=(a.post(i,d)?Tile.POST:Tile.DECK))return false;
            for(int y=Y;y<Y+3;y++)if(s.read(x,y,z)!=Tile.AIR)return false;
        }
        for(int d=-13;d<=13;d++){
            int x=a.x(-1,d),z=a.z(-1,d);
            for(int y=Y-4;y<Y+3;y++){
                var expected=y<Y-2?Tile.WATER:y<Y&&a.rung(-1,d)?Tile.RUNG:Tile.AIR;
                if(s.read(x,y,z)!=expected)return false;
            }
        }
        return true;
    }
    private static final class Loaded implements Survey {
        private final ServerLevel level;
        private final Direction face;
        private final BlockPos.MutableBlockPos pos=new BlockPos.MutableBlockPos();
        private LevelChunk chunk;
        Loaded(ServerLevel level,Slip a){this.level=level;face=a.water();}
        @Override public Tile read(int x,int y,int z){
            int cx=x>>4,cz=z>>4;
            if(chunk==null||chunk.getPos().x!=cx||chunk.getPos().z!=cz)
                chunk=level.getChunkSource().getChunkNow(cx,cz);
            if(chunk==null)return Tile.OTHER;
            var b=chunk.getBlockState(pos.set(x,y,z));
            if(b.isAir())return Tile.AIR;
            if(b.is(OAK_PLANKS)||b.is(SPRUCE_PLANKS))return Tile.DECK;
            if(b.is(SPRUCE_LOG))return Tile.POST;
            if(b.is(LADDER)&&b.getValue(HORIZONTAL_FACING)==face&&!b.getValue(WATERLOGGED))return Tile.RUNG;
            if(b.is(WATER)&&b.getFluidState().isSource())return Tile.WATER;
            return Tile.OTHER;
        }
    }
    private static boolean sealed(ServerLevel level,BlockPos a){
        var chunk=level.getChunkSource().getChunkNow(a.getX()>>4,a.getZ()>>4);
        return chunk!=null&&chunk.getBlockEntity(a,LevelChunk.EntityCreationType.CHECK) instanceof SignBlockEntity s&&
                s.isWaxed()&&s.saveWithoutMetadata().getCompound("ForgeData").getLong(KEY)==a.asLong();
    }
    static boolean ready(ServerLevel level,boolean bay){
        var a=slip(bay);
        return sealed(level,a.sign(-4,false))&&sealed(level,a.sign(-4,true))&&
                (!bay||sealed(level,a.sign(-47,false))&&sealed(level,a.sign(-47,true)))&&
                inspect(bay,new Loaded(level,a));
    }
    // A local map may hint at a loaded landing. Permission to sail always
    // comes from the server and includes the full walkway and seal checks.
    static boolean visible(Level level,boolean bay){
        var a=slip(bay);
        var mark=a.sign(-4,false);
        var board=level.getChunkSource().getChunkNow(mark.getX()>>4,mark.getZ()>>4);
        var lip=new BlockPos(a.x(0,0),Y-1,a.z(0,0));
        var edge=level.getChunkSource().getChunkNow(lip.getX()>>4,lip.getZ()>>4);
        return board!=null&&edge!=null&&board.getBlockState(mark).is(SPRUCE_WALL_SIGN)&&edge.getBlockState(lip).is(OAK_PLANKS);
    }

    private static BlockState original(LevelChunk chunk,BlockPos pos,List<BlockSnapshot> before){
        for(var change:before)if(pos.equals(change.getPos()))return change.getReplacedBlock();
        return chunk.getBlockState(pos);
    }
    static boolean protects(ServerLevel level,BlockPos pos,List<BlockSnapshot> before){
        int x=pos.getX(),y=pos.getY(),z=pos.getZ();
        if(y<Y-4||y>Y+3)return false;
        var a=x<4000?WHITE:BAY;
        int i=a.i(x,z),d=a.d(x,z);
        if(!a.deck(i,d)&&!(i== -1&&abs(d)<=13))return false;
        // An unmodified legacy port (or a player-made replacement) has
        // neither a wax seal nor our set of colour-coded decking planks.
        if(!sealed(level,a.sign(a.bay&&d< -25?-47:-4,false)))return false;
        var chunk=level.getChunkSource().getChunkNow(x>>4,z>>4);
        if(chunk==null)return false;
        var state=original(chunk,pos,before);
        if(i== -1){
            if(y<Y-2)return state.is(WATER);
            return y<Y&&a.rung(i,d)?state.is(LADDER):state.isAir();
        }
        if(!original(chunk,pos.atY(Y-1),before).is(a.post(i,d)?SPRUCE_LOG:i==0||i==2?OAK_PLANKS:SPRUCE_PLANKS))
            return false;
        if(y<Y-1)return state.is(SPRUCE_LOG)||state.is(STRIPPED_DARK_OAK_LOG);
        if(y==Y-1)return true;
        if(state.isAir())return y<Y+3;
        if(a.lamp(i,d))return switch(y-Y){
            case 0,1->state.is(STRIPPED_SPRUCE_LOG);
            case 2->state.is(WAXED_WEATHERED_CUT_COPPER);
            case 3->state.is(LANTERN);
            default->false;
        };
        if(i==4&&y==Y+1&&(abs(d+4)==1||a.bay&&abs(d+47)==1))return state.is(SPRUCE_WALL_SIGN);
        return i>=3&&d>=3&&d<=7&&(y==Y+3?state.is(WHITE_WOOL)||state.is(CYAN_WOOL)||state.is(LIGHT_BLUE_WOOL):
                i==4&&(state.is(STRIPPED_SPRUCE_LOG)||state.is(SPRUCE_STAIRS)));
    }
}
