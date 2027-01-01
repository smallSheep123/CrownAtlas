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

/** East-bank transfer off the Qingpu highway and the headland west of
 * the sea lights. Both slips use the same gap and rescue rungs as Spindle.
 * The longer east pier runs in the opposite direction to the older ones. */
final class DeltaLanding {
    private DeltaLanding(){}
    static final int Y=66,FERRY_X=5465,FERRY_Z=10596,FERRY_ROOT=5501,FORK_X=5595,FORK_Z=10398;
    static final int CAPE_X=5588,CAPE_Z=15514,CAPE_ROOT=5568,LOOKOUT=5500;
    // The service berth is west of the town, not at its road-chart centre.
    static final int FERRY_TOWN=116;
    private static final String KEY="crownatlas:delta_landing_v1",TEXT="journey.crownatlas.delta_landing.";
    private static final int[] WALK={
        FORK_X,FORK_Z,5585,10416,5580,10446,5569,10476,5545,10501,5517,10531,
        5509,10552,5506,10574,FERRY_ROOT+2,FERRY_Z
    };
    // Southing and foot level in half blocks. Follow the undulations on
    // the east shoulder instead of cutting a ramp through the hillside.
    private static final int[] STEPS={
        10398,150,10409,149,10412,148,10429,149,10431,148,10446,147,10454,146,
        10471,145,10474,144,10478,143,10480,142,10481,141,10483,140,10492,141,
        10495,140,10501,139,10504,138,10514,139,10517,140,10539,139,10543,138,
        10563,137,10566,136,10572,135,10576,134,10580,133,10582,132,10591,131,
        10596,132
    };
    // West of the cape the footpath climbs six metres to a natural shelf.
    private static final int[] HEADLAND={
        5500,144,5510,143,5511,142,5521,141,5522,140,5532,139,5533,138,
        5545,137,5546,136,5550,135,5551,134,5555,133,5563,132
    };
    private static final int[] POSTS={10403,10466,10529,10586};
    private static final int[] LIGHTS={10422,10445,10487,10508,10547,10567};
    private static final int VIEW=5540;
    static int centre(int z){
        if(z<=FORK_Z)return FORK_X;
        for(int i=2;i<WALK.length;i+=2)if(z<=WALK[i+1]){
            int dx=WALK[i]-WALK[i-2],dz=WALK[i+1]-WALK[i-1];
            return WALK[i-2]+(int)round((z-WALK[i-1])*dx/(double)dz);
        }
        return FERRY_ROOT+2;
    }
    private static int height(int[] levels,int u){
        int i=0;
        while(i+2<levels.length&&u>=levels[i+2])i+=2;
        return levels[i+1];
    }
    static int tread(int x,int z){
        if(z>=FORK_Z&&z<=FERRY_Z&&abs(x-centre(z))<=1)return height(STEPS,z);
        if(x>=LOOKOUT&&x<CAPE_ROOT&&abs(z-CAPE_Z)<=1)return height(HEADLAND,x);
        return 0;
    }
    static boolean deck(int x,int z){
        return SouthLanding.deck(x,z,CAPE_X,CAPE_Z)||
                x>=FERRY_X&&x<=FERRY_ROOT&&abs(z-FERRY_Z)<=(x<=FERRY_X+4?11:2);
    }
    static boolean leaveOpen(int x,int z){
        if(CapeBeacon.clearance(x,z))return true;
        if(z>=FORK_Z-8&&z<=FERRY_Z+18&&x>=FERRY_X-8&&x<=FORK_X+12)
            return abs(x-centre(z))<=11||x<=FERRY_ROOT+8&&abs(z-FERRY_Z)<=18;
        return x>=LOOKOUT-8&&x<=CAPE_X+8&&abs(z-CAPE_Z)<=(x>=CAPE_ROOT-8?18:9);
    }
    // Keep natural night spawns out of sight of both approaches. Protect
    // only the surface near the graded footpaths, not the caves below.
    private static final int APRON=56;
    static boolean patrolled(int x,int y,int z){
        if(CapeBeacon.inside(x,y,z))return true;
        if(y<Y-6||y>82)return false;
        if(z>=FORK_Z-APRON&&z<=FERRY_Z+APRON&&x>=FERRY_X-1&&x<=FORK_X+APRON){
            if(x<=FERRY_ROOT&&abs(z-FERRY_Z)<=APRON&&abs(y-Y)<=6)return true;
            int s=min(FERRY_Z,max(FORK_Z,z)),dx=x-centre(s),dz=z-s;
            return dx*dx+dz*dz<=APRON*APRON&&abs(2*y-height(STEPS,s))<=12;
        }
        if(x<LOOKOUT-APRON||x>CAPE_X+1||abs(z-CAPE_Z)>APRON)return false;
        if(x>=CAPE_ROOT)return abs(y-Y)<=6;
        int s=max(LOOKOUT,x),dx=x-s,dz=z-CAPE_Z;
        return dx*dx+dz*dz<=APRON*APRON&&abs(2*y-height(HEADLAND,s))<=12;
    }
    private static BlockPos sign(boolean cape){
        return cape?new BlockPos(CAPE_ROOT+1,Y+1,CAPE_Z+2):new BlockPos(FERRY_ROOT-1,Y+1,FERRY_Z+2);
    }
    private static BlockPos board(int z){return new BlockPos(centre(z)+3,height(STEPS,z)/2+1,z-1);}
    private static BlockPos lookout(){return new BlockPos(VIEW+1,height(HEADLAND,VIEW)/2+1,CAPE_Z+3);}
    static void paint(Painter p){
        if(p.intersects(FERRY_X-1,FORK_Z,FORK_X+4,FERRY_Z+11))Works.paint(p,false);
        if(p.intersects(LOOKOUT,CAPE_Z-11,CAPE_X+1,CAPE_Z+11))Works.paint(p,true);
        CapeBeacon.paint(p);
    }
    private static final class Works {
        static void paint(Painter p,boolean cape){
            for(int z=p.z0;z<p.z0+16;z++)for(int x=p.x0;x<p.x0+16;x++){
                int h=tread(x,z);
                if(h==0)continue;
                int y=h/2;
                boolean mid=cape?z==CAPE_Z:x==centre(z);
                p.box(x,y-3,z,x,y-2,z,cape?SANDSTONE:DIRT);
                p.set(x,y-1,z,cape?(mid?CUT_SANDSTONE:SMOOTH_SANDSTONE):(mid?PACKED_MUD:COARSE_DIRT));
                p.box(x,y,z,x,y+4,z,AIR);
                if((h&1)!=0)p.set(x,y,z,cape?SMOOTH_SANDSTONE_SLAB:MUD_BRICK_SLAB);
            }
            if(cape){
                var a=lookout();
                lamp(p,VIEW,a.getY()-1,CAPE_Z+3);
                put(p,a,Direction.EAST,"lookout","往海岬高地远眺");
                put(p,a.west(2),Direction.WEST,"cape","海岬客埠");
                if(!p.intersects(CAPE_ROOT,CAPE_Z-11,CAPE_X+1,CAPE_Z+11))return;
                SouthLanding.Works.pier(p,CAPE_X,CAPE_Z,LIME_WOOL,WHITE_WOOL);
                CapeKit.paint(p);
                put(p,sign(true),Direction.WEST,"cape","海岬客埠","ferry","西渡客埠");
                return;
            }
            for(int z:LIGHTS)lamp(p,centre(z)-3,height(STEPS,z)/2,z);
            for(int z:POSTS){
                var a=board(z);
                lamp(p,a.getX(),a.getY()-1,z);
                put(p,a,Direction.NORTH,"slope","下坡往西渡埠","ferry","西渡客埠");
                put(p,a.south(2),Direction.SOUTH,"road","青蒲至西渡大路");
            }
            if(!p.intersects(FERRY_X-1,FERRY_Z-11,FERRY_ROOT,FERRY_Z+11))return;
            eastPier(p);
            put(p,sign(false),Direction.EAST,"ferry","西渡客埠","spindle","乘船往纺锤城","sea","乘船往外海海岬");
        }
        private static void eastPier(Painter p){
            for(int x=p.x0;x<p.x0+16;x++)for(int z=p.z0;z<p.z0+16;z++){
                if(!deck(x,z))continue;
                int dx=x-FERRY_X,d=abs(z-FERRY_Z);
                boolean ladder=dx==0&&d==9;
                boolean brace=dx>4&&(dx%6==0&&dx<36||dx==34);
                if(brace&&d==2||ladder||dx==4&&d==10||d==3&&(dx==0||dx==4))
                    p.box(x,min(Y-2,p.cell(x,z).bed()),z,x,Y-2,z,SPRUCE_LOG);
                else if(brace||dx==0||dx==4)
                    p.set(x,Y-2,z,SPRUCE_LOG.defaultBlockState().setValue(AXIS,Direction.Axis.Z));
                else if(d==2&&dx>4)
                    p.set(x,Y-2,z,STRIPPED_DARK_OAK_LOG.defaultBlockState().setValue(AXIS,Direction.Axis.X));
                p.set(x,Y-1,z,ladder?SPRUCE_LOG:dx==0||d==2?OAK_PLANKS:SPRUCE_PLANKS);
                p.box(x,Y,z,x,Y+4,z,AIR);
            }
            for(int side:new int[]{-1,1}){
                int edge=FERRY_Z+side*2;
                for(int d:new int[]{6,18,30,34})SouthLanding.Works.cap(p,FERRY_X+d,Y,edge);
                for(int d:new int[]{12,24}){
                    p.set(FERRY_X+d,Y,edge,STRIPPED_DARK_OAK_LOG);
                    p.set(FERRY_X+d,Y+1,edge,DARK_OAK_SLAB);
                }
                SouthLanding.Works.cap(p,FERRY_X+4,Y,FERRY_Z+10*side);
                int z=FERRY_Z+9*side;
                p.box(FERRY_X-1,Y-2,z,FERRY_X-1,Y-1,z,LADDER.defaultBlockState().setValue(HORIZONTAL_FACING,Direction.WEST));
            }
            int x=FERRY_X+4;
            for(int z=FERRY_Z-8;z<=FERRY_Z-4;z++){
                p.box(x-1,Y+3,z,x,Y+3,z,(z&1)==0?WHITE_WOOL:ORANGE_WOOL);
                if(z==FERRY_Z-8||z==FERRY_Z-4)p.box(x,Y,z,x,Y+2,z,STRIPPED_SPRUCE_LOG);
                else p.set(x,Y,z,z==FERRY_Z-6?YELLOW_WOOL:STRIPPED_OAK_LOG);
            }
            p.box(x,Y,FERRY_Z+5,x,Y,FERRY_Z+8,SPRUCE_STAIRS.defaultBlockState().setValue(HORIZONTAL_FACING,Direction.EAST));
        }
        private static void lamp(Painter p,int x,int y,int z){
            p.box(x,y-3,z,x,y-1,z,SANDSTONE);
            SouthLanding.Works.cap(p,x,y,z);
        }
        private static void put(Painter p,BlockPos a,Direction face,String... text){
            if(!p.intersects(a.getX(),a.getZ(),a.getX(),a.getZ()))return;
            Component[] lines={Component.empty(),Component.empty(),Component.empty()};
            for(int i=0;i<text.length;i+=2)lines[i/2]=Component.translatableWithFallback(TEXT+text[i],text[i+1]);
            var panel=RoadBoard.panel(lines[0],lines[1],lines[2]);
            var data=panel.getCompound("ForgeData");
            data.putLong(KEY,a.asLong());panel.put("ForgeData",data);
            p.roadSign(a.getX(),a.getY(),a.getZ(),SPRUCE_WALL_SIGN.defaultBlockState().setValue(HORIZONTAL_FACING,face),panel);
        }
    }

