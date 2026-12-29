package cn.crownatlas;

import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelInboundHandlerAdapter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.function.BiPredicate;
import net.minecraft.client.Minecraft;
import net.minecraft.core.Direction.Axis;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.DoubleTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import static cn.crownatlas.AtlasSmoke.*;
import static java.lang.Math.*;

/** Private QA sandbox only. Rejoin authenticates the fresh host, player, save,
 * ledger and marker before any staging. The local connection observer leaves
 * each vanilla packet untouched. No movement filters, gravity or speed changes. */
final class AtlasSmokeDeckStudy {
    static boolean matches(String test){return switch(test){
        case "deck_first","deck_second","deck_lag_first","deck_lag_second","deck_bends" -> true;
        default -> false;
    };}
    private final int start,finish;
    private final boolean pulse,pair,second;
    private final double[] trigger;
    private static final int[] SPAN={1,2,1,2,1,2};
    private int next,left,peakBatch;
    private Windship held;
    private ShipFrame anchor;
    private volatile double along;
    private volatile Frame client;
    private volatile RuntimeException failure;
    private volatile boolean done;
    private final ArrayList<String> trace=new ArrayList<>();
    private record Frame(int tick,ShipFrame body,float yaw,double u,double v,double step,double speed,boolean held){}
    private Vec3 lastFeet;
    private ShipFrame lastFrame;
    private int stage,age,ticks,stable,rows,allHits,wheelHits,warnings,otherHits,acknowledged;
    private long prevTime,prevPacket;
    private double minClear=99,maxGap,maxTurn,maxLead,maxDrift,anchorU,anchorV;
    private static final String OBSERVER="atlas_qa_deck_position";
    private static final double U=-1.5023,V=-6.256;

    AtlasSmokeDeckStudy(String test){this(test,false);}
    private AtlasSmokeDeckStudy(String test,boolean nextWindow){
        check(matches(test),"invalid study");
        pair=test.equals("deck_bends");second=nextWindow;
        check(!second||pair,"invalid follow-up");
        start=test.endsWith("_first")||pair&&!second?5420:8030;
        finish=start==5420?5550:8150;
        pulse=pair||test.startsWith("deck_lag_");
        trigger=start==5420?new double[]{5430,5450,5481.5,5491.5,5506,5532}
                           :new double[]{8040,8060,8110.5,8122,8132,8140};
    }
    boolean paired(){return pair;}
    boolean nextWindow(){return pair&&!second;}
    AtlasSmokeDeckStudy following(){
        check(done&&nextWindow(),"first bend not verified");
        return new AtlasSmokeDeckStudy("deck_bends",true);
    }
    void prepare(CompoundTag entry,CompoundTag player){
        var v=new ShipRecord(entry);
        check(v.onDuty()&&v.job==ShipRecord.Job.PASSAGE&&v.course.from()==7&&v.course.to()==8&&
                v.load==0&&v.delivered==0&&
                (second?v.course.progress()>=5550&&v.course.progress()<5600:v.course.progress()<55),
                "wrong fixture origin");
        var pos=player.getList("Pos",Tag.TAG_DOUBLE);
        var f=ShipFrame.of(v.course.x(),v.course.z(),v.course.yaw());
        double x=pos.getDouble(0),z=pos.getDouble(2);
        check(f.covers(x,z,0)&&abs(pos.getDouble(1)-67)<.02,"player off deck");
        double u=f.u(x,z),w=f.v(x,z);
        int count=0;
        v.course=v.course.order(false,2,0,false);
        while(v.course.progress()<start-60){
            v.course=v.course.tick();
            check(!v.course.anchor()&&++count<22000,"unreachable sample");
            v.sailingTicks++;
        }
        check(v.course.speed()==.5&&!v.course.pilotage(),"not in cruise");
        var a=ShipFrame.of(v.course.x(),v.course.z(),v.course.yaw());
        pos.set(0,DoubleTag.valueOf(a.wx(u,w)));
        pos.set(2,DoubleTag.valueOf(a.wz(u,w)));
        entry.merge(v.write());
        check(new ShipRecord(entry).id.equals(v.id),"fixture identity");
        log("DECK_FIXTURE from=7 to=8 job=PASSAGE simulatedTicks="+count+" stagedAt="+v.course.progress()+
                " uv="+u+","+w+" measure="+start+".."+finish);
    }

