package cn.crownatlas;

import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

import static java.lang.Math.*;
import static net.minecraft.world.level.block.Blocks.*;

/** Heights are local block ordinates. Y=0 is the solid central ground block.
 * Each ground query uses the original terrain, including across chunk seams.
 * Features which must meet (doors, ramps and platforms) share an elevation
 * from a fixed world point. Only the surface owner pays for each foundation. */
final class RelicSite {
    private final Painter p;
    private final int cx,cz,zero,turn,cos,sin;
    final int x1,x2,z1,z2,variant;
    // A level working floor is the default. Stepped buildings publish
    // their actual floor line for abutting stairs and stonework.
    java.util.function.IntUnaryOperator workingLevel=z->0;
    Tradition tradition(){return Tradition.at(cx,cz);}
    int turn(){return turn;}
    RelicSite(Painter p,int cx,int cz,int turn,int variant){
        this.p=p;this.cx=cx;this.cz=cz;this.turn=turn&3;this.variant=variant;
        zero=p.ground(cx,cz);
        sin=this.turn==1?1:this.turn==3?-1:0;
        cos=this.turn==0?1:this.turn==2?-1:0;
        int dx=p.x0-cx,dz=p.z0-cz;
        x1=cos*dx+sin*dz+(cos+sin<0?-15:0);
        z1=cos*dz-sin*dx+(cos-sin<0?-15:0);
        x2=x1+15;z2=z1+15;
    }
    int ground(int x,int z){return p.ground(cx+cos*x-sin*z,cz+cos*z+sin*x)-zero;}
    int pavingCut(int x,int z){return SlopingStreet.rim(p,cx+cos*x-sin*z,cz+cos*z+sin*x,turn);}
    int pavedHalf(int x,int z){
        var a=p.cell(cx+cos*x-sin*z,cz+cos*z+sin*x);
        return (a.y()-zero)*2+(a.grade()>=.5?1:0);
    }
    boolean owns(int x,int z){return x1<=x&&x<=x2&&z1<=z&&z<=z2;}
    BlockState local(int x,int y,int z){
        if(!owns(x,z))throw new IllegalArgumentException("off-chunk site read");
        return p.localState(cx+cos*x-sin*z,zero+y,cz+cos*z+sin*x);
    }
    boolean near(int x,int z,int r){return x1<=x+r&&x2>=x-r&&z1<=z+r&&z2>=z-r;}
    int roll(int x,int y,int z,int n){
        int v=variant*147391+7261*x+17599*y+58651*z;
        v=(v^(v>>>13))*0x45d9f3b;
        return ((v^(v>>>16))&0x7fffffff)%n;
    }
    Block rock(int x,int y,int z){
        int k=roll(x,y,z,31);
        if(k<3)return y<4?MOSSY_STONE_BRICKS:TUFF;
        if(k<7)return CRACKED_STONE_BRICKS;
        if(k<10)return ANDESITE;
        if(k==11)return y<3?MOSSY_COBBLESTONE:COBBLESTONE;
        return STONE_BRICKS;
    }
    void put(int x,int y,int z,Block b){
        if(owns(x,z))p.set(cx+cos*x-sin*z,zero+y,cz+cos*z+sin*x,b);
    }
    void put(int x,int y,int z,BlockState b){
        if(owns(x,z))p.set(cx+cos*x-sin*z,zero+y,cz+cos*z+sin*x,b);
    }
    void box(int ax,int ay,int az,int bx,int by,int bz,Block b){
        if(max(ax,bx)<x1||min(ax,bx)>x2||max(az,bz)<z1||min(az,bz)>z2)return;
        p.box(cx+cos*ax-sin*az,zero+ay,cz+cos*az+sin*ax,
              cx+cos*bx-sin*bz,zero+by,cz+cos*bz+sin*bx,b);
    }
    void box(int ax,int ay,int az,int bx,int by,int bz,BlockState b){
        if(max(ax,bx)<x1||min(ax,bx)>x2||max(az,bz)<z1||min(az,bz)>z2)return;
        p.box(cx+cos*ax-sin*az,zero+ay,cz+cos*az+sin*ax,
              cx+cos*bx-sin*bz,zero+by,cz+cos*bz+sin*bx,b);
    }
    void column(int x,int z,int a,int b,Block material){
        if(a<=b&&owns(x,z))box(x,a,z,x,b,z,material);
    }
    void ashlar(int x,int z,int a,int b){
        if(!owns(x,z))return;
        for(int y=a;y<=b;y++)put(x,y,z,rock(x,y,z));
    }
    void cut(int x,int z,int a,int b){column(x,z,a,b,AIR);}
    private Direction facing(Direction in){
        return switch(turn){
            case 1 -> in.getClockWise();
            case 2 -> in.getOpposite();
            case 3 -> in.getCounterClockWise();
            default -> in;
        };
    }
    BlockState aligned(Block b,boolean alongX){
        boolean cross=alongX==((turn&1)==0);
        return b.defaultBlockState().setValue(RotatedPillarBlock.AXIS,cross?Direction.Axis.X:Direction.Axis.Z);
    }
    BlockState tile(Block b,Direction d,RoofTile.Profile shape){
        return RoofTile.lay(b,facing(d),shape);
    }
    BlockState face(Block b,Direction d){
        return b.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING,facing(d));
    }
    void stair(int x,int y,int z,Block b,Direction d){
        if(owns(x,z))put(x,y,z,face(b,d));
    }
    void rail(int x,int y,int z,Block material,boolean eastWest){
        if(!owns(x,z))return;
        boolean along=eastWest==((turn&1)==0);
        put(x,y,z,material.defaultBlockState().setValue(BlockStateProperties.NORTH,!along)
            .setValue(BlockStateProperties.SOUTH,!along).setValue(BlockStateProperties.WEST,along)
            .setValue(BlockStateProperties.EAST,along));
    }
    void hang(int x,int y,int z){
        if(owns(x,z))put(x,y,z,LANTERN.defaultBlockState().setValue(BlockStateProperties.HANGING,true));
    }
    void ladder(int x,int z,int bottom,int top,Direction front){
        if(!owns(x,z))return;
        box(x,bottom,z,x,top,z,face(LADDER,front));
    }
    void floor(int x,int y,int z,Block material){
        if(!owns(x,z))return;
        int t=ground(x,z);
        // Strip the natural snow on the used part of a sloping site.
        // Do not cut down to the height of the lowest corner of the plot.
        cut(x,z,y+1,t+1);
        column(x,z,t,y-2,COBBLESTONE);
        if(t<y)put(x,y-1,z,rock(x,y-1,z));
        put(x,y,z,material);
    }
    void pad(int x,int z,int rx,int rz,int y,Block material){
        for(int i=max(x1,x-rx);i<=min(x2,x+rx);i++)
            for(int j=max(z1,z-rz);j<=min(z2,z+rz);j++)
                floor(i,y,j,material);
    }
    Block earth(int x,int z){
        return switch(roll(x,0,z,11)){
            case 0 -> COBBLESTONE;
            case 1 -> ANDESITE;
            case 2,3,4 -> COARSE_DIRT;
            default -> PACKED_MUD;
        };
    }
    /** A pitched apron meets natural ground on its last row. The central
     * three files have identical heights even on a transverse hillside. */
    void path(int x,int firstZ,int lastZ,int y,int half){
        if(x1>x+half||x2<x-half||z1>lastZ||z2<firstZ)return;
        if(lastZ>=18){
            RelicVerge.drive(this,cx,cz,x,firstZ,lastZ,y,half);
            return;
        }
        int end=ground(x,lastZ),length=lastZ-firstZ;
        int previous=y;
        for(int j=firstZ;j<=lastZ;j++){
            int h=y+(int)round((end-y)*(j-firstZ)/(double)max(1,length));
            int ahead=j==lastZ?end:y+(int)round((end-y)*(j-firstZ+1)/(double)max(1,length));
            for(int i=x-half;i<=x+half;i++){
                floor(i,h,j,earth(i,j));
                if(h<previous)stair(i,h+1,j,MUD_BRICK_STAIRS,Direction.NORTH);
                else if(h<ahead)stair(i,h+1,j,MUD_BRICK_STAIRS,Direction.SOUTH);
            }
            previous=h;
        }
    }
    void lamp(int x,int z,int floor,Block cap){
        column(x,z,floor+1,floor+2,STRIPPED_SPRUCE_LOG);
        put(x,floor+3,z,cap);put(x,floor+4,z,LANTERN);
    }
    void flag(int x,int z,int bottom,int height,int sign,Block cloth){
        column(x,z,bottom,bottom+height,STRIPPED_DARK_OAK_LOG);
        put(x,bottom+height+1,z,WAXED_CUT_COPPER_SLAB);
        for(int i=1;i<=5;i++)for(int j=0;j<3;j++){
            if(j==1&&i==5)continue;
            put(x+i*sign,bottom+height-j-(i>=4?1:0),z,i==2?WHITE_WOOL:cloth);
        }
    }
    static boolean oct(int x,int z,int r){return max(abs(x),abs(z))<=r&&abs(x)+abs(z)<=r+r/2;}
}
