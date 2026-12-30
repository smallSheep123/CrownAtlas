package cn.crownatlas;

import java.util.UUID;
import java.util.function.BiPredicate;
import net.minecraft.client.Minecraft;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.DoubleTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.AtlasSmoke.*;
import static java.lang.Math.*;

/** Endpoint regression only. This builds a fixture from signed, departed
 * save tags, never from a live actor. Kept out of all release source sets. */
final class AtlasSmokeArrival {
    static int destination(String name){
        return switch(name){
            case "arrival_4" -> 4;
            case "arrival_5" -> 5;
            case "arrival_6","crew_landing","haul_landing" -> 6;
            case "arrival_7" -> 7;
            case "arrival_8" -> 8;
            default -> 0;
        };
    }
    static int origin(int to){
        return switch(to){
            case 4 -> 5;
            case 5 -> 4;
            case 6,8 -> 7;
            case 7 -> 8;
            default -> throw new IllegalArgumentException("no arrival service");
        };
    }
    private final int from,to;
    private UUID hull;
    private double remaining;
    private double serverStep,clientStep;
    private Vec3 lastClient,lastServer;
    private boolean crossed,moving,closed,opened;
    private double crossingOffset;
    private int prepareTicks,shore,walkTicks;
    private volatile boolean landed,paid;
    private volatile SailOrder order;
    private int wage;
    private long purse;

    private final boolean assisted;
    private final boolean ceded;
    private final AtlasSmokeHaulLanding haul;
    AtlasSmokeArrival(int to){this(to,false);}
    AtlasSmokeArrival(int to,boolean assisted){this(to,assisted,null);}
    AtlasSmokeArrival(int to,boolean assisted,AtlasSmokeHaulLanding haul){
        this(origin(to),to,assisted,haul);
    }
    AtlasSmokeArrival(int from,int to,boolean assisted,AtlasSmokeHaulLanding haul){
        this(from,to,assisted,haul,false);
    }
    AtlasSmokeArrival(int from,int to,boolean assisted,AtlasSmokeHaulLanding haul,boolean ceded){
        this.to=to;this.from=from;this.assisted=assisted;this.haul=haul;this.ceded=ceded;
    }

    static void gates(Level level,int port,boolean open){
        var gate=SeaBerth.gate(port);
        for(int i=-1;i<=1;i++){
            var at=gate.offset(0,0,i);
            var state=level.getBlockState(at);
            check(state.is(Blocks.SPRUCE_FENCE_GATE)&&state.getValue(BlockStateProperties.OPEN)==open,
                    "gate mismatch port="+port+" expectedOpen="+open+" at="+at+" state="+state);
        }
    }

    // Validation, path handling and world identity belong to AtlasSmokeRejoin.
    // Preserve the original crew, earnings, cargo, deck coordinates and UUID.
    void prepare(CompoundTag entry,CompoundTag player){
        var v=new ShipRecord(entry);
        check(v.onDuty()&&v.job==ShipRecord.Job.HAND&&v.course.from()==from&&v.course.to()==to&&
                v.load==(ceded?0:1)&&v.delivered==0&&
                (ceded?v.raidState==4&&v.course.progress()>OffingCourse.station(from,to):v.course.progress()<(assisted?130:55))&&
                v.assist.pay()==(assisted?1:0),"wrong fixture origin");
        hull=v.id;
        var pos=player.getList("Pos",Tag.TAG_DOUBLE);
        var f=ShipFrame.of(v.course.x(),v.course.z(),v.course.yaw());
        double x=pos.getDouble(0),z=pos.getDouble(2);
        check(f.covers(x,z,0)&&abs(pos.getDouble(1)-67)<.02,"fixture player not on deck");
        double u=f.u(x,z),w=f.v(x,z);
        v.course=v.course.order(false,2,0,false);
        while(v.remaining()>44){
            v.course=v.course.tick();
            check(!v.course.anchor()&&++prepareTicks<120000,"fixture cannot reach berth");
            v.sailingTicks++;
        }
        remaining=v.remaining();
        check(remaining>43&&v.course.speed()<0&&v.course.pilotage(),"fixture must be in final approach");
        var a=ShipFrame.of(v.course.x(),v.course.z(),v.course.yaw());
        pos.set(0,DoubleTag.valueOf(a.wx(u,w)));
        pos.set(2,DoubleTag.valueOf(a.wz(u,w)));
        if(haul==null)entry.merge(v.write());
        else haul.stage(entry,v);
        var again=new ShipRecord(entry);
        check(again.id.equals(hull)&&again.assist.pay()==(assisted?1:0),"fixture roundtrip failed");
        log("ARRIVAL_FIXTURE endpointOnly=true from="+from+" to="+to+" simulated="+prepareTicks+
                " remaining="+remaining+" u="+u+" v="+w+" ship="+hull);
    }

