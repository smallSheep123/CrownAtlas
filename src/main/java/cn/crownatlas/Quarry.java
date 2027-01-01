package cn.crownatlas;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RailBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.RailShape;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import static net.minecraft.world.level.block.Blocks.*;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.*;
import static cn.crownatlas.QuarryPit.*;

/** A shove advances the same copper skip by two sleepers. The skip rather
 * than a player flag is the position record. Only generation stocks the cask. */
final class Quarry {
    private Quarry(){}
    private static final String TEXT="journey.crownatlas.quarry.";
    static void register(){MinecraftForge.EVENT_BUS.addListener(Quarry::use);}
    static boolean generated(ServerLevel l){
        if(l.dimension()!=Level.OVERWORLD||!(l.getChunkSource().getGenerator() instanceof MapGenerator))return false;
        var c=l.getChunkSource().getChunkNow(X>>4,Z>>4);
        return c!=null&&c.getBlockState(PLATE.below(3)).is(BEDROCK);
    }

    private static BlockState state(Part part){
        return switch(part){
            case AIR -> AIR.defaultBlockState();
            case STONE -> ANDESITE.defaultBlockState();
            case TREAD -> STONE_BRICKS.defaultBlockState();
            case HALF -> STONE_BRICK_SLAB.defaultBlockState();
            case WALL -> COBBLED_DEEPSLATE.defaultBlockState();
            case TIMBER -> STRIPPED_DARK_OAK_LOG.defaultBlockState();
            case BEAM,BRACE -> STRIPPED_DARK_OAK_LOG.defaultBlockState()
                    .setValue(AXIS,part==Part.BEAM?Direction.Axis.X:Direction.Axis.Z);
            case ORE -> COPPER_ORE.defaultBlockState();
            case SCRAP -> WAXED_WEATHERED_CUT_COPPER.defaultBlockState();
            case LIGHT,LAMP -> LANTERN.defaultBlockState().setValue(HANGING,part==Part.LAMP);
            case CHAIN -> CHAIN.defaultBlockState().setValue(AXIS,Direction.Axis.Z);
            // Nonflammable gate. The counterweight is its only release.
            case GATE -> STRIPPED_CRIMSON_STEM.defaultBlockState();
            case STOP -> CHISELED_POLISHED_BLACKSTONE.defaultBlockState();
            case BED -> POLISHED_DEEPSLATE.defaultBlockState();
            case RAIL -> RAIL.defaultBlockState().setValue(RailBlock.SHAPE,RailShape.EAST_WEST);
            case COPPER -> WAXED_CUT_COPPER.defaultBlockState();
            case LOAD -> RAW_COPPER_BLOCK.defaultBlockState();
            case BENCH -> SMITHING_TABLE.defaultBlockState();
            case HEARTH -> BLAST_FURNACE.defaultBlockState().setValue(HORIZONTAL_FACING,Direction.EAST);
            case WHEEL -> GRINDSTONE.defaultBlockState().setValue(HORIZONTAL_FACING,Direction.EAST);
        };
    }
    static void paint(Painter p){
        if(p.x0!=X||p.z0!=Z)return;
        QuarryPit.paint((u,y,v,part)->p.set(X+u,y,Z+v,state(part)));
        p.set(PLATE.getX(),Y-2,PLATE.getZ(),BEDROCK);
        sign(p,new BlockPos(X+15,Y+4,Z+10),Direction.EAST,"name","cart");
        sign(p,PLATE,Direction.NORTH,"cart","exit");
        if(!p.stockBarrel(CASK,Direction.SOUTH,new ItemStack(Items.IRON_HELMET)))
            throw new IllegalStateException("occupied quarry cask");
        sign(p,CASK.above(),Direction.SOUTH,"helm","exit");
    }
    private static void sign(Painter p,BlockPos at,Direction side,String a,String b){
        p.roadSign(at.getX(),at.getY(),at.getZ(),SPRUCE_WALL_SIGN.defaultBlockState().setValue(HORIZONTAL_FACING,side),
                RoadBoard.panel(Component.translatable(TEXT+a),Component.translatable(TEXT+b),Component.empty()));
    }
    /** Reject an incomplete or externally changed slide instead of repairing
     * it or replacing an inventory. Read only after checking the local seal. */
    static int stage(ServerLevel level){
        return QuarryPit.stage(pos->{
            var s=level.getBlockState(pos);
            if(s.isAir())return Part.AIR;
            if(s.is(WAXED_CUT_COPPER))return Part.COPPER;
            if(s.is(RAW_COPPER_BLOCK))return Part.LOAD;
            if(s.is(RAIL))return Part.RAIL;
            return s.is(STRIPPED_CRIMSON_STEM)?Part.GATE:null;
        });
    }
    private static void tell(ServerPlayer p,String key){p.displayClientMessage(Component.translatable(TEXT+key),true);}
    private static void use(PlayerInteractEvent.RightClickBlock e){
        var pos=e.getPos();
        if(!truck(pos)&&!gate(pos)&&!pos.equals(CASK)||!(e.getEntity() instanceof ServerPlayer p))return;
        var l=p.serverLevel();
        if(e.getLevel()!=l||!generated(l))return;
        boolean close=p.isAlive()&&!p.isRemoved()&&!p.isPassenger()&&l.isPositionEntityTicking(pos)&&
                pos.closerToCenterThan(p.getEyePosition(),4.5)&&StoneFerry.reachable(p,pos);
        int step=stage(l);
        if(pos.equals(CASK)&&close&&step==LAST&&l.getBlockState(pos).is(BARREL))return;
        e.setCanceled(true);
        e.setCancellationResult(InteractionResult.SUCCESS);
        if(!close||e.getHand()!=InteractionHand.MAIN_HAND||
                p.gameMode.getGameModeForPlayer()!=GameType.SURVIVAL)return;
        if(step<0){tell(p,"jam");return;}
        if(gate(pos)||pos.equals(CASK)){tell(p,"locked");return;}
        var from=cart(step);
        if(step==LAST||!from.equals(pos)&&!from.above().equals(pos))return;
        if(!p.onGround()||!p.getMainHandItem().isEmpty()||!behind(step,p.getX(),p.getY(),p.getZ())){
            tell(p,"cart");return;
        }
        var to=cart(step+1);
        if(!l.getEntities(p,new AABB(to).expandTowards(1,1,0),e2->e2.isAlive()&&!e2.isSpectator()).isEmpty()){
            tell(p,"jam");return;
        }
        // All affected positions are in one ticking chunk. Do not drop a rail
        // as an item or move a rider through another player.
        int flags=Block.UPDATE_CLIENTS|Block.UPDATE_KNOWN_SHAPE|Block.UPDATE_SUPPRESS_DROPS;
        QuarryPit.advance((u,y,v,part)->l.setBlock(new BlockPos(X+u,y,Z+v),state(part),flags),step);
        l.playSound(null,to,SoundEvents.PISTON_EXTEND,SoundSource.BLOCKS,.7f,.72f);
        if(step+1==LAST){
            var door=new BlockPos(X+2,Y,Z+6);
            l.playSound(null,door,SoundEvents.CHAIN_BREAK,SoundSource.BLOCKS,1f,.65f);
            tell(p,"open");
        }else tell(p,"push");
    }
}
