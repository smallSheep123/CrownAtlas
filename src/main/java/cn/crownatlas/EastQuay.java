package cn.crownatlas;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraftforge.common.util.BlockSnapshot;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import static java.lang.Math.abs;
import static net.minecraft.world.level.block.Blocks.*;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.*;

/** One survey hut beyond Amberford Bridge. The whole landing, its seal
 * and the chart table belong to the same terrain chunk. No retrofit. */
final class EastQuay {
    private EastQuay(){}
    static final int PORT=160,KEEP=163;
    static final int X=9464,Z=-2272;
    static final int TURN_X=8804,TURN_Z=-941;
    static final BlockPos TABLE=new BlockPos(X,67,Z+11);
    private static final BlockPos BOARD=new BlockPos(X-2,66,Z+1);
    private static final String SIGN="crownatlas:east_quay_v1";

    static boolean patrolled(int x,int y,int z){
        return x>=X-7&&x<=X+7&&z>=Z-2&&z<Z+16&&y>=61&&y<=78;
    }
    static boolean sealed(ServerLevel level){
        var chunk=level.getChunkSource().getChunkNow(X>>4,Z>>4);
        return chunk!=null&&chunk.getBlockState(BOARD).is(SPRUCE_WALL_SIGN)&&
                chunk.getBlockEntity(BOARD,LevelChunk.EntityCreationType.CHECK) instanceof SignBlockEntity sign&&
                sign.isWaxed()&&sign.saveWithoutMetadata().getCompound("ForgeData").getLong(SIGN)==BOARD.asLong();
    }
    static boolean protects(ServerLevel level,BlockPos a,List<BlockSnapshot> before){
        int x=a.getX(),y=a.getY(),z=a.getZ();
        if(abs(x-TURN_X)<=1&&z==TURN_Z&&y>=61&&y<=72){
            var c=level.getChunkSource().getChunkNow(x>>4,z>>4);
            return c!=null&&c.getBlockState(new BlockPos(TURN_X,67,TURN_Z)).is(WAXED_CUT_COPPER)&&
                    c.getBlockState(new BlockPos(TURN_X,68,TURN_Z)).is(OCHRE_FROGLIGHT);
        }
        if(y<60||y>77||abs(x-X)>5||z<Z-3||z>Z+14)return false;
        if(z>=Z)return (z>=Z+5||abs(x-X)<=2)&&sealed(level);
        // This narrow launch pocket is in the adjacent chunk. Never
        // protect a building that already occupied it in a player's save.
        if(abs(x-X)>1||y<62||y>66||!sealed(level))return false;
        var c=level.getChunkSource().getChunkNow(x>>4,z>>4);
        if(c==null)return false;
        var state=c.getBlockState(a);
        for(var change:before)if(a.equals(change.getPos())){state=change.getReplacedBlock();break;}
        return y<64?state.is(WATER):state.isAir();
    }
    static boolean table(ServerLevel l){
        return l.isPositionEntityTicking(TABLE)&&sealed(l)&&l.getBlockState(TABLE).is(WAXED_CUT_COPPER)&&
                l.getBlockState(TABLE.below()).is(CHISELED_SANDSTONE)&&
                l.getBlockState(TABLE.west().below()).is(CARTOGRAPHY_TABLE)&&
                l.getBlockState(TABLE.below(2)).is(STRIPPED_DARK_OAK_LOG);
    }
    static void copy(PlayerInteractEvent.RightClickBlock e,ServerPlayer p){
        var l=p.serverLevel();
        if(e.getLevel()!=l||l.dimension()!=Level.OVERWORLD||!TABLE.equals(e.getPos())||
                !(l.getChunkSource().getGenerator() instanceof MapGenerator)||!table(l))return;
        e.setCanceled(true);e.setCancellationResult(InteractionResult.SUCCESS);
        if(e.getHand()!=InteractionHand.MAIN_HAND||p.isSpectator()||!p.isAlive()||p.isPassenger()||p.isVehicle()||
                p.isSleeping()||p.isShiftKeyDown()||!p.onGround()||!p.getMainHandItem().isEmpty()||
                abs(p.getY()-66)>.05||abs(p.getX()-X-.5)>2.65||p.getZ()<Z+6||p.getZ()>=Z+14||
                p.getEyePosition().distanceToSqr(TABLE.getCenter())>25||!StoneFerry.reachable(p,TABLE))return;
        int n=VoyageBook.get(l).copyEastCharts(p.getUUID());
        if(n<0)return;
        if(n>0)SurveyWalk.updateSheets(p);
        p.sendSystemMessage(Component.translatable("journey.crownatlas.skiff."+(n==1?"one":"east_copied"),
                Component.keybind("chart.crownatlas.key")));
    }
    static void paint(Painter p){
        if(p.x0==(TURN_X&~15)&&p.z0==(TURN_Z&~15))light(p);
        if(p.x0!=(X&~15)||p.z0!=(Z&~15))return;
        // The bank here rises from 60 at the lip to 65 behind the
        // shelter. Step up on half slabs without cutting down the shore.
        for(int j=0;j<=4;j++)for(int i=-2;i<=2;i++){
            int x=X+i,z=Z+j;
            p.box(x,64,z,x,70,z,AIR);
            if(j==0||j==1){
                p.set(x,63,z,STRIPPED_DARK_OAK_LOG);
                p.set(x,64,z,j==0?DARK_OAK_SLAB:SPRUCE_SLAB);
            }else{
                p.set(x,64,z,SPRUCE_PLANKS);
                if(j==3)p.set(x,65,z,SPRUCE_SLAB);
                if(j==4)p.set(x,65,z,DARK_OAK_PLANKS);
            }
            if(abs(i)==2&&j==2)p.box(x,p.cell(x,z).bed(),z,x,65,z,STRIPPED_DARK_OAK_LOG);
        }
        p.box(X-2,60,Z,X-2,67,Z,STRIPPED_SPRUCE_LOG);
        p.set(X-2,68,Z,DARK_OAK_FENCE);
        p.set(X-2,69,Z,WAXED_CUT_COPPER);
        p.set(X-2,70,Z,LANTERN);
        var board=RoadBoard.panel(Component.translatableWithFallback("chart.crownatlas.site.160","琥珀津"),
                Component.translatableWithFallback("chart.crownatlas.site.163","岬堡"),Component.empty());
        var data=board.getCompound("ForgeData");data.putLong(SIGN,BOARD.asLong());board.put("ForgeData",data);
        p.roadSign(BOARD.getX(),BOARD.getY(),BOARD.getZ(),
                SPRUCE_WALL_SIGN.defaultBlockState().setValue(HORIZONTAL_FACING,Direction.SOUTH),board);
        shelter(p);
    }
    private static void shelter(Painter p){
        p.box(X-4,66,Z+5,X+4,75,Z+14,AIR);
        for(int x=X-4;x<=X+4;x++)for(int z=Z+5;z<=Z+14;z++){
            int bed=p.cell(x,z).bed();
            if(bed<65)p.box(x,bed,z,x,64,z,CUT_SANDSTONE);
            p.set(x,65,z,abs(x-X)==4||z==Z+11?STRIPPED_DARK_OAK_LOG:SPRUCE_PLANKS);
        }
        for(int side:new int[]{-1,1}){
            int x=X+side*3;
            p.box(x,66,Z+7,x,66,Z+12,SPRUCE_STAIRS.defaultBlockState()
                    .setValue(HORIZONTAL_FACING,side<0?Direction.WEST:Direction.EAST));
            for(int j:new int[]{6,13}){
                p.box(x,66,Z+j,x,70,Z+j,STRIPPED_DARK_OAK_LOG);
                p.set(x,66,Z+j,CHISELED_RED_SANDSTONE);
                p.set(x,69,Z+j,YELLOW_TERRACOTTA);
                p.box(X-3,70,Z+j,X+3,70,Z+j,STRIPPED_SPRUCE_LOG.defaultBlockState()
                        .setValue(AXIS,Direction.Axis.X));
            }
            p.set(x-side,69,Z+6,LANTERN.defaultBlockState().setValue(HANGING,true));
            p.box(x,70,Z+5,x,70,Z+14,STRIPPED_DARK_OAK_LOG.defaultBlockState().setValue(AXIS,Direction.Axis.Z));
            for(int i=1;i<=5;i++){
                int h=74-i;
                p.box(X+side*i,h,Z+5,X+side*i,h,Z+14,
                        (i==1||i==5?DARK_OAK_STAIRS:ACACIA_STAIRS).defaultBlockState()
                                .setValue(HORIZONTAL_FACING,side<0?Direction.EAST:Direction.WEST));
            }
        }
        p.box(X,74,Z+5,X,74,Z+14,DARK_OAK_SLAB);
        p.box(X-2,66,Z+13,X+2,68,Z+13,SPRUCE_PLANKS);
        p.box(X-1,67,Z+13,X+1,67,Z+13,GLASS_PANE);
        p.set(X-1,66,Z+11,CARTOGRAPHY_TABLE);
        p.set(X,66,Z+11,CHISELED_SANDSTONE);
        p.set(X,67,Z+11,WAXED_CUT_COPPER);
        p.set(X+1,66,Z+11,BOOKSHELF);
        p.set(X+1,67,Z+11,LANTERN);
        p.box(X,70,Z+6,X,73,Z+6,STRIPPED_SPRUCE_LOG);
        p.set(X,72,Z+6,OCHRE_FROGLIGHT);
        p.box(X,74,Z+6,X,77,Z+6,DARK_OAK_FENCE);
        p.box(X+1,76,Z+6,X+3,77,Z+6,YELLOW_WOOL);
        p.set(X+3,76,Z+6,WHITE_WOOL);
    }
    // A yellow mooring spar at the elbow in the lake. It stands forty
    // metres off the rowing line, without adding a shoal or a floating UI.
    private static void light(Painter p){
        int x=TURN_X,z=TURN_Z;
        p.box(x,p.cell(x,z).bed()+1,z,x,62,z,CHAIN.defaultBlockState().setValue(WATERLOGGED,true));
        p.box(x-1,63,z,x+1,63,z,DARK_OAK_WOOD);
        p.box(x,64,z,x,66,z,STRIPPED_DARK_OAK_LOG);
        p.set(x,67,z,WAXED_CUT_COPPER);p.set(x,68,z,OCHRE_FROGLIGHT);
        p.box(x-1,69,z,x+1,69,z,STRIPPED_SPRUCE_LOG.defaultBlockState().setValue(AXIS,Direction.Axis.X));
        for(int s:new int[]{-1,1})p.set(x+s,68,z,LANTERN.defaultBlockState().setValue(HANGING,true));
        p.set(x,70,z,YELLOW_WOOL);p.set(x,71,z,LANTERN);
    }
}