    boolean paid(){return paid;}
    private void track(ServerPlayer p){
        if(lastServer!=null)serverStep=max(serverStep,p.position().subtract(lastServer).horizontalDistance());
        lastServer=p.position();
        check(p.getY()>65.94&&!p.isInWaterOrBubble()&&!p.isPassenger()&&!p.getAbilities().flying&&
                !p.serverLevel().getBlockCollisions(p,p.getBoundingBox().deflate(.015)).iterator().hasNext(),
                "invalid exit at "+p.position());
        var gate=SeaBerth.gate(to);
        if(p.blockPosition().getX()==gate.getX()&&p.blockPosition().getY()==gate.getY()&&
                p.onGround()&&p.getBlockStateOn().is(Blocks.STRIPPED_SPRUCE_LOG)){
            double offset=p.getZ()-gate.getZ()-.5;
            gates(p.serverLevel(),to,true);
            check(abs(offset)>=.55&&abs(offset)<=.75&&!p.horizontalCollision,"pier clearance failed "+p.position());
            if(!crossed)log("ARRIVAL_GATE to="+to+" offset="+offset+" open=3 collision=false");
            crossingOffset=offset;
            crossed=true;
        }
    }
    void sample(ServerPlayer p,Windship ship,ShipRecord v,VoyageBook book,long money){
        check(hull.equals(ship.getUUID())&&v.id.equals(hull),"changed hull on final approach");
        track(p);
        if(haul!=null&&haul.sample(p,ship,v,book)){
            wage=7;purse=money+wage;paid=true;
        }
        if(paid){
            check(v.free()&&v.port()==to&&book.coins(p.getUUID())==purse,"settled voyage changed");
            return;
        }
        check(v.owns(p)&&v.job==ShipRecord.Job.HAND&&v.course.to()==to&&book.coins(p.getUUID())==money&&
                (ceded?v.load+v.delivered==0&&v.raidState==4&&book.completed(p.getUUID())==1:v.load+v.delivered==1)&&
                v.course.from()==from,"manifest changed on approach");
        if(v.onDuty()){
            if(v.course.speed()<0&&v.remaining()<remaining-8)moving=true;
            if(v.remaining()<12&&v.remaining()>3){
                gates(p.serverLevel(),to,false);
                closed=true;
            }
            return;
        }
        check(moving&&v.stage==ShipRecord.Stage.ARRIVAL&&v.course.arrived()&&v.port()==to&&
                v.remaining()<.00001&&ship.aboard(p),"no physical arrival "+v.course);
        gates(p.serverLevel(),to,true);
        opened=true;landed=true;
        var cmd=order;
        if(cmd==null)return;
        var before=v.revision;
        int due=v.wage();
        Voyages.order(p,ship,cmd,before,false);
        check(v.revision==before+1,"order refused on landing "+cmd);
        if(cmd==SailOrder.UNLOAD)check(v.load==0&&v.delivered==1,"wrong unload");
        if(cmd==SailOrder.SETTLE){
            wage=due;
            purse=money+wage;
            var settled=v.revision;
            Voyages.order(p,ship,cmd,before,false);
            Voyages.order(p,ship,cmd,settled,false);
            check(v.free()&&v.revision==settled&&wage==(ceded?4:assisted?8:7)&&v.assist.pay()==0&&
                    book.coins(p.getUUID())==purse,"duplicate payment or wrong watch wages");
            if(ceded)check(book.completed(p.getUUID())==2&&purse==8,"wrong post-raid earnings");
            paid=true;
        }
        log("ARRIVAL_ORDER to="+to+" cmd="+cmd+" wage="+wage+" coins="+book.coins(p.getUUID()));
        order=null;
    }
    private int stage;
    boolean client(Minecraft mc,BiPredicate<Minecraft,String> photo){
        var p=mc.player;
        if(lastClient!=null)clientStep=max(clientStep,p.position().subtract(lastClient).horizontalDistance());
        lastClient=p.position();
        check(!p.isInWaterOrBubble()&&p.getY()>65.94&&!p.isPassenger()&&!p.getAbilities().flying,
                "client fell during arrival "+p.position());
        if(order!=null)return false;
        var gate=SeaBerth.gate(to);
        float yaw=-SailingLane.gangway(to).yaw();
        p.setYRot(yaw);p.setYHeadRot(yaw);p.setXRot(9);
        if(!landed)return false;
        Windship ship=null;
        for(var e:mc.level.entitiesForRendering())if(e instanceof Windship w&&w.getUUID().equals(hull))ship=w;
        if(ship==null||!ship.mooring())return false;
        var state=mc.level.getBlockState(gate);
        if(!state.is(Blocks.SPRUCE_FENCE_GATE)||!state.getValue(BlockStateProperties.OPEN))return false;
        gates(mc.level,to,true);
        if(haul!=null&&stage==0){
            if(haul.landing(mc,photo))stage=2;
            return false;
        }
        if(stage==0){
            if(p.onGround()&&ship.aboard(p)&&photo.test(mc,"moored")){
                if(ceded)check(ship.cargo()==0&&ship.parcelMask()==1,"private salt missing at port");
                else order=SailOrder.UNLOAD;
                stage++;
            }
        }else if(stage==1){
            if(ship.cargo()==0){order=SailOrder.SETTLE;stage++;}
        }else if(stage==2&&paid){
            // Intentionally cross off centre on both sides of the wider opening.
            // A path which only clears the centre line does not qualify.
            double side=yaw<0?1:-1;
            double along=side*(p.getX()-gate.getX()-.5);
            double dz=gate.getZ()+.5+side*.65-p.getZ();
            if(walkTicks++%20==0)log("ARRIVAL_EXIT to="+to+" feet="+p.position()+
                    " along="+along+" dz="+dz+" collision="+p.horizontalCollision);
            check(walkTicks<175,"could not walk through gate "+to+" feet="+p.position());
            check(!p.horizontalCollision,"clipped a pier post "+p.position());
            if(along<8){
                double dx=side*max(.85,min(2,8-along));
                float heading=(float)toDegrees(atan2(-dx,dz));
                p.setYRot(heading);p.setYHeadRot(heading);
                mc.options.keyUp.setDown(true);
            }else stage++;
        }else if(stage==3&&++shore>=20&&p.onGround()&&!ship.aboard(p)){
            p.setYRot(-yaw);p.setYHeadRot(-yaw);p.setXRot(-8);
            if(shore>=28)return photo.test(mc,"ashore");
        }
        return false;
    }
    void verify(ServerPlayer p,Windship w){
        if(haul!=null)haul.verify(p);
        boolean pass=landed&&paid&&stage==3&&moving&&crossed&&closed&&opened&&p.onGround()&&!w.aboard(p)&&
                abs(p.getY()-66)<.05&&clientStep<1.55&&w.cargo()==0&&w.mooring();
        log("ARRIVAL_END pass="+pass+" endpointOnly=true from="+from+" to="+to+" crossed="+crossed+
                " offset="+crossingOffset+" closed3="+closed+" opened3="+opened+
                " wage="+wage+" clientStep="+clientStep+" serverStep="+serverStep+" feet="+p.position());
        check(pass,"partial landing");
    }
}
