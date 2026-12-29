package cn.crownatlas;

import java.util.Arrays;
import java.util.Locale;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import static cn.crownatlas.AtlasSmoke.log;
import static java.lang.Math.*;

/** Read-only observer for the existing wash and stormedge client tests.
 * No packet access, futures, game messages, motion changes or I/O during play.
 * Correlation is by the observed foot position. Age is residual hull lag
 * after prediction; no inferred value is treated as a network timestamp. */
@Mod.EventBusSubscriber(modid="crownatlas",value=Dist.CLIENT)
public final class AtlasSmokeLegFrame {
    private static volatile AtlasSmokeLegFrame current;
    private UUID owner,hull;
    private int netId;
    private final Foot[] local=new Foot[128];
    private volatile int cursor;
    private Foot before;
    private int preAge;
    private final Row[] history=new Row[4096];
    private volatile int count;
    private volatile boolean printed;
    private record Gap(int part,double value){
        boolean hit(){return value<-.00001;}
        String label(){return part+"/"+f(value);}
    }
    private record Foot(long time,int tick,Vec3 at,ShipFrame frame,boolean deck,boolean ground,
                        boolean moving,Gap gap,int floor,double inset){
        double u(){return frame.u(at.x,at.z);}
        double v(){return frame.v(at.x,at.z);}
        String label(){return tick+":"+f(u())+","+f(v())+" y="+f(at.y)+" g="+ground+
                " aboard="+deck+" box="+gap.label()+" floor="+floor+"/"+f(inset);}
    }
    private record Row(double m,double speed,int shot,Foot local,Foot start,Foot end,Foot matched,
                       int agePre,int ageEnd,double hop,boolean idleShift,int clientCount,boolean priorFit){}
    private static String f(double d){return String.format(Locale.ROOT,"%.5f",d);}
    private static Foot snapshot(Player p,Windship ship,boolean moving){
        AABB box=p.getBoundingBox();
        int part=-1;
        double nearest=99;
        var parts=ship.getParts();
        int strip=(int)floor(p.getZ()-ship.getZ()+.5)+13;
        double inset=-99;
        if(strip>=0&&strip<27&&parts[strip].canBeCollidedWith()){
            AABB base=parts[strip].getBoundingBox();
            if(abs(base.maxY-p.getY())<.03&&p.getZ()>=base.minZ&&p.getZ()<=base.maxZ)
                inset=min(p.getX()-base.minX,base.maxX-p.getX());
        }
        for(int i=27;i<parts.length;i++){
            if(!parts[i].canBeCollidedWith())continue;
            AABB a=parts[i].getBoundingBox();
            if(a.maxY<=box.minY||a.minY>=box.maxY)continue;
            double gap=max(max(a.minX-box.maxX,box.minX-a.maxX),max(a.minZ-box.maxZ,box.minZ-a.maxZ));
            if(gap<nearest){nearest=gap;part=i;}
        }
        return new Foot(p.level().getGameTime(),p.tickCount,p.position(),ship.frame(),
                ship.aboard(p),p.onGround(),moving,new Gap(part,nearest),strip-13,inset);
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void player(TickEvent.PlayerTickEvent event){
        var q=current;
        if(q==null||q.printed||!event.player.getUUID().equals(q.owner))return;
        if(event.side.isClient()){
            if(event.phase!=TickEvent.Phase.END)return;
            var p=Minecraft.getInstance().player;
            if(event.player!=p||!(p.level().getEntity(q.netId) instanceof Windship ship)||
                    !ship.getUUID().equals(q.hull))return;
            int i=q.cursor;
            q.local[i&127]=snapshot(p,ship,p.input.forwardImpulse!=0||p.input.leftImpulse!=0||p.input.jumping);
            q.cursor=i+1;
        }
    }
    // ServerPlayer.doTick may run after the level has already moved the
    // ship. Observe the occupied level immediately before Travellers instead.
    @SubscribeEvent(priority=EventPriority.HIGHEST)
    public static void beforeMove(TickEvent.LevelTickEvent event){
        var q=current;
        if(q==null||q.printed||event.phase!=TickEvent.Phase.END||
                !(event.level instanceof net.minecraft.server.level.ServerLevel level))return;
        if(level.getEntity(q.owner) instanceof ServerPlayer p&&level.getEntity(q.hull) instanceof Windship ship){
            q.before=snapshot(p,ship,false);
            q.preAge=age(ship,q.match(q.cursor,q.before.at));
        }
    }
    private Foot match(int n,Vec3 at){
        for(int i=0;i<min(n,32);i++){
            var sample=local[(n-1-i)&127];
            if(sample!=null&&sample.at.distanceToSqr(at)<1e-8)return sample;
        }
        return null;
    }
    private static int age(Windship ship,Foot feet){
        if(feet==null)return 5;
        int nearest=4;
        double distance=.27;
        for(int i=0;i<=3;i++){
            var f=i==0?ship.frame():ship.previous(i);
            if(f==null)continue;
            double d=hypot(feet.frame.x()-f.x(),feet.frame.z()-f.z());
            if(d<distance){distance=d;nearest=i;}
        }
        return nearest;
    }
    void end(ServerPlayer player,Windship ship,VesselCourse v,int shot){
        if(printed)return;
        if(current!=this){
            owner=player.getUUID();hull=ship.getUUID();netId=ship.getId();current=this;
        }
        int n=cursor;
        var now=snapshot(player,ship,false);
        var paired=match(n,now.at);
        var latest=n==0?null:local[(n-1)&127];
        var prev=n<2?null:local[(n-2)&127];
        int agePre=before==null?5:preAge;
        double hop=prev==null?0:hypot(latest.u()-prev.u(),latest.v()-prev.v());
        var old=ship.previous(1);
        history[count&4095]=new Row(v.progress(),v.speed(),shot,latest,before,now,paired,
                agePre,age(ship,paired),hop,hop>.30&&!latest.moving&&!prev.moving,n,
                old!=null&&old.covers(now.at.x,now.at.z,.08));
        count++;
        before=null;
    }
    private static String text(Foot sample){return sample==null?"?":sample.label();}
    private static boolean same(Foot a,Foot b){
        return a!=null&&b!=null&&a.at.distanceToSqr(b.at)<1e-8;
    }
    private static void print(Row r){
        var e=r.end;
        String client="latest="+text(r.local)+" paired="+text(r.matched);
        log("LEG_FRAME t="+e.time+" m="+f(r.m)+" pose="+r.shot+" drive="+f(r.speed)+
                " lag="+r.agePre+"/"+r.ageEnd+" clientSamples="+r.clientCount+" "+client+
                " localStep="+f(r.hop)+" input="+(r.local!=null&&r.local.moving)+
                " start="+text(r.start)+" end="+text(e)+" sameFeet="+same(r.start,e)+
                " previousFit="+r.priorFit+" xyz="+e.at);
    }
    // Output is deferred until a completed route or the first failing assertion.
    synchronized void finish(String reason){
        if(printed)return;
        printed=true;current=null;
        int limit=count,first=max(0,limit-history.length);
        int[] pre=new int[6],end=new int[6],full=new int[6];
        int[] event={-1,-1,-1,-1,-1,-1,-1,-1};
        int localHits=0,preHits=0,endHits=0,lost=0,stale=0,shifts=0,matched=0;
        int noGroundStart=0,noGroundEnd=0,realFloor=0;
        double maxDrift=0;
        Row prior=null;
        for(int i=first;i<limit;i++){
            var r=history[i&4095];
            pre[r.agePre]++;end[r.ageEnd]++;
            if(r.speed>.49)full[r.ageEnd]++;
            if(r.matched!=null)matched++;
            if(r.start!=null&&!r.start.ground)noGroundStart++;
            if(!r.end.ground&&noGroundEnd++==0)event[7]=i;
            if(!r.end.frame.covers(r.end.at.x,r.end.at.z,.08)&&r.end.inset>=0&&realFloor++==0)event[6]=i;
            if(r.local!=null&&r.local.gap.hit()&&localHits++==0)event[0]=i;
            if(r.start!=null&&r.start.gap.hit()&&preHits++==0)event[1]=i;
            if(r.end.gap.hit()&&endHits++==0)event[2]=i;
            if(!r.end.deck&&lost++==0)event[3]=i;
            if(prior!=null&&r.speed>.49&&same(prior.end,r.end)&&r.clientCount>prior.clientCount&&stale++==0)event[4]=i;
            if(r.idleShift&&shifts++==0)event[5]=i;
            if(r.local!=null&&!r.local.moving)maxDrift=max(maxDrift,r.hop);
            prior=r;
        }
        log("LEG_MARKS start="+first+" ticks="+limit+" firstClientStartEndLostStaleShiftFloorAir="+Arrays.toString(event));
        for(int i=first;i<limit;i++){
            boolean trace=i>=limit-4;
            for(int mark:event)if(mark>=0&&i>=mark-4&&i<=mark+4)trace=true;
            var r=history[i&4095];
            if(trace||r.speed>.49&&i%100==0)print(r);
        }
        log("LEG_SUMMARY exit="+reason+" samples="+(limit-first)+" matched="+matched+
                " clientHits="+localHits+" startHits="+preHits+" endHits="+endHits+" lost="+lost+
                " noGroundStart="+noGroundStart+" noGroundEnd="+noGroundEnd+" missedFloor="+realFloor+
                " staleMoving="+stale+" idleShifts="+shifts+" peakNoInput="+f(maxDrift)+
                " preAge="+Arrays.toString(pre)+" endAge="+Arrays.toString(end)+" fullAge="+Arrays.toString(full));
    }
}