    /** Sample on the server thread in FIFO order immediately before and
     * after the ordinary packet handler. Never inspect other connections. */
    void attach(ServerPlayer p,UUID id){
        var h=p.serverLevel().getServer();
        var conn=p.connection.connection;
        check(conn.isMemoryConnection()&&h.isSingleplayerOwner(p.getGameProfile())&&h.isSameThread(),"not a local owner");
        var pipe=conn.channel().pipeline();
        var where=pipe.context(conn);
        check(where!=null&&pipe.context(OBSERVER)==null,"unexpected local pipeline");
        pipe.addBefore(where.name(),OBSERVER,new ChannelInboundHandlerAdapter(){
            @Override public void channelRead(ChannelHandlerContext ctx,Object msg) throws Exception{
                if(!done&&msg instanceof ServerboundMovePlayerPacket packet&&packet.hasPosition()){
                    var m=new Move(new Vec3(packet.getX(0),packet.getY(0),packet.getZ(0)),System.nanoTime(),client);
                    h.execute(()->{try{if(!done)m.before(p,id);}catch(RuntimeException ex){failure=ex;}});
                    ctx.fireChannelRead(msg);
                    h.execute(()->{try{if(!done)m.after(p);}catch(RuntimeException ex){failure=ex;}});
                }else ctx.fireChannelRead(msg);
            }
        });
    }
    private static double clipped(AABB box,Vec3 delta,List<VoxelShape> pieces){
        boolean zFirst=abs(delta.x)<abs(delta.z);
        Axis a=zFirst?Axis.Z:Axis.X,b=zFirst?Axis.X:Axis.Z;
        double da=zFirst?delta.z:delta.x,db=zFirst?delta.x:delta.z;
        double ca=Shapes.collide(a,box,pieces,da);
        double cb=Shapes.collide(b,box.move(zFirst?0:ca,0,zFirst?ca:0),pieces,db);
        return hypot(da-ca,db-cb);
    }
    private final class Move {
        final Vec3 target;
        final long nanos;
        final Frame c;
        Vec3 prev;
        String row;
        Move(Vec3 target,long nanos,Frame c){this.target=target;this.nanos=nanos;this.c=c;}
        void before(ServerPlayer p,UUID id){
            if(c==null||!(p.serverLevel().getEntity(id) instanceof Windship s))return;
            var v=VoyageBook.get(p.serverLevel()).find(id);
            if(v==null||v.course.progress()<start-8||v.course.progress()>finish+1)return;
            long time=p.serverLevel().getGameTime();
            long dt=prevTime==0?0:time-prevTime;
            double ms=prevPacket==0?0:(nanos-prevPacket)*1e-6;
            prevTime=time;prevPacket=nanos;
            prev=p.position();
            var d=target.subtract(prev);
            var box=p.getBoundingBox();
            var f=s.frame();
            var parts=s.getParts();
            // Identify by physical centre rather than relying on an index.
            var keel=new ArrayList<VoxelShape>();
            var other=new ArrayList<VoxelShape>();
            double clear=99;
            for(var part:parts){
                var b=part.getBoundingBox();
                if(!part.canBeCollidedWith()||b.maxY<=box.minY+.001||b.minY>=box.maxY)continue;
                var middle=b.getCenter();
                if(hypot(f.u(middle.x,middle.z),f.v(middle.x,middle.z)+8)<.86){
                    keel.add(Shapes.create(b));
                    var go=box.move(d);
                    clear=min(clear,max(max(go.minX-b.maxX,b.minX-go.maxX),max(go.minZ-b.maxZ,b.minZ-go.maxZ)));
                }else other.add(Shapes.create(b));
            }
            check(!keel.isEmpty(),"missing helm collider");
            double wheel=clipped(box,d,keel);
            double rest=clipped(box,d,other);
            double all=clipped(box,d,p.level().getEntityCollisions(p,box.expandTowards(d)));
            double lead=hypot(c.body.x()-f.x(),c.body.z()-f.z());
            double turn=IEEEremainder(s.getYRot()-c.yaw,360);
            rows++;
            if(all>.001)allHits++;
            if(wheel>.001)wheelHits++;
            if(rest>.001)otherHits++;
            if(all>.25)warnings++;
            maxLead=max(maxLead,lead);minClear=min(minClear,clear);
            maxGap=max(maxGap,ms);maxTurn=max(maxTurn,abs(turn));
            row=String.format(Locale.ROOT,
                "DECK_POS m=%.3f t=%d dt=%d gapMs=%.2f cTick=%d stable=%s sYaw=%.3f cYaw=%.3f angle=%.3f lead=%.3f "+
                "sUV=%.3f,%.3f pUV=%.3f,%.3f cUV=%.3f,%.3f sSpeed=%.3f cSpeed=%.3f packetStep=%.3f cStep=%.3f "+
                "dx=%.3f dz=%.3f wheelGap=%.3f wheelClip=%.3f otherClip=%.3f allClip=%.3f wrongRisk=%s",
                v.course.progress(),time,dt,ms,c.tick,c.held,s.getYRot(),c.yaw,turn,lead,
                f.u(prev.x,prev.z),f.v(prev.x,prev.z),f.u(target.x,target.z),f.v(target.x,target.z),c.u,c.v,
                v.course.speed(),c.speed,d.horizontalDistance(),c.step,d.x,d.z,clear,wheel,rest,all,all>.25);
        }
        void after(ServerPlayer p){
            if(row==null)return;
            double residual=p.position().distanceTo(target);
            double accepted=p.position().distanceTo(prev);
            if(residual<.001)acknowledged++;
            trace.add(row+String.format(Locale.ROOT," acceptedStep=%.3f residual=%.3f collision=%s",accepted,residual,p.horizontalCollision));
        }
    }
    void sample(ServerPlayer p,Windship ship,ShipRecord v){
        if(failure!=null)throw failure;
        along=v.course.progress();
        if(along>=start&&along<=finish){
            check(ship.aboard(p)&&abs(p.getY()-67)<.02&&!p.isInWaterOrBubble(),"server feet lost");
            ticks++;
        }
    }
    boolean client(Minecraft mc,UUID id,BiPredicate<Minecraft,String> photo){
        var p=mc.player;
        Windship s=null;
        for(var e:mc.level.entitiesForRendering())if(e instanceof Windship w&&w.getUUID().equals(id))s=w;
        if(s==null)return false;
        var f=s.frame();
        double u=f.u(p.getX(),p.getZ()),v=f.v(p.getX(),p.getZ());
        double step=lastFeet==null?0:p.position().distanceTo(lastFeet);
        double speed=lastFrame==null?0:hypot(f.x()-lastFrame.x(),f.z()-lastFrame.z());
        lastFeet=p.position();lastFrame=f;
        client=new Frame(p.tickCount,f,s.getYRot(),u,v,step,speed,stage==2);
        mc.options.keyShift.setDown(false);
        check(p.onGround()&&s.aboard(p)&&abs(p.getY()-67)<.02&&!p.isPassenger(),"lost local deck");
        if(stage<2){
            // Reach the aisle first, then walk aft. Release W early to coast to rest.
            var vel=p.getDeltaMovement();
            double x=p.getX()+vel.x/(1-.546),z=p.getZ()+vel.z/(1-.546);
            double dx=f.wx(U,stage==0?0:V)-x,dz=f.wz(U,stage==0?0:V)-z;
            double dist=hypot(dx,dz);
            if(dist<.055){
                if(++age>=8){
                    log("DECK_WALK stage="+stage+" m="+along+" u="+u+" v="+v);
                    if(++stage==2){anchorU=u;anchorV=v;} age=0;
                }
            }else{
                age=0;
                float yaw=(float)toDegrees(atan2(-dx,dz));
                p.setYRot(yaw);p.setYHeadRot(yaw);p.setXRot(5);
                mc.options.keyShift.setDown(dist<.8);
                mc.options.keyUp.setDown(true);
            }
            check(along<start+8,"late walk to helm u="+u+" v="+v);
            return false;
        }
        if(along>=start){
            stable++;
            maxDrift=max(maxDrift,hypot(u-anchorU,v-anchorV));
            peakBatch=max(peakBatch,s.packetPeak());
            if(pulse){
                check(s.level().isClientSide&&s.missedDeckFrames()==0&&speed<.821,"client body discontinuity");
                if(held!=null){
                    check(held==s&&!s.canUpdate()&&anchor.equals(f),"client hull moved on held tick");
                    if(--left==0){
                        held.canUpdate(true);held=null;
                        log("DECK_RESUME n="+next+" m="+along+" clientTick="+p.tickCount);
                        next++;
                    }
                }else if(next<trigger.length&&along>=trigger[next]){
                    check(s.canUpdate()&&along-trigger[next]<2,"missed probe");
                    anchor=f;left=SPAN[next];
                    held=s;
                    held.canUpdate(false);
                    log("DECK_HOLD n="+next+" m="+along+" frames="+left+" clientTick="+p.tickCount);
                }
            }
        }
        return along>=finish+2&&photo.test(mc,"stern"+start);
    }
    void verify(ServerPlayer p){
        done=true;
        p.connection.connection.channel().pipeline().remove(OBSERVER);
        trace.forEach(AtlasSmoke::log);
        if(failure!=null)throw failure;
        boolean pass=rows>180&&ticks>=230&&stable>=220&&trace.size()==rows&&acknowledged>180&&
                (!pulse||next==trigger.length&&held==null&&peakBatch>=2)&&
                (!pair||warnings==0&&acknowledged==rows&&maxLead>1.45&&peakBatch>=3)&&
                abs(anchorU-U)<.08&&abs(anchorV-V)<.08&&maxDrift<.25;
        log("DECK_RESULT pass="+pass+" window="+start+".."+finish+" ticks="+ticks+" stable="+stable+
                " uv="+anchorU+","+anchorV+" drift="+maxDrift+" packets="+rows+" applied="+acknowledged+
                " maxGapMs="+maxGap+" maxLead="+maxLead+" maxTurn="+maxTurn+" minWheelGap="+minClear+
                " allHits="+allHits+" helmHits="+wheelHits+" otherHits="+otherHits+" predictedWarnings="+warnings+
                " pulses="+next+" peakBatch="+peakBatch);
        check(pass,"insufficient instrumented movement");
    }
}
