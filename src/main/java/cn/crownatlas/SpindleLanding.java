package cn.crownatlas;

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
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING;

/** A dry turn off the Spindle City–Wheat City road west of the third
 * bridge. Follow the sandstone shoulder, then turn east onto the jetty.
 * No new highway, town, riverbed cut or ticketed sea port. */
final class SpindleLanding {
    private SpindleLanding(){}
    static final int X=5389,Y=66,Z=8528,ROOT=5369,FORK_X=5338,FORK_Z=8273;
    private static final String KEY="crownatlas:spindle_landing_v1";
    private static final String TEXT="journey.crownatlas.spindle_landing.";
    // (east, south) at the bends and (south, half-block height) at each
    // tread. A three-wide trail stays within one block of the old surface.
    private static final int[] WALK={
        FORK_X,FORK_Z,5345,8294,5347,8317,5343,8346,5350,8373,5353,8408,
        5350,8435,5357,8467,5364,8491,5367,8510,ROOT,Z
    };
    private static final int[] STEPS={
        8273,168,8288,167,8292,166,8296,167,8300,168,8336,167,8340,166,
        8348,165,8353,164,8362,165,8367,166,8370,165,8374,164,8377,163,
        8381,162,8401,161,8405,160,8407,159,8411,158,8416,157,8426,156,
        8435,155,8438,154,8440,153,8443,152,8444,151,8448,150,8454,149,
        8456,148,8458,147,8460,146,8463,145,8467,144,8469,143,8472,142,
        8473,141,8476,140,8477,139,8480,138,8482,137,8484,136,8485,135,
        8488,134,8499,133,8508,132
    };
    static int centre(int z){
        if(z<=FORK_Z)return FORK_X;
        for(int i=2;i<WALK.length;i+=2)if(z<=WALK[i+1]){
            double f=(z-WALK[i-1])/(double)(WALK[i+1]-WALK[i-1]);
            return WALK[i-2]+(int)round((WALK[i]-WALK[i-2])*f);
        }
        return ROOT;
    }
    private static int height(int z){
        int i=0;
        while(i+2<STEPS.length&&z>=STEPS[i+2])i+=2;
        return STEPS[i+1];
    }
    static int tread(int x,int z){
        if(z<FORK_Z||z>Z||abs(x-centre(z))>1||deck(x,z))return 0;
        return height(z);
    }
    static boolean deck(int x,int z){return SouthLanding.deck(x,z,X,Z);}
    static boolean leaveOpen(int x,int z){
        if(z<FORK_Z-8||z>Z+18||x<FORK_X-12||x>X+8)return false;
        return abs(x-centre(z))<=11||x>=ROOT-8&&abs(z-Z)<=18;
    }
    // Surface patrol only. Neither caves below the bank nor the navigation
    // channel east of the ladders become a spawn-free district.
    // At night mobs can acquire walkers from beyond the road itself.
    // Screen natural surface rolls, with the same landward margin as a
    // settled apron. No removal or immunity for mobs already in the world.
    private static final int APRON=56;
    static boolean patrolled(int x,int y,int z){
        if(x<FORK_X-APRON||x>X+1||z<FORK_Z-APRON||z>Z+APRON||y<Y-6||y>91)return false;
        if(x>=ROOT&&abs(z-Z)<=APRON&&abs(y-Y)<=6)return true;
        int s=min(Z,max(FORK_Z,z)),dx=x-centre(s),dz=z-s;
        return dx*dx+dz*dz<=APRON*APRON&&abs(2*y-height(s))<=12;
    }
    static void paint(Painter p){
        if(p.intersects(FORK_X-4,FORK_Z,X+1,Z+11))Works.paint(p);
    }

