package cn.crownatlas;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import static net.minecraft.world.level.block.Blocks.*;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING;

/** Two small landings on the Greenfield river. Only the original worldgen
 * pass touches the bank. The low boards stop short of the rowing line. */
final class FerryTrail {
    private FerryTrail(){}
    record Dock(int lip,int z,int side,int turn,int bend){
        int centre(int i){
            int length=Math.abs(z);
            double t=Math.max(0,Math.min(1,(i-bend)/(double)(length-bend-7)));
            return turn+(int)Math.round(t*(lip-4*side-turn));
        }
        BlockPos post(){return new BlockPos(lip,65,z+2*side);}
        BlockPos placard(){return post().offset(-side,0,0);}
        BlockPos berth(){return new BlockPos(lip+2*side,64,z);}
        boolean board(int x,int w){
            int i=(lip-x)*side;
            return i>=0&&i<=2&&Math.abs(w-z)<=1;
        }
    }
    static final Dock WEST=new Dock(187,-57,1,176,8);
    static final Dock EAST=new Dock(302,61,-1,316,17);
    static boolean leaveOpen(int x,int z){
        if(x<170||x>322||z< -63||z>67)return false;
        var d=z<0?WEST:EAST;
        return Math.abs(x-d.centre(Math.abs(z)))<=4;
    }
    static void paint(Painter p){
        if(p.intersects(171,-61,188,-5))paint(p,WEST);
        if(p.intersects(301,5,321,65))paint(p,EAST);
    }

    // Heights in half blocks. Descend the bank in walkable increments
    // without regrading the existing highway or covering the arch.
    private static int grade(Dock d,int i){
        int[] heights=d==WEST?WEST_GRADE:EAST_GRADE;
        for(int j=2;j<heights.length;j+=2){
            if(i>heights[j])continue;
            double t=(i-heights[j-2])/(double)(heights[j]-heights[j-2]);
            return (int)Math.round(heights[j-1]+t*(heights[j+1]-heights[j-1]));
        }
        return 129;
    }
    private static final int[] WEST_GRADE={6,155,13,150,23,143,32,136,44,135,55,129};
    private static final int[] EAST_GRADE={6,148,19,145,32,139,45,134,59,129};
    private static void paint(Painter p,Dock d){
        int n=Math.abs(d.z);
        for(int i=6;i<=n+1;i++){
            int z=-i*d.side,x=d.centre(i),h=grade(d,i),y=h/2;
            if(!p.intersects(x-3,z,x+3,z))continue;
            for(int a=x-1;a<=x+1;a++){
                if(!p.intersects(a,z,a,z))continue;
                p.box(a,y-3,z,a,y-1,z,Math.abs(a-x)==1?COARSE_DIRT:PACKED_MUD);
                p.box(a,y,z,a,y+3,z,AIR);
                if((h&1)!=0)p.set(a,y,z,MUD_BRICK_SLAB);
            }
            if(i==6||i==26||i==43){
                int lamp=x-2*d.side;
                p.box(lamp,y-2,z,lamp,y+1,z,STRIPPED_SPRUCE_LOG);
                p.set(lamp,y+2,z,LANTERN);
                if(i==6)sign(p,lamp,y+1,z,d==WEST?Direction.SOUTH:Direction.NORTH,"石桥渡口","沿灯下河",null);
            }
        }
        for(int i=0;i<=4;i++)for(int dz=-2;dz<=2;dz++){
            int x=d.lip-i*d.side,z=d.z+dz;
            p.set(x,63,z,STRIPPED_SPRUCE_LOG);
            p.set(x,64,z,i==0?DARK_OAK_SLAB:SPRUCE_SLAB);
            p.box(x,65,z,x,67,z,AIR);
        }
        var post=d.post();
        p.box(d.lip,61,post.getZ(),d.lip,66,post.getZ(),STRIPPED_DARK_OAK_LOG);
        p.set(d.lip,65,post.getZ(),WAXED_WEATHERED_CUT_COPPER);
        p.set(d.lip,67,post.getZ(),LANTERN);
        sign(p,d.lip,65,post.getZ(),d==WEST?Direction.WEST:Direction.EAST,"小艇免费借用","空手右键此桩",d);
    }
    private static void sign(Painter p,int x,int y,int z,Direction face,String top,String bottom,Dock dock){
        var state=SPRUCE_WALL_SIGN.defaultBlockState().setValue(HORIZONTAL_FACING,face);
        var tag=RoadBoard.panel(top,bottom,"");
        if(dock!=null)FerryCharter.mark(tag,dock);
        p.roadSign(x+face.getStepX(),y,z+face.getStepZ(),state,tag);
    }
}
