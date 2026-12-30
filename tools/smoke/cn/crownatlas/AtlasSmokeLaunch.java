package cn.crownatlas;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import static cn.crownatlas.AtlasSmoke.check;
import static cn.crownatlas.AtlasSmoke.log;
import static cn.crownatlas.HarbourPlan.SLIP;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING;

/** Inspect the public pier as a pedestrian. AtlasSmokeBoat independently
 * supplies test vessels only in a disposable navigation survey. */
final class AtlasSmokeLaunch {
    private AtlasSmokeLaunch(){}
    private static BlockPos pos(HarbourPlan h,int u,int y,int v){return new BlockPos(h.x(u,v),y,h.z(u,v));}
    private static void read(ServerLevel world,BlockPos at,Direction face,String first,String next){
        world.getChunkAt(at);
        var block=world.getBlockState(at);
        check(block.hasProperty(HORIZONTAL_FACING)&&block.getValue(HORIZONTAL_FACING)==face&&block.canSurvive(world,at),
                "unsupported port sign "+at);
        var sign=(SignBlockEntity)world.getBlockEntity(at);
        check(sign!=null&&sign.isWaxed()&&sign.getFrontText().hasGlowingText(),"unreadable sign "+at);
        var text=sign.getFrontText();
        check(first.equals(text.getMessage(1,false).getString())&&next.equals(text.getMessage(2,false).getString()),"wrong sign "+at);
    }
    static void verify(ServerLevel world,HarbourPlan h){
        var out=Direction.fromDelta(h.vx,0,h.vz);
        check(out!=null,"missing pier orientation");
        boolean right=(h.x(SLIP,169)-h.x(0,169))*-h.vz+(h.z(SLIP,169)-h.z(0,169))*h.vx>0;
        String arrow=right?DockNotices.GO+" →":"← "+DockNotices.GO;
        read(world,pos(h,-4,67,163),out.getOpposite(),h.town,arrow);
        read(world,pos(h,DockNotices.POST,67,171),out.getOpposite(),DockNotices.BOARD,DockNotices.STATUS);
        read(world,pos(h,-17,67,180),out,h.town,DockNotices.sea(h.id));
        // Pin the old stock location independently of the sign constants.
        var post=pos(h,-12,66,172);
        world.getChunkAt(post);
        check(world.getBlockState(post).is(Blocks.STRIPPED_SPRUCE_LOG)&&world.getBlockEntity(post)==null,
                "missing solid pier post or stale inventory "+post);
        check(world.getBlockState(post.above()).is(Blocks.STRIPPED_SPRUCE_LOG)&&
                world.getBlockState(post.above(2)).is(Blocks.LANTERN),"missing pier light "+post);
        log("JETTY id="+h.id+" pass=true notices=3 boats=0 post=true arrow="+arrow+" postAt="+post);
    }
}