    // Each waypost points downhill on its north face and up to the town on
    // its south face. A copy of the seal stays local to every stretch.
    private static final int[] POSTS={8276,8353,8441,8513};
    private static final int[] LIGHTS={8297,8321,8377,8401,8421,8465,8489};
    private static BlockPos board(int z){return new BlockPos(centre(z)+3,height(z)/2+1,z-1);}
    private static BlockPos sign(){return new BlockPos(ROOT+1,Y+1,Z+2);}
    private static final class Works {
        static void paint(Painter p){
            for(int z=p.z0;z<p.z0+16;z++)for(int x=p.x0;x<p.x0+16;x++){
                int h=tread(x,z);
                if(h==0)continue;
                int y=h/2;
                boolean stone=z>=8435;
                p.box(x,y-3,z,x,y-2,z,stone?SANDSTONE:DIRT);
                p.set(x,y-1,z,stone?(x==centre(z)?CUT_SANDSTONE:SMOOTH_SANDSTONE):
                        (x==centre(z)?PACKED_MUD:COARSE_DIRT));
                p.box(x,y,z,x,y+4,z,AIR);
                if((h&1)!=0)p.set(x,y,z,stone?SMOOTH_SANDSTONE_SLAB:MUD_BRICK_SLAB);
            }
            for(int z:LIGHTS){
                int x=centre(z)-3;
                if(p.intersects(x,z,x,z))lamp(p,x,z);
            }
            for(int z:POSTS){
                var a=board(z);
                if(!p.intersects(a.getX(),z-1,a.getX(),z+1))continue;
                lamp(p,a.getX(),z);
                put(p,a,Direction.NORTH,"slope","下坡往河岸渡口","pier","纺锤城河岸客埠");
                put(p,a.south(2),Direction.SOUTH,"city","上坡入纺锤城内",null,null);
            }
            if(!p.intersects(ROOT,Z-11,X+1,Z+11))return;
            SouthLanding.Works.pier(p,X,Z,RED_WOOL,WHITE_WOOL);
            put(p,sign(),Direction.WEST,"pier","纺锤城河岸客埠","vineyard","渡船往葡萄谷埠");
        }
        private static void lamp(Painter p,int x,int z){
            int y=height(z)/2;
            p.box(x,y-3,z,x,y-1,z,SANDSTONE);
            SouthLanding.Works.cap(p,x,y,z);
        }
        private static void put(Painter p,BlockPos a,Direction face,String key,String line,String next,String second){
            if(!p.intersects(a.getX(),a.getZ(),a.getX(),a.getZ()))return;
            var panel=RoadBoard.panel(Component.translatableWithFallback(TEXT+key,line),
                    next==null?Component.empty():Component.translatableWithFallback(TEXT+next,second),Component.empty());
            var data=panel.getCompound("ForgeData");
            data.putLong(KEY,a.asLong());panel.put("ForgeData",data);
            p.roadSign(a.getX(),a.getY(),a.getZ(),SPRUCE_WALL_SIGN.defaultBlockState()
                    .setValue(HORIZONTAL_FACING,face),panel);
        }
    }
    private static boolean sealed(ServerLevel level,BlockPos a){
        var chunk=level.getChunkSource().getChunkNow(a.getX()>>4,a.getZ()>>4);
        return chunk!=null&&chunk.getBlockEntity(a,LevelChunk.EntityCreationType.CHECK) instanceof SignBlockEntity s&&
                s.isWaxed()&&s.saveWithoutMetadata().getCompound("ForgeData").getLong(KEY)==a.asLong();
    }
    static boolean ready(ServerLevel level){
        return sealed(level,sign())&&SouthLanding.ready(level,X,Z);
    }
    // The client receives ordinary sign blocks but not Forge's private seal.
    // Do not request a chunk to decide whether to show a nearby landmark.
    static boolean visible(Level level){
        var a=sign();var b=new BlockPos(X,Y-1,Z);var c=b.offset(-4,4,-7);
        var notice=level.getChunkSource().getChunkNow(a.getX()>>4,a.getZ()>>4);
        var lip=level.getChunkSource().getChunkNow(b.getX()>>4,b.getZ()>>4);
        var rack=level.getChunkSource().getChunkNow(c.getX()>>4,c.getZ()>>4);
        return notice!=null&&lip!=null&&rack!=null&&notice.getBlockState(a).is(SPRUCE_WALL_SIGN)&&
                lip.getBlockState(b).is(OAK_PLANKS)&&rack.getBlockState(c).is(RED_WOOL);
    }
    private static BlockState original(LevelChunk chunk,BlockPos pos,List<BlockSnapshot> before){
        for(var change:before)if(pos.equals(change.getPos()))return change.getReplacedBlock();
        return chunk.getBlockState(pos);
    }
    /** Opt-in charter only. Existing saves with a house at this location
     * have no seals. Check pre-placement blocks so an obstruction already
     * on the stair can still be removed. */
    static boolean protects(ServerLevel level,BlockPos a,List<BlockSnapshot> before){
        int x=a.getX(),z=a.getZ(),y=a.getY();
        if(x<FORK_X-4||x>X+1||z<FORK_Z||z>Z+13||y<58||y>90)return false;
        int h=tread(x,z);
        boolean pier=deck(x,z)||x==X+1&&abs(z-Z)<=13;
        int nearest=POSTS[0];
        for(int s:POSTS)if(abs(z-s)<abs(z-nearest))nearest=s;
        boolean notice=x==centre(nearest)+3&&abs(z-nearest)==1;
        boolean post=x==centre(nearest)+3&&z==nearest;
        for(int s:LIGHTS)if(z==s&&x==centre(s)-3)post=true;
        if(!pier&&!post&&!notice&&h==0)return false;
        if(!sealed(level,pier?sign():board(nearest)))return false;
        var chunk=level.getChunkSource().getChunkNow(x>>4,z>>4);
        if(chunk==null)return false;
        var state=original(chunk,a,before);
        if(h!=0){
            int foot=h/2;
            if(y<foot-1||y>foot+1+(h&1))return false;
            // A freshly generated post may border a pre-existing chunk.
            // Require the actual tread here before reserving headroom.
            boolean stone=z>=8435,mid=x==centre(z);
            var base=original(chunk,a.atY(foot-1),before);
            if(!base.is(stone?(mid?CUT_SANDSTONE:SMOOTH_SANDSTONE):(mid?PACKED_MUD:COARSE_DIRT)))return false;
            if(y==foot-1)return true;
            return y==foot&&(h&1)!=0?state.is(stone?SMOOTH_SANDSTONE_SLAB:MUD_BRICK_SLAB):state.isAir();
        }
        if(notice)return y==height(nearest)/2+1&&state.is(SPRUCE_WALL_SIGN);
        if(post)return switch(y-height(z)/2){
            case -1 -> state.is(SANDSTONE);
            case 0,1 -> state.is(STRIPPED_SPRUCE_LOG);
            case 2 -> state.is(WAXED_WEATHERED_CUT_COPPER);
            case 3 -> state.is(LANTERN);
            default -> false;
        };
        int d=abs(z-Z);
        if(x==X+1){
            if(y<Y-4||y>=Y+4)return false;
            if(y<Y-2)return state.is(WATER);
            return d==9&&y<Y?state.is(LADDER):state.isAir();
        }
        if(!original(chunk,a.atY(Y-1),before).is(x==X&&d==9?SPRUCE_LOG:x==X||d==2?OAK_PLANKS:SPRUCE_PLANKS))return false;
        if(y<Y-2)return state.is(SPRUCE_LOG);
        if(y>Y+3)return false;
        return state.isAir()||state.is(SPRUCE_PLANKS)||state.is(OAK_PLANKS)||state.is(SPRUCE_LOG)||
                state.is(STRIPPED_SPRUCE_LOG)||state.is(STRIPPED_DARK_OAK_LOG)||state.is(STRIPPED_OAK_LOG)||
                state.is(SPRUCE_STAIRS)||state.is(DARK_OAK_SLAB)||state.is(SPRUCE_WALL_SIGN)||state.is(LANTERN)||
                state.is(WAXED_WEATHERED_CUT_COPPER)||state.is(RED_WOOL)||state.is(WHITE_WOOL);
    }
}
