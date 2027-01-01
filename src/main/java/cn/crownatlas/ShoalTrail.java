package cn.crownatlas;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraftforge.common.util.BlockSnapshot;
import static java.lang.Math.*;
import static net.minecraft.world.level.block.Blocks.*;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING;

/** From the side of the chart hut to the dry southern end of the cart
 * bridge. The passing bay is cantilevered above, never into, the opening. */
final class ShoalTrail {
    private ShoalTrail(){}
    static final int BASE=-2267,FORK=-2141,DECK=96;
    static final BlockPos SIGNAL=new BlockPos(9348,97,-2212);
    static final BlockPos PANEL=new BlockPos(9349,96,-2212);
    static final BlockPos LOW=new BlockPos(9456,67,-2269);
    static final BlockPos HIGH=new BlockPos(9397,89,-2143);
    private static final String SEAL="crownatlas:shoal_v1";
    static final String TEXT="journey.crownatlas.shoal.";
    // z, x, tread height in halves. Interpolate only once, without
    // consulting neighbouring chunks or the route cache during terrain gen.
    private static final int[] KNOTS={
        -2267,9456,132, -2258,9456,132, -2252,9451,133, -2247,9447,134,
        -2240,9444,138, -2234,9439,140, -2227,9436,140, -2220,9434,142,
        -2213,9431,144, -2207,9427,146, -2201,9422,146, -2197,9419,147,
        -2190,9417,150, -2183,9416,154, -2179,9414,155, -2174,9410,156,
        -2168,9404,158, -2164,9404,160, -2158,9402,165, -2152,9399,171,
        -2150,9398,173, -2147,9397,176, -2143,9395,176, -2142,9394,177,
        -2141,9393,177
    };
    private static final int[] X=new int[FORK-BASE+1],H=new int[X.length];
    static {
        int i=0;
        for(int z=BASE;z<=FORK;z++){
            while(z>KNOTS[i+3])i+=3;
            double f=(z-KNOTS[i])/(double)(KNOTS[i+3]-KNOTS[i]);
            X[z-BASE]=KNOTS[i+1]+(int)round((KNOTS[i+4]-KNOTS[i+1])*f);
            H[z-BASE]=KNOTS[i+2]+(int)round((KNOTS[i+5]-KNOTS[i+2])*f);
        }
    }
    static int centre(int z){return X[z-BASE];}
    static int height(int z){return H[z-BASE];}
    static int tread(int x,int z){
        if(z>=BASE-2&&z<=BASE&&x>=9455&&x<=9461&&!(z==BASE&&x>=9460))return 132;
        if(z<BASE||z>FORK||abs(x-centre(z))>1)return 0;
        // Last two stones already belong to the public road.
        return z==FORK&&x<=9393?0:height(z);
    }
    static boolean leaveOpen(int x,int z){
        return z>=BASE-10&&z<=FORK+10&&x>=9380&&x<=9467&&
                abs(x-centre(max(BASE,min(FORK,z))))<=10;
    }
    static boolean patrolled(int x,int y,int z){
        if(x<9337||x>9512||z<BASE-56||z>FORK+56||y<59||y>95)return false;
        int t=max(BASE,min(FORK,z)),dx=x-centre(t),dz=z-t;
        return dx*dx+dz*dz<=56*56&&abs(2*y-height(t))<=12;
    }
    private static boolean boardwalk(int z){return z<=-2260;}
    private static Block base(int x,int z){
        if(boardwalk(z))return x==9455||z==BASE-2?STRIPPED_DARK_OAK_LOG:SPRUCE_PLANKS;
        if(z>=-2160)return x==centre(z)?CUT_SANDSTONE:SMOOTH_SANDSTONE;
        return x==centre(z)?PACKED_MUD:COARSE_DIRT;
    }
    private static Block step(int z){return z>=-2160?SMOOTH_SANDSTONE_SLAB:MUD_BRICK_SLAB;}
    private static final int[] LAMPS={-2246,-2219,-2193,-2167};
    static void paint(Painter p){
        if(p.intersects(9344,-2219,9359,-2211))balcony(p);
        if(!p.intersects(9392,BASE-2,9461,FORK))return;
        for(int z=max(BASE-2,p.z0);z<=min(FORK,p.z0+15);z++){
            for(int x=p.x0;x<p.x0+16;x++){
                int h=tread(x,z);
                if(h==0)continue;
                int y=h/2;
                p.box(x,y,z,x,y+3,z,AIR);
                if(!boardwalk(z)||x==9455||x==9457&&z==BASE)
                    p.solid(x,min(y-2,p.cell(x,z).bed()),y-2,z,boardwalk(z)?STRIPPED_DARK_OAK_LOG:SANDSTONE);
                p.set(x,y-1,z,base(x,z));
                if((h&1)!=0)p.set(x,y,z,step(z));
            }
        }
        for(int z:LAMPS)lamp(p,centre(z)+3,height(z)/2,z);
        lamp(p,9455,66,BASE-2);
        panel(p,LOW,Direction.EAST,"post","东桥信号台","keep","上桥去岬堡");
        lamp(p,9398,88,-2143);
        panel(p,HIGH,Direction.WEST,"hut","下坡到渡亭",null,null);
    }
    private static void lamp(Painter p,int x,int y,int z){
        if(!p.intersects(x,z,x,z))return;
        p.box(x,min(y,p.cell(x,z).bed()),z,x,y+1,z,STRIPPED_SPRUCE_LOG);
        p.set(x,y+2,z,WAXED_WEATHERED_CUT_COPPER);
        p.set(x,y+3,z,LANTERN);
    }
    private static void panel(Painter p,BlockPos at,Direction face,String key,String first,String next,String second){
        if(!p.intersects(at.getX(),at.getZ(),at.getX(),at.getZ()))return;
        var nbt=RoadBoard.panel(Component.translatableWithFallback(TEXT+key,first),
                next==null?Component.empty():Component.translatableWithFallback(TEXT+next,second),Component.empty());
        var data=nbt.getCompound("ForgeData");
        data.putLong(SEAL,at.asLong());nbt.put("ForgeData",data);
        p.roadSign(at.getX(),at.getY(),at.getZ(),SPRUCE_WALL_SIGN.defaultBlockState()
                .setValue(HORIZONTAL_FACING,face),nbt);
    }
    // One chunk carries the whole addition, including the original bridge
    // rails that open to it. Neither a broken deck nor an older pier is
    // retrofitted on approach.
    private static void balcony(Painter p){
        for(int z=-2219;z<=-2211;z++)for(int x=9344;x<=9359;x++){
            var c=p.cell(x,z);
            if(c.road()){
                if(z>=-2217&&z<=-2214&&c.dist()>=1.85)p.set(x,96,z,AIR);
                continue;
            }
            boolean rail=x==9344||x==9359||z==-2219||z==-2211;
            p.set(x,95,z,rail?STRIPPED_DARK_OAK_WOOD:SPRUCE_PLANKS);
            if(rail)p.set(x,96,z,DARK_OAK_SLAB);
            if(z==-2218||z==-2212){
                p.set(x,94,z,DARK_OAK_WOOD);
                if(x>=9346&&x<=9357)p.set(x,93,z,SPRUCE_WOOD);
                if(x>=9348&&x<=9355)p.set(x,92,z,SPRUCE_WOOD);
            }
        }
        p.set(9348,96,-2212,STRIPPED_DARK_OAK_LOG);
        p.set(9348,97,-2212,WAXED_CUT_COPPER);
        p.set(9348,98,-2212,LANTERN);
        panel(p,PANEL,Direction.EAST,"post","东桥信号台","keep","上桥去岬堡");
    }
    static boolean sealed(ServerLevel l,BlockPos a){
        var c=l.getChunkSource().getChunkNow(a.getX()>>4,a.getZ()>>4);
        return c!=null&&c.getBlockState(a).is(SPRUCE_WALL_SIGN)&&
                c.getBlockEntity(a,LevelChunk.EntityCreationType.CHECK) instanceof SignBlockEntity s&&
                s.isWaxed()&&s.saveWithoutMetadata().getCompound("ForgeData").getLong(SEAL)==a.asLong();
    }
    static boolean ready(ServerLevel l){
        return l.isPositionEntityTicking(SIGNAL)&&sealed(l,PANEL)&&l.getBlockState(SIGNAL).is(WAXED_CUT_COPPER)&&
                l.getBlockState(SIGNAL.below()).is(STRIPPED_DARK_OAK_LOG)&&l.getBlockState(SIGNAL.above()).is(LANTERN);
    }
    private static BlockState before(LevelChunk chunk,BlockPos a,List<BlockSnapshot> old){
        for(var change:old)if(a.equals(change.getPos()))return change.getReplacedBlock();
        return chunk.getBlockState(a);
    }
    static boolean protects(ServerLevel l,BlockPos a,List<BlockSnapshot> old){
        int x=a.getX(),y=a.getY(),z=a.getZ();
        if(x<9344||x>9461||z<BASE-2||z>FORK||y<64||y>99)return false;
        if(x<=9359&&z>=-2219&&z<=-2211&&y>=92&&y<=98)return sealed(l,PANEL);
        if(a.equals(LOW)||a.equals(HIGH))return sealed(l,a);
        int h=tread(x,z);
        if(h==0||y<h/2-1||y>h/2+1+(h&1)||!sealed(l,z<-2205?LOW:HIGH))return false;
        var chunk=l.getChunkSource().getChunkNow(x>>4,z>>4);
        if(chunk==null||!before(chunk,a.atY(h/2-1),old).is(base(x,z)))return false;
        if(y==h/2-1)return true;
        var state=before(chunk,a,old);
        return y==h/2&&(h&1)!=0?state.is(step(z)):state.isAir();
    }
}
