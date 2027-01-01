package cn.crownatlas;

import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.entity.SignText;
import static cn.crownatlas.Routes.*;
import static net.minecraft.world.level.block.Blocks.*;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING;

/** Two waxed boards, read from the road; the coloured stone cap or cart
 * load still identifies the class of road in the distance. */
final class RoadBoard {
    private RoadBoard(){}
    private static final Direction[] FACE={Direction.EAST,Direction.SOUTH,Direction.WEST,Direction.NORTH};

    static CompoundTag panel(String first,String second,String third){
        return panel(Component.literal(first),Component.literal(second),Component.literal(third));
    }
    static CompoundTag panel(Component first,Component second,Component third){
        var text=new SignText()
                .setMessage(1,first)
                .setMessage(2,second)
                .setMessage(3,third)
                .setColor(DyeColor.WHITE).setHasGlowingText(true);
        var tag=new CompoundTag();
        tag.put("front_text",SignText.DIRECT_CODEC.encodeStart(NbtOps.INSTANCE,text).result().orElseThrow());
        tag.putBoolean("is_waxed",true);
        return tag;
    }

    static void paint(Painter p,RoadNotes.Board b,int y){
        var m=b.marker();
        var face=FACE[m.dir()];
        boolean king=m.type()==KING;
        var upright=king?STRIPPED_DARK_OAK_LOG:STRIPPED_SPRUCE_LOG;
        var coping=king?DARK_OAK_STAIRS:SPRUCE_STAIRS;
        var wall=king?DARK_OAK_WALL_SIGN:SPRUCE_WALL_SIGN;
        var site=new RelicSite(p,m.x(),m.z(),(m.dir()+3)&3,m.variant());
        for(int u=-2;u<=2;u++){
            // All load-bearing columns stand behind the old marker line.
            // The front row is open except for the lamp and sign boards.
            if(site.owns(u,-1)){
                int low=site.ground(u,-1);
                if(Math.abs(u)==2){
                    site.column(u,-1,low,1,king?STONE_BRICKS:COBBLESTONE);
                    site.column(u,-1,2,3,upright);
                }else if(u==0){
                    site.column(0,-1,low,1,king?STONE_BRICKS:COBBLESTONE);
                    site.put(0,2,-1,king?CHISELED_STONE_BRICKS:HAY_BLOCK);
                    site.put(0,3,-1,king?RED_TERRACOTTA:upright);
                }else{
                    site.column(u,-1,low+1,3,king?SPRUCE_PLANKS:OAK_PLANKS);
                }
                site.put(u,4,-1,site.aligned(upright,true));
            }
            if(!site.owns(u,0))continue;
            site.put(u,4,0,coping.defaultBlockState().setValue(HORIZONTAL_FACING,face.getOpposite()));
            if(u==0)site.hang(0,3,0);
            else if(Math.abs(u)==1){
                var destination=u<0?b.left():b.right();
                p.roadSign(b.x(u,0),y+2,b.z(u,0),wall.defaultBlockState().setValue(HORIZONTAL_FACING,face),
                        panel(destination.line(u<0),destination.length(),destination.coords()));
            }
        }
    }
}