    // Map the common twenty-block quay survey into the local bank frame.
    // The extra sixteen metres of the eastern walkway also have to exist.
    static boolean inspect(boolean cape,Survey s){
        int edge=cape?CAPE_X:FERRY_X,z0=cape?CAPE_Z:FERRY_Z;
        if(!SouthLanding.inspect((x,y,z)->s.read(edge+(cape?1:-1)*(x-SouthLanding.X),y,z0+z-SouthLanding.Z)))return false;
        if(!cape)for(int x=FERRY_X+21;x<=FERRY_ROOT;x++)for(int z=FERRY_Z-1;z<=FERRY_Z+1;z++){
            if(s.read(x,Y-1,z)!=Tile.DECK)return false;
            for(int y=Y;y<Y+4;y++)if(s.read(x,y,z)!=Tile.AIR)return false;
        }
        return true;
    }
    private static final class Loaded implements Survey {
        private final ServerLevel level;
        private final Direction face;
        private final BlockPos.MutableBlockPos pos=new BlockPos.MutableBlockPos();
        private LevelChunk chunk;
        Loaded(ServerLevel level,boolean cape){this.level=level;face=cape?Direction.EAST:Direction.WEST;}
        @Override public Tile read(int x,int y,int z){
            int cx=x>>4,cz=z>>4;
            if(chunk==null||chunk.getPos().x!=cx||chunk.getPos().z!=cz)
                chunk=level.getChunkSource().getChunkNow(cx,cz);
            if(chunk==null)return Tile.OTHER;
            var b=chunk.getBlockState(pos.set(x,y,z));
            if(b.isAir())return Tile.AIR;
            if(b.is(SPRUCE_PLANKS)||b.is(OAK_PLANKS))return Tile.DECK;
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
    static boolean ready(ServerLevel level,boolean cape){
        return sealed(level,sign(cape))&&inspect(cape,new Loaded(level,cape));
    }
    static boolean visible(Level level,boolean cape){
        var a=sign(cape);
        var b=new BlockPos(cape?CAPE_X:FERRY_X,Y-1,cape?CAPE_Z:FERRY_Z);
        var c=b.offset(cape?-4:4,4,-7);
        var notice=level.getChunkSource().getChunkNow(a.getX()>>4,a.getZ()>>4);
        var lip=level.getChunkSource().getChunkNow(b.getX()>>4,b.getZ()>>4);
        var rack=level.getChunkSource().getChunkNow(c.getX()>>4,c.getZ()>>4);
        return notice!=null&&lip!=null&&rack!=null&&notice.getBlockState(a).is(SPRUCE_WALL_SIGN)&&
                lip.getBlockState(b).is(OAK_PLANKS)&&rack.getBlockState(c).is(cape?LIME_WOOL:ORANGE_WOOL);
    }
    private static BlockState original(LevelChunk chunk,BlockPos pos,List<BlockSnapshot> before){
        for(var change:before)if(pos.equals(change.getPos()))return change.getReplacedBlock();
        return chunk.getBlockState(pos);
    }
    // Require a local wax seal AND the original material at the affected
    // column. A house built here before either slip existed stays editable.
    static boolean protects(ServerLevel level,BlockPos a,List<BlockSnapshot> before){
        int x=a.getX(),z=a.getZ(),y=a.getY();
        if(CapeBeacon.inside(x,y,z))return CapeBeacon.protectedSite(level);
        boolean cape=abs(z-CAPE_Z)<=13&&x>=LOOKOUT&&x<=CAPE_X+1;
        if(!cape&&(x<FERRY_X-1||x>FORK_X+4||z<FORK_Z||z>FERRY_Z+13)||y<58||y>80)return false;
        int edge=cape?CAPE_X:FERRY_X,d=abs(z-(cape?CAPE_Z:FERRY_Z)),outside=edge+(cape?1:-1);
        boolean pier=deck(x,z)||x==outside&&d<=13;
        int h=tread(x,z),nearest=POSTS[0];
        for(int s:POSTS)if(abs(z-s)<abs(z-nearest))nearest=s;
        boolean notice=cape?abs(x-VIEW)==1&&z==CAPE_Z+3:x==centre(nearest)+3&&abs(z-nearest)==1;
        boolean post=cape?x==VIEW&&z==CAPE_Z+3:x==centre(nearest)+3&&z==nearest;
        if(!cape)for(int s:LIGHTS)if(z==s&&x==centre(s)-3)post=true;
        if(!pier&&!post&&!notice&&h==0)return false;
        if(!sealed(level,pier?sign(cape):cape?lookout():board(nearest)))return false;
        var chunk=level.getChunkSource().getChunkNow(x>>4,z>>4);
        if(chunk==null)return false;
        var state=original(chunk,a,before);
        if(h!=0){
            int foot=h/2;
            if(y<foot-1||y>foot+1+(h&1))return false;
            var base=original(chunk,a.atY(foot-1),before);
            if(!base.is(cape?(z==CAPE_Z?CUT_SANDSTONE:SMOOTH_SANDSTONE):(x==centre(z)?PACKED_MUD:COARSE_DIRT)))return false;
            if(y==foot-1)return true;
            return y==foot&&(h&1)!=0?state.is(cape?SMOOTH_SANDSTONE_SLAB:MUD_BRICK_SLAB):state.isAir();
        }
        int top=(cape?height(HEADLAND,VIEW):height(STEPS,nearest))/2;
        if(notice)return y==top+1&&state.is(SPRUCE_WALL_SIGN);
        if(post)return switch(y-(cape?top:height(STEPS,z)/2)){
            case -1 -> state.is(SANDSTONE);
            case 0,1 -> state.is(STRIPPED_SPRUCE_LOG);
            case 2 -> state.is(WAXED_WEATHERED_CUT_COPPER);
            case 3 -> state.is(LANTERN);
            default -> false;
        };
        if(x==outside){
            if(y<Y-4||y>=Y+4)return false;
            if(y<Y-2)return state.is(WATER);
            return d==9&&y<Y?state.is(LADDER):state.isAir();
        }
        if(!original(chunk,a.atY(Y-1),before).is(x==edge&&d==9?SPRUCE_LOG:x==edge||d==2?OAK_PLANKS:SPRUCE_PLANKS))return false;
        if(y<Y-2)return state.is(SPRUCE_LOG);
        if(y>Y+3)return false;
        if(cape&&CapeKit.part(a,state))return true;
        return state.isAir()||state.is(SPRUCE_PLANKS)||state.is(OAK_PLANKS)||state.is(SPRUCE_LOG)||
                state.is(STRIPPED_SPRUCE_LOG)||state.is(STRIPPED_DARK_OAK_LOG)||state.is(STRIPPED_OAK_LOG)||
                state.is(SPRUCE_STAIRS)||state.is(DARK_OAK_SLAB)||state.is(SPRUCE_WALL_SIGN)||state.is(LANTERN)||
                state.is(WAXED_WEATHERED_CUT_COPPER)||state.is(WHITE_WOOL)||state.is(cape?LIME_WOOL:ORANGE_WOOL)||
                !cape&&state.is(YELLOW_WOOL);
    }
}
