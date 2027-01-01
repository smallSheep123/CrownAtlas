package cn.crownatlas;

import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.StandingSignBlock;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.common.util.BlockSnapshot;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import static cn.crownatlas.EscortLedger.Act;
import static cn.crownatlas.SouthCourse.*;
import static net.minecraft.world.level.block.Blocks.*;

/** Inward-facing tops of two existing cases on the western loading pier.
 * No replacement pass on old chunks. No new block in a walking file. */
final class BayKit {
    private BayKit(){}
    static final BlockPos BOW=new BlockPos(BAY_X-5,67,BAY_Z),ARROWS=BOW.north(),SIGN=BOW.above();
    private static final String SEAL="crownatlas:bay_supply_v1";
    private static final Map<ServerPlayer,CapeKit.Visit> visits=new WeakHashMap<>();

    static void register(){
        MinecraftForge.EVENT_BUS.addListener(BayKit::near);
        MinecraftForge.EVENT_BUS.addListener(BayKit::touch);
    }
    static void paint(Painter p){
        int x=BOW.getX(),y=BOW.getY(),z=BOW.getZ();
        if(!p.intersects(x,z-1,x,z))return;
        p.set(x,y,z,FLETCHING_TABLE);
        p.set(x,y,z-1,TARGET);
        var panel=RoadBoard.panel(CapeKit.msg("sign"),CapeKit.msg("set"),CapeKit.msg("bundle"));
        var marker=panel.getCompound("ForgeData");
        marker.putLong(SEAL,SIGN.asLong());panel.put("ForgeData",marker);
        p.roadSign(x,y+1,z,SPRUCE_SIGN.defaultBlockState().setValue(StandingSignBlock.ROTATION,12),panel);
    }
    static Act item(BlockPos at){
        return BOW.equals(at)?Act.BOW:ARROWS.equals(at)?Act.ARROWS:null;
    }
    private static LevelChunk loaded(ServerLevel l){
        return l.getChunkSource().getChunkNow(BOW.getX()>>4,BOW.getZ()>>4);
    }
    private static boolean sealed(LevelChunk c){
        return c.getBlockState(SIGN).is(SPRUCE_SIGN)&&
                c.getBlockEntity(SIGN,LevelChunk.EntityCreationType.CHECK) instanceof SignBlockEntity sign&&
                sign.isWaxed()&&sign.saveWithoutMetadata().getCompound("ForgeData").getLong(SEAL)==SIGN.asLong();
    }
    enum Stock { NONE, CASES, TABLE }
    static Stock stock(ServerLevel l){
        var c=loaded(l);
        if(c==null||!c.getBlockState(BOW.below()).is(STRIPPED_OAK_WOOD)||
                !c.getBlockState(ARROWS.below()).is(STRIPPED_SPRUCE_LOG)||
                !c.getBlockState(BOW.west()).is(STRIPPED_SPRUCE_LOG)||
                !c.getBlockState(ARROWS.west()).is(STRIPPED_OAK_WOOD)||!LakeCourse.southBay(l))return Stock.NONE;
        var left=c.getBlockState(BOW);var right=c.getBlockState(ARROWS);
        if(left.is(FLETCHING_TABLE)&&right.is(TARGET)&&sealed(c))return Stock.TABLE;
        if(left.is(STRIPPED_SPRUCE_LOG)&&right.is(STRIPPED_OAK_WOOD)&&c.getBlockState(SIGN).isAir())return Stock.CASES;
        return Stock.NONE;
    }
    static boolean protects(ServerLevel level,BlockPos pos,List<BlockSnapshot> before){
        int x=pos.getX(),y=pos.getY(),z=pos.getZ();
        if(x<BAY_X-6||x>BAY_X-5||z<BAY_Z-1||z>BAY_Z||y<65||y>68||y==68&&!SIGN.equals(pos))return false;
        var c=loaded(level);
        if(c==null||!sealed(c))return false;
        var state=c.getBlockState(pos);
        for(var b:before)if(pos.equals(b.getPos())){state=b.getReplacedBlock();break;}
        if(y==65)return state.is(SPRUCE_PLANKS)||state.is(OAK_PLANKS);
        if(y==66)return z==BAY_Z?state.is(STRIPPED_OAK_WOOD):state.is(STRIPPED_SPRUCE_LOG);
        if(y==68)return state.is(SPRUCE_SIGN);
        if(x==BAY_X-6)return z==BAY_Z?state.is(STRIPPED_SPRUCE_LOG):state.is(STRIPPED_OAK_WOOD);
        return z==BAY_Z?state.is(FLETCHING_TABLE):state.is(TARGET);
    }
    static boolean approach(double x,double y,double z){
        return x>=BAY_X-4&&x<BAY_X+1&&y>=65.9&&y<=66.9&&z>=BAY_Z-4&&z<BAY_Z+14;
    }
    private static void near(TickEvent.PlayerTickEvent e){
        if(e.phase!=TickEvent.Phase.END||!(e.player instanceof ServerPlayer p)||p.tickCount%20!=12)return;
        if(!approach(p.getX(),p.getY(),p.getZ())||!CapeKit.local(p)){visits.remove(p);return;}
        if(!p.onGround()||visits.containsKey(p))return;
        var stock=stock(p.serverLevel());
        if(stock==Stock.NONE)return;
        visits.put(p,new CapeKit.Visit());
        p.sendSystemMessage(Component.translatable("journey.crownatlas.bay_kit."+(stock==Stock.TABLE?"hint":"old")));
    }
    private static void touch(PlayerInteractEvent.RightClickBlock e){
        var at=e.getPos();var act=item(at);
        if(act==null||!(e.getEntity() instanceof ServerPlayer p)||!CapeKit.local(p)||e.getLevel()!=p.serverLevel()||
                !p.onGround()||!approach(p.getX(),p.getY(),p.getZ())||
                !p.serverLevel().isPositionEntityTicking(at)||stock(p.serverLevel())==Stock.NONE||
                !ReedGateDesk.clear(p,p.getEyePosition(),at))return;
        CapeKit.counter(e,p,act,visits);
    }
}
