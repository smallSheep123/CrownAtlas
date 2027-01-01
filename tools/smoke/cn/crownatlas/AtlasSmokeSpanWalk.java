package cn.crownatlas;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.LakeSpanLanding.*;
import static java.lang.Math.*;
import static net.minecraft.world.level.block.Blocks.*;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING;

/** First-person transfer on the T-head, entirely on foot. Arm the helper
 * on dry boards. Boarding and disembarking stay with the sailing test. */
final class AtlasSmokeSpanWalk {
    private record Mark(int x,int z){
        double gap(Vec3 p){return hypot(x+.5-p.x,z+.5-p.z);}
        static Mark old(HarbourPlan h,int u,int v){return new Mark(h.x(u,v),h.z(u,v));}
    }
    private final boolean bay,toSpan;
    private final Slip pier;
    private final List<Mark> route;
    private final double planned;
    private final AtlasSmokeTrailWalk walk=new AtlasSmokeTrailWalk(false);
    private UUID owner;
    private Vec3 last;
    private int point=1,age,signs,seen;
    private double metres;
    private volatile boolean arrived,confirmed;

    // Forward starts at the original preset. A walk back always ends
    // at the local launch / river packet, not at the preset.
    AtlasSmokeSpanWalk(boolean bay,boolean toSpan){this(bay,toSpan,!toSpan);}
    static AtlasSmokeSpanWalk fromOld(boolean bay){return new AtlasSmokeSpanWalk(bay,true,true);}
    private AtlasSmokeSpanWalk(boolean bay,boolean toSpan,boolean fromOld){
        this.bay=bay;this.toSpan=toSpan;pier=slip(bay);
        var h=HarbourPlan.ALL[bay?3:0];
        var r=new ArrayList<Mark>();
        if(fromOld){
            r.add(Mark.old(h,-24,201));
            r.add(Mark.old(h,-27,201));
        }else if(bay)r.add(Mark.old(h,-27,188));
        if(fromOld||bay)r.add(Mark.old(h,-27,169));
        r.add(Mark.old(h,0,169));
        r.add(Mark.old(h,29,169));
        r.add(Mark.old(h,29,203));
        r.add(new Mark(pier.x(2,0),pier.z(2,0)));
        r.add(new Mark(pier.x(0,0),pier.z(0,0)));
        if(!toSpan)Collections.reverse(r);
        route=List.copyOf(r);
        double d=0;
        for(int i=1;i<route.size();i++){
            var a=route.get(i-1);var b=route.get(i);d+=hypot(b.x-a.x,b.z-a.z);
        }
        planned=d;
    }

    private void board(ServerPlayer p,int d,boolean back){
        var at=pier.sign(d,back);
        var c=p.serverLevel().getChunkSource().getChunkNow(at.getX()>>4,at.getZ()>>4);
        if(c==null||!(c.getBlockEntity(at,LevelChunk.EntityCreationType.CHECK) instanceof SignBlockEntity sign))
            throw new IllegalStateException("missing lake crossing sign "+at);
        String key=bay?(back?"packet":"bay"):(back?"home":"white");
        var state=c.getBlockState(at);var tag=sign.saveWithoutMetadata();
        check(state.is(SPRUCE_WALL_SIGN)&&state.getValue(HORIZONTAL_FACING)==(back?pier.out():pier.out().getOpposite())&&
                sign.isWaxed()&&tag.getCompound("ForgeData").getLong("crownatlas:span_landing_v1")==at.asLong()&&
                tag.getCompound("front_text").getList("messages",Tag.TAG_STRING).toString()
                        .contains("journey.crownatlas.span_landing."+key),"wrong direction or seal "+at);
        signs++;
    }
    private void inspect(ServerPlayer p,int d,int bit){
        if((seen&bit)!=0||p.position().distanceToSqr(pier.x(4,d)+.5,Y,pier.z(4,d)+.5)>16)return;
        board(p,d,false);board(p,d,true);seen|=bit;
        if(d== -4)check(ready(p.serverLevel(),bay),"broken lake transfer "+bay);
    }
    void sample(ServerPlayer p){
        if(confirmed)return;
        var pos=p.position();
        if(last==null){
            owner=p.getUUID();
            check(route.get(0).gap(pos)<.95,"wrong transfer origin "+pos+" expected="+route.get(0));
        }else{
            double step=pos.subtract(last).horizontalDistance();
            check(step<1.1,"skipped a jetty step "+last+" -> "+pos);
            metres+=step;
        }
        last=pos;
        check(owner.equals(p.getUUID())&&p.isAlive()&&!p.isPassenger()&&!p.isInWall()&&!p.isInWaterOrBubble()&&
                p.gameMode.getGameModeForPlayer()==GameType.SURVIVAL&&!p.getAbilities().mayfly&&abs(pos.y-Y)<.03,
                "unsafe jetty walk "+pos);
        var foot=new BlockPos(p.getBlockX(),Y-1,p.getBlockZ());
        var c=p.serverLevel().getChunkSource().getChunkNow(foot.getX()>>4,foot.getZ()>>4);
        check(c!=null,"unloaded dock");
        var b=c.getBlockState(foot);
        check((b.is(OAK_PLANKS)||b.is(SPRUCE_PLANKS)||b.is(STRIPPED_SPRUCE_LOG)||b.is(SPRUCE_LOG))&&
                c.getBlockState(foot.above()).isAir()&&c.getBlockState(foot.above(2)).isAir(),"off walkway "+foot+" "+b);
        inspect(p,-4,1);
        if(bay)inspect(p,-47,2);
        if(!arrived||!p.onGround()||route.get(route.size()-1).gap(pos)>.64)return;
        check(seen==(bay?3:1)&&signs==(bay?4:2)&&abs(metres-planned)<4,"incomplete transfer "+signs+" "+metres);
        log(String.format(Locale.ROOT,"SPAN_WALK_OK bay=%s toSpan=%s signs=%d metres=%.2f feet=%s",bay,toSpan,signs,metres,pos));
        confirmed=true;
    }
    boolean drive(Minecraft mc){
        walk.stop(mc);
        mc.options.keyJump.setDown(false);
        if(confirmed)return true;
        if(mc.player==null||mc.level==null||mc.getOverlay()!=null||mc.screen!=null)return false;
        if(age==0)mc.options.setCameraType(CameraType.FIRST_PERSON);
        check(++age<1600,"lake transfer timeout target="+route.get(point)+" at="+mc.player.position());
        var m=route.get(point);
        if(walk.go(mc,m.x+.5,m.z+.5,.29)&&mc.player.onGround()){
            if(point==route.size()-1)arrived=true;
            else point++;
        }
        return false;
    }
}
