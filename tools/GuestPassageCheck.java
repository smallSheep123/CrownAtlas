package cn.crownatlas;

import static java.lang.Math.*;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;

public final class GuestPassageCheck {
    // Use the walking kit. The larger opened sail is only visible at the stall.
    private final GuestRoute route;
    private final double halfWidth,radius;
    private GuestPassageCheck(GuestRoute route){
        this.route=route;
        boolean north=route==GuestRoute.SAILMAKER;
        halfWidth=(north?8.13*GuestRoute.NORTH_WIDTH:8*.909)/16;
        radius=north?hypot(5.07*GuestRoute.NORTH_WIDTH,5.53*.984)/16:hypot(3.71*.909,8.19*.92)/16;
    }
    private static void check(boolean ok,String why){if(!ok)throw new AssertionError(why);}
    private final double[] gap={99,99,99,99,99,99,99,99,99};
    private final String[] where=new String[gap.length];
    private double body=99,post=99,crew=99;
    private int ticks,claims,watches;
    private static GuestPresence restored(GuestPresence p){return GuestPresence.read(p.write());}
    private void duplicate(){
        var realBoat=new UUID(1,1);var other=new UUID(2,2);
        var lead=new Object();var second=new Object();
        var v=new GuestPresence();
        long t=1400;
        for(int crossing=0;crossing<120;crossing++){
            int from=v.city(),to=13-from;
            long run=1+crossing;
            check(!v.offer(second,other,to,from,true,t,0),"duplicated on opposite shore");
            if(from==7){
                check(!v.offer(second,other,from,8,true,t,0),"wrong ship at multi-route berth");
                check(!v.offer(second,other,from,to,false,t,0),"unconfirmed return");
            }
            check(v.offer(lead,realBoat,from,to,true,t,0),"no traveller at expected port");
            check(!v.offer(second,other,from,to,true,t,0),"two queue slots");
            check(!v.cast(lead,realBoat,run,from,to,false),"booked ashore");
            check(v.cast(lead,realBoat,run,from,to,true),"lost boarding");
            check(!v.resume(second,realBoat,run,from,to),"double spawn");
            v.detach(second);check(v.occupied(),"stale detach");
            for(int i=0;i<20;i++){
                v.detach(lead);
                if((i&1)==0)v=restored(v);
                check(!v.offer(second,other,from,to,true,t,0),"second hull stole an unloaded guest");
                check(!v.resume(second,other,run,from,to),"wrong hull");
                check(!v.resume(second,realBoat,run+1,from,to),"stale serial");
                check(v.resume(lead,realBoat,run,from,to),"resume");
                check(!v.resume(second,realBoat,run,from,to),"double resume");
                claims++;
            }
            t+=15200;
            check(!v.land(lead,to,t,t/24000,false)&&v.city()==from,"unearned arrival");
            check(!v.land(second,to,t,t/24000,true),"wrong owner arrival");
            check(v.land(lead,to,t,t/24000,true),"landing");
            check(!v.offer(second,other,to,from,true,t,0),"second body while on pier");
            v.detach(lead);v=restored(v);
            check(v.city()==to&&v.arrivedDay()==t/24000&&v.arrivedTick()==t,"date lost");
            check(!v.offer(second,other,to,from,true,t+4799,4800),"no stay");
            check(!v.offer(second,other,from,to,true,t+990009,0),"teleported home on cooldown");
            t+=4800;
        }
        check(v.offer(lead,realBoat,6,7,true,t,0)&&v.cast(lead,realBoat,122,6,7,true),"last voyage");
        v.abandon(realBoat,121);check(v.sailing(),"stale cancellation");
        v.abandon(realBoat,122);check(!v.sailing()&&!v.occupied()&&v.city()==6,"abandon");
        check(GuestPresence.read(new CompoundTag())==null,"corrupt visit accepted");
    }
    private void book(){
        var ledger=new VoyageBook();
        var a=new ShipRecord(6);
        var b=new ShipRecord(6);
        var client=new UUID(19,4);
        check(ledger.offer(a)&&ledger.bookPassage(a,client,ShipRecord.Job.PASSAGE,7),"initial booking");
        a.stage=ShipRecord.Stage.SAILING;
        a.course=a.course.order(false,2,0,false);
        while(a.course.progress()<260)a.course=a.course.tick();
        check(ledger.offer(b)&&ledger.occupied(7,b),"parallel free hull not blocked by reservation");
        check(!ledger.bookPassage(b,new UUID(67,3),ShipRecord.Job.HAND,7),"stolen destination");
        var presence=new GuestPresence();
        var token=new Object();
        check(presence.offer(token,a.id,6,7,true,0,0),"shore offer");
        check(presence.cast(token,a.id,a.run,6,7,true),"physical gate");
        while(!a.course.arrived())a.course=a.course.tick();
        a.stage=ShipRecord.Stage.ARRIVAL;
        check(presence.land(token,7,13456,4,true),"land at 7");
        check(ledger.settle(a,client)&&ledger.coins(client)==3,"fare changed");
        var clean=VoyageBook.read(ledger.save(new CompoundTag()));
        var reverse=new ShipRecord(7);
        check(clean.offer(reverse)&&clean.bookPassage(reverse,client,ShipRecord.Job.HAND,6),"stay blocked player");
        presence.detach(token);
        check(!presence.offer(token,reverse.id,7,6,true,13457,4800),"forged immediate return");
        check(clean.coins(client)==3,"extra fare");
        // A return seat cannot be inferred from a one-way or a foreign route tag.
        var saved=reverse.write();
        saved.putInt("saltPassenger",112+(104<<8));
        check(!new ShipRecord(saved).crew.guest.seated(),"outward ticket reused");
        saved.remove("saltPassenger");saved.putInt("twinPassenger",112+(104<<8));
        check(new ShipRecord(saved).write().equals(saved),"home seat not saved");
        var amber=new ShipRecord(7);amber.commission(client,ShipRecord.Job.HAND,8);
        var wrong=amber.write();wrong.putInt("twinPassenger",112+(104<<8));
        check(!new ShipRecord(wrong).crew.guest.seated(),"wrong destination accepted guest");
    }
    private static double box(double x,double z,double w){return hypot(max(0,abs(x)-w),max(0,abs(z)-w));}
    private void walk(int from,boolean showers,int flank){
        int to=route.other(from),mirror=from==route.home?1:-1;
        var c=VesselCourse.start(from,to);
        double length=SailingLane.between(from,to).length();
        int berth=0;
        double finalRemaining=0;
        var watch=new ShipWatch();
        var guest=new GuestWalk();
        guest.berth(to);
        double[] x=new double[16],z=new double[16];
        for(int t=0;t<120000;t++){
            if(t==205)c=c.order(false,2,0,false);
            if(t>=205&&!c.arrived())c=c.tick();
            boolean arrived=c.arrived();
            finalRemaining=length-c.progress();
            if(arrived&&berth++>=190)break;
            var f=ShipFrame.of(c.x(),c.z(),c.yaw());
            var drill=t>3000&&t<3430;
            watch.clearVisitors();
            if(guest.aboard())watch.avoid(guest.u()*mirror,guest.v());
            watch.flank(drill?flank:0);
            watch.tick(t>=205&&!arrived,false,false,drill,showers,false,
                    length-c.progress()<=210?to:from,t<205?0:2,c.progress(),length);
            guest.clear();
            for(int i=0;i<4;i++)guest.avoid(mirror*watch.hand(i).u(),watch.hand(i).v());
            guest.tick(t<205,arrived,false,t<205||arrived,false,false,showers,
                    !arrived&&length-c.progress()<60,drill?flank*mirror:0);
            double u=guest.u()*mirror,v=guest.v();
            for(int i=0;i<4;i++)crew=min(crew,hypot(u-watch.hand(i).u(),v-watch.hand(i).v()));
            x[t&15]=f.wx(u,v);z[t&15]=f.wz(u,v);
            for(int lag=0;lag<gap.length&&lag<=t;lag++){
                int index=(t-lag)&15;
                double a=f.u(x[index],z[index]),b=f.v(x[index],z[index]);
                for(int i=0;i<6;i++){
                    double dx=a-ShipFrame.crateX(i),dz=b-ShipFrame.crateZ(i);
                    double open=box(dx,dz,.49)-radius;
                    if(open<gap[lag]){
                        gap[lag]=open;
                        where[lag]="port="+from+" crate="+i+" u="+u+" v="+v+" apparent="+a+","+b+" m="+c.progress()+" remain="+(length-c.progress());
                    }
                    if(lag==0){
                        double side=.49*(abs(f.c())+abs(f.s()));
                        body=min(body,box(dx*f.c()-dz*f.s(),dx*f.s()+dz*f.c(),side+.30));
                    }
                    watches++;
                }
            }
            if(abs(abs(u)-4.38)<.4)post=min(post,1.495-abs(v)-halfWidth);
            ticks++;
        }
        System.out.println("TRAVEL_FINAL from="+from+" weather="+showers+" side="+flank+" berthAge="+berth+
            " remain="+finalRemaining+" phase="+guest.phase()+" u="+guest.u()+" v="+guest.v()+" searches="+guest.searches());
        check(guest.phase()==GuestWalk.Phase.LANDED,"landing path blocked");
        check(guest.searches()<210,"repeated grid obstruction");
    }
    public static void main(String[] args){
        for(var r:GuestRoute.values())verify(r);
    }
    private static void verify(GuestRoute r){
        var test=new GuestPassageCheck(r);
        if(r==GuestRoute.CHANDLER){test.duplicate();test.book();}
        for(int from=r.home;from<=r.market;from++)for(boolean rain:new boolean[]{false,true})
            for(int side:new int[]{-1,1})test.walk(from,rain,side);
        System.out.printf(java.util.Locale.ROOT,"TRAVEL_VISIT ticks=%d checks=%d reloads=%d body=%.4f peer=%.4f railShoulder=%.4f caseRadius=%.4f%n",
                test.ticks,test.watches,test.claims,test.body,test.crew,test.post,test.radius);
        for(int lag=0;lag<test.gap.length;lag++)
            System.out.printf(java.util.Locale.ROOT,"LAG tick=%d envelopeClearance=%.4f %s%n",lag,test.gap[lag],test.where[lag]);
        check(test.body>0&&test.crew>=.9&&test.post>0,"real collision");
        for(double delta:test.gap)check(delta>.20,"insufficient case clearance");
    }
}
