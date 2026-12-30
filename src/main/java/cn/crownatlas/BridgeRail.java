package cn.crownatlas;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.WallBlock;
import net.minecraft.world.level.block.state.properties.WallSide;
import static cn.crownatlas.Routes.WIDTH;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.*;

/** A protochunk is filled without neighbour updates. Derive the four
 * possible mitres from the same surveyed deck on both sides of a seam.
 * No touching another chunk, no joins through a step or along an opening. */
final class BridgeRail {
    private BridgeRail(){}
    private static boolean neighbour(Painter p,int x,int y,int z,int type,boolean stone){
        if(x>=196&&x<=280&&Math.abs(z)<=3)return false;
        var c=p.cell(x,z);
        if(!c.span()||!c.road()||c.route()!=type||c.spur()||c.y()+1!=y||
                c.dist()<1.85||c.dist()<=WIDTH[type]-.97)return false;
        var arch=RiverSpan.on(Atlas.tile(x,z),x,z,c.along(),type);
        return stone==(arch==null?type==Routes.KING:arch.form==RiverSpan.Form.VAULT);
    }
    static void put(Painter p,int x,int y,int z,int type,Block block){
        boolean stone=block instanceof WallBlock;
        boolean n=neighbour(p,x,y,z-1,type,stone),s=neighbour(p,x,y,z+1,type,stone);
        boolean w=neighbour(p,x-1,y,z,type,stone),e=neighbour(p,x+1,y,z,type,stone);
        if(stone){
            boolean post=!(n&&s&&!e&&!w||e&&w&&!n&&!s);
            p.set(x,y,z,block.defaultBlockState()
                    .setValue(NORTH_WALL,n?WallSide.LOW:WallSide.NONE)
                    .setValue(SOUTH_WALL,s?WallSide.LOW:WallSide.NONE)
                    .setValue(WEST_WALL,w?WallSide.LOW:WallSide.NONE)
                    .setValue(EAST_WALL,e?WallSide.LOW:WallSide.NONE)
                    .setValue(UP,post));
        }else p.set(x,y,z,block.defaultBlockState().setValue(NORTH,n).setValue(SOUTH,s)
                .setValue(WEST,w).setValue(EAST,e));
    }
}
