package cn.crownatlas;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.Map;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.ChandlerWay.*;
import static cn.crownatlas.GuestRoute.*;
import static java.lang.Math.*;

/** Independent northern and southern visits, no Minecraft server or client. */
public final class SailmakerCheck {
    private static int records,claims,walked,refunds,waiting;
    private static double clearance=999;
    private static void require(boolean ok,String why){if(!ok)throw new AssertionError(why);}
    private static VoyageBook round(VoyageBook b)throws Exception{
        var bytes=new ByteArrayOutputStream();
        NbtIo.writeCompressed(b.save(new CompoundTag()),bytes);
        VoyageBook decoded=VoyageBook.read(NbtIo.readCompressed(new ByteArrayInputStream(bytes.toByteArray())));
        require(!decoded.locked()&&decoded.visitor!=null&&decoded.sailmaker!=null,"failed to restore both visits");
        records++;
        return decoded;
    }
    private static void attach(ShipRecord s,GuestPresence p,GuestWalk w)throws Exception{
        for(var e:Map.<String,Object>of("path",w,"origin",s.course.from(),"owner",p).entrySet()){
            var field=ShipGuest.class.getDeclaredField(e.getKey());
            field.setAccessible(true);field.set(s.crew.guest,e.getValue());
        }
    }
    private static void pairs()throws Exception{
        int served=0;
        for(int i=4;i<=8;i++)for(int j=4;j<=8;j++){
            if(SailingLane.between(i,j)==null)continue;
            var owner=new VoyageBook().guest(i);
            require((owner!=null&&owner.route.serves(i,j))==(i!=8&&j!=8),"wrong passenger service");
            served++;
        }
        require(served==6,"wrong routes");
        for(var route:values()){
            var owner=new GuestPresence(route);
            Object a=new Object(),b=new Object();
            UUID ship=new UUID(31,route.home),duplicate=new UUID(33,route.market);
            for(int i=0;i<84;i++){
                long now=i*51000L+1520;
                int from=owner.city(),to=route.other(from);
                if(from==route.market)require(!owner.offer(a,ship,from,to,false,now,0),"free return");
                require(owner.offer(a,ship,from,to,true,now,24000),"not offered");
                require(!owner.offer(b,duplicate,from,to,true,now,0),"two ships");
                require(!owner.cast(a,ship,i+1,from,to,false),"walked into sea");
                require(owner.cast(a,ship,i+1,from,to,true),"no deck");
                owner=GuestPresence.read(owner.write(),route);
                require(owner!=null&&owner.sailing()&&!owner.resume(b,duplicate,i+1,from,to)&&
                        owner.resume(a,ship,i+1,from,to)&&!owner.resume(b,ship,i+1,from,to),"second owner");
                require(!owner.land(a,to,now,now/24000,false),"offshore arrival");
                require(owner.land(a,to,now,now/24000,true),"not recorded");
                owner.detach(a);
                require(!owner.offer(a,ship,to,from,true,now+23999,24000),"too early");
                require(GuestPresence.read(owner.write(),route==SAILMAKER?CHANDLER:SAILMAKER)==null,"other coast");
                claims++;
            }
        }
    }
    private static void overlap()throws Exception{
        var b=new VoyageBook();
        var n=new ShipRecord(4);var s=new ShipRecord(6);
        UUID traveller=new UUID(123,456),other=new UUID(654,321);
        require(b.offer(s)&&b.offer(n),"cannot share sea");
        require(b.bookPassage(s,traveller,ShipRecord.Job.PASSAGE,7)&&
                !b.bookPassage(n,traveller,ShipRecord.Job.HAND,5)&&
                b.bookPassage(n,other,ShipRecord.Job.HAND,5),"customer conflict");
        for(var ship:new ShipRecord[]{s,n}){
            var owner=b.guest(ship.port());
            var route=owner.route;
            var walk=new GuestWalk();
            for(int i=0;i<160;i++)walk.tick(true,false,false,true,false,false,false,false,0);
            require(walk.aboard()&&owner.offer(ship.crew.guest,ship.id,route.home,route.market,true,600,0),"not aboard");
            attach(ship,owner,walk);
            ship.stage=ShipRecord.Stage.SAILING;
            ship.course=ship.course.order(false,2,0,false);
            while(ship.course.progress()<250)ship.course=ship.course.tick();
            require(owner.cast(ship.crew.guest,ship.id,ship.run,route.home,route.market,true),"not assigned");
            require(ship.write().contains(route.seat(route.home))&&!ship.write().contains(route.seat(route.market)),"seat tag");
        }
        var copy=round(b);
        require(copy.coins(traveller)==3&&copy.coins(other)==6,"guest changed pay");
        for(var vessel:new ShipRecord[]{s,n}){
            var restored=copy.find(vessel.id);
            var owner=copy.guest(restored.port());
            require(restored.crew.guest.seated()&&owner.sailing()&&owner.recover(restored.crew.guest,restored),
                    "missing seat after restart");
            require(!owner.recover(new Object(),restored),"cloned the same passenger");
            require(!copy.guest(vessel==n?6:4).recover(new Object(),restored),"cross-claimed passenger");
        }
        var legacy=b.save(new CompoundTag());
        legacy.remove(GuestPresence.NORTH_KEY);
        var old=VoyageBook.read(legacy);
        require(old.visitor.sailing()&&old.sailmaker.city()==4&&!old.sailmaker.sailing(),"legacy migration");
        legacy.put(GuestPresence.NORTH_KEY,legacy.getCompound(GuestPresence.KEY).copy());
        var bad=VoyageBook.read(legacy);
        require(bad.sailmaker==null&&!bad.locked()&&bad.visitor.sailing()&&bad.coins(traveller)==3,"damaged northern appearance");
    }
    private static void refunds()throws Exception{
        var b=new VoyageBook();var s=new ShipRecord(5);var customer=new UUID(11,8);
        var t=new CompoundTag();t.putInt("city",5);t.putLong("date",0);t.putLong("landed",1);
        var owner=b.sailmaker=GuestPresence.read(t,SAILMAKER);
        var w=GuestWalk.embark(-13,1);
        require(b.offer(s)&&b.bookPassage(s,customer,ShipRecord.Job.PASSAGE,4),"return ticket");
        require(owner.offer(s.crew.guest,s.id,5,4,true,25000,24000),"return inspection");
        attach(s,owner,w);
        while(!w.aboard()){
            s.crew.guest.remember(s);
            var copy=round(b);var ramp=copy.sailmaker.ramp;var trip=copy.find(s.id);
            require(ramp!=null&&ramp.matches(trip)&&ramp.lane()==1,"ramp forgotten");
            var pose=SailingLane.berth(5);var frame=ShipFrame.of(pose.x(),pose.z(),pose.yaw());
            var foot=ramp.position();
            require(abs(frame.u(foot.x,foot.z)+w.u())<.001&&abs(frame.v(foot.x,foot.z)-w.v())<.001,"wrong side");
            require(copy.cancel(trip,customer)&&!copy.cancel(trip,customer)&&copy.coins(customer)==6,"double refund");
            var closed=round(copy);
            if(w.u()<=-5.5)require(closed.sailmaker.visit!=null&&closed.sailmaker.visit.way.feet.equals(foot),"jumped outside gate");
            else require(closed.sailmaker.ramp!=null&&closed.sailmaker.ramp.resume(trip).phase()==GuestWalk.Phase.MISSED,"stale booking");
            require(closed.visitor.city()==6&&!closed.visitor.occupied(),"released wrong passenger");
            w.tick(true,false,false,true,false,false,false,false,0);
            require(++refunds<120,"never boarded");
        }
        s.crew.guest.remember(s);
        require(round(b).find(s.id).crew.guest.seated(),"missing return seat");
    }
    private static void route(boolean missed,int hour,boolean wet,boolean signed){
        var h=HarbourPlan.ALL[5];
        var pose=SailingLane.berth(5);var f=ShipFrame.of(pose.x(),pose.z(),pose.yaw());
        var way=new ChandlerWay(SAILMAKER,new Vec3(f.wx(5.65,missed?1:-1),67,f.wz(5.65,missed?1:-1)),missed);
        boolean inside=false,looked=false;
        int work=0;
        for(int tick=0;tick<4500&&!way.ready();tick++){
            boolean dry=!wet&&(hour<12500||hour>=23000);
            boolean due=inside&&work++>=120;
            if(!way.near(way.feet)||way.advance(due,dry,signed,true)){
                Vec3 d=centre(SAILMAKER,way.leg()).subtract(way.feet);
                way.feet=way.feet.add(d.normalize().scale(min(.0756,d.length())));
                if(way.node()==way.leg()&&(way.node()==ON||way.node()==OFF))
                    way.feet=new Vec3(way.feet.x,GuestWalk.height(f.u(way.feet.x,way.feet.z)),way.feet.z);
                walked++;
            }
            var tag=way.write();
            way=ChandlerWay.read(tag,SAILMAKER);
            require(way!=null&&way.write().equals(tag)&&ChandlerWay.read(tag,CHANDLER)==null,"bad northern foot "+tag);
            String voice=way.returning()?"home.":way.node()<=COUNTER?"market.":"bank.";
            require(SAILMAKER.knows(way.identity())&&!CHANDLER.knows(way.identity())&&ShipGuest.voice(way.identity()).equals(voice),"wrong speaker");
            double u=way.feet.x-h.x-.5,v=h.z+.5-way.feet.z;
            clearance=min(clearance,min(hypot(u+26,v-197),min(hypot(u+27,v-139),hypot(u+29,v-140))));
            if(v>152&&v<166)require(abs(u)<3,"missed pier");
            if(v>=141.5&&v<=142.5)require(u> -24.6,"crossed stall");
            if(way.node()==COUNTER)looked=true;
            if(way.node()==SHOP){
                inside=true;require(looked,"skipped canvas");
                if(due&&!signed&&!dry){waiting++;break;}
            }
        }
        require(inside&&way.ready()==(signed||!wet&&(hour<12500||hour>=23000)),"return timetable");
    }
    public static void main(String[] args)throws Exception{
        pairs();overlap();refunds();
        var ridge=centre(SAILMAKER,SHOP);
        require(ridge.equals(new Vec3(3616.5,67,-11677.5)),"outside North Cape ridge");
        // Captured at the inside edge of the North Cape cleat. Turning
        // here would put the half-metre scout on top of the oak post.
        var heel=new Vec3(3619.7426541269015,66,-11736.499996003864);
        var turn=new ChandlerWay(SAILMAKER,heel,false);
        require(!turn.near(heel)&&turn.near(centre(SAILMAKER,OFF)),"turned before clearing mooring post");
        require(new ChandlerWay(CHANDLER,centre(CHANDLER,OFF),false)
                .near(centre(CHANDLER,OFF).add(.243,0,0)),"changed Twinmast gangway");
        for(int i=0;i<8;i++)for(int hour:new int[]{1,6400,12499,12500,17300,22999,23000})
            route((i&1)!=0,hour,(i&2)!=0,(i&4)!=0);
        require(clearance>.79&&waiting>0,"foreman gap or idle");
        System.out.println("SAILMAKER_OK visits=56 footsteps="+walked+" waits="+waiting+" workers="+clearance+
                " legs="+claims+" binary="+records+" refunds="+refunds);
    }
}
