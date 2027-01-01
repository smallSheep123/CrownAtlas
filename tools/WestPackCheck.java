package cn.crownatlas;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.WestPack.*;
import static cn.crownatlas.WestRoute.Plan;

/** Real dispatches, campaign results, wrapped purses and route steering.
 * Ground observations are simulated here. The separate survival survey
 * checks the wide body, panniers, fork and hand interactions on site. */
public final class WestPackCheck {
    private static final UUID FIELD=new UUID(193,1),HERO=new UUID(193,2),OTHER=new UUID(193,3);
    private static int checks,streams,bad,trips;
    private static void check(boolean ok,String what){
        if(!ok)throw new AssertionError("west pack "+checks+" "+what);
        checks++;
    }
    private static CompoundTag disk(CompoundTag t)throws IOException{
        var out=new ByteArrayOutputStream();NbtIo.writeCompressed(t,out);streams++;
        return NbtIo.readCompressed(new ByteArrayInputStream(out.toByteArray()));
    }
    private static VoyageBook reload(VoyageBook b)throws IOException{
        var t=b.save(new CompoundTag());var r=VoyageBook.read(disk(t));
        check(!r.locked()&&!r.isDirty()&&t.equals(r.save(new CompoundTag())),"lost tally or nested ledger");
        return r;
    }
    private static void corrupt(VoyageBook b,Consumer<CompoundTag> edit)throws IOException{
        var t=b.save(new CompoundTag());edit.accept(t);t=disk(t);
        var r=VoyageBook.read(t);
        check(r.locked()&&!r.account(HERO)&&r.save(new CompoundTag()).equals(t),"rewrote damage "+bad);
        bad++;
    }
    private static WestCampaign field(long start,int side,boolean treaty)throws IOException{
        var f=new SandFront();var c=new WestCampaign(FIELD);
        check(f.step(start,true,0),"first muster");
        long war=start+SandFront.MUSTER;
        c.step(start+400,f);
        check(c.phase()==WestCampaign.Phase.MARCH&&!rest(c,start+400),"premature haul");
        c.step(war,f);var w=c.fight();
        check(c.phase()==WestCampaign.Phase.WAR&&quote(new VoyageBook(),c,HERO,1,war)==null,"wartime");
        if(treaty){
            f.step(war,true,0);
            check(f.wound(f.batch(),0,0)&&f.wound(f.batch(),3,0)&&
                    f.agree(SandPact.propose(f,HERO,1,war+10),HERO,2,war+50),"negotiated peace");
            c.step(war+50,f);
        }else{
            if(side!=0)check(w.updated(side==1?5:1,0,0,null,null),"one loss");
            w.advance(war+WestClash.LIMIT-1,true,false);c.step(war+WestClash.LIMIT,f);
        }
        c=WestCampaign.read(disk(c.save(new CompoundTag())));
        check(!c.locked()&&c.phase()==WestCampaign.Phase.REST&&c.fight().winner()==side&&c.fight().pact()==treaty,
                "campaign outcome "+side+" / "+treaty);
        return c;
    }
    private static void earlierReceipt(VoyageBook b,WestCampaign c,long now){
        var quiver=new WestArrows.Stock(){
            private int n=12;
            public int arrows(int i){return i==1?n:0;}
            public void remove(int i,int count){check(i==1&&count==n,"duplicate bundle");n-=count;}
        };
        int i=c.fight().winner()==2?3:0;
        var sale=WestArrows.quote(b,c,HERO,i,77,now,quiver);
        check(WestArrows.sell(b,c,HERO,i,77,now+9,quiver,sale)&&
                b.save(new CompoundTag()).getInt("version")==24,"make v24 purse");
    }
    private static void run(int side,Plan lane,long start,boolean treaty)throws IOException{
        var c=field(start,side,treaty);var b=new VoyageBook();
        long ended=c.fight().ended(),until=ended+WestCampaign.CAMP,t=ended+25;
        boolean previous=side!=0;
        if(previous)earlierReceipt(b,c,ended);
        b=reload(b);
        long old=b.coins(HERO);
        var original=b.save(new CompoundTag());var q=quote(b,c,HERO,42,t);
        check(q!=null&&q.road()==(side==2?BASE:PRIORITY)&&q.north()==(side==2?PRIORITY:BASE),"wrong offer");
        check(!take(b,c,HERO,42,t+7,q)&&!take(b,c,HERO,42,t+201,q)&&
                !take(b,c,OTHER,42,t+10,q)&&!take(b,c,HERO,17,t+11,q)&&!take(b,c,HERO,42,t+12,null)&&
                original.equals(b.save(new CompoundTag())),"stale preview mutated purse");
        check(quote(b,c,HERO,42,until-DISPATCH+1)==null&&quote(b,c,HERO,42,ended-1)==null,"late or early offer");
        t+=12;
        check(take(b,c,HERO,42,t,q)&&!take(b,c,HERO,42,t+8,q)&&quote(b,c,OTHER,42,t+8)==null,"duplicate mule");
        b=reload(b);
        check(!pay(b,c,HERO,t+1,LAMP)&&!observe(b,c,HERO,t+1,LAMP,LAMP)&&
                !observe(b,c,HERO,t+1,LOAD,WestRoute.CENTER)&&!observe(b,c,HERO,t+2,LOAD.add(3,0,0),LOAD),
                "premature delivery or jump");
        check(b.coins(HERO)==old&&b.westPack.current(c).route()==null,"choice before fork");
        boolean crossed=false,rejoined=false,waited=false;
        double travelled=0;
        for(int i=0;i<1100;i++){
            var row=b.westPack.current(c);
            var here=row.feet();if(row.arrived())break;
            var goal=goal(row.route(),here);
            var d=goal.subtract(here).multiply(1,0,1);
            double stride=Math.min(.195,d.length());
            var to=here.add(d.normalize().scale(stride));
            to=new Vec3(to.x,Math.max(71,84-(to.x-11413.5)*.155),to.z);
            Vec3 leader=to.add(1.9,0,0);
            if(row.route()==null&&to.x>11420){
                if(!waited){
                    check(choose(to,to)==null&&choose(to,to.add(0,7,0))==null&&choose(to,LAMP)==null,"auto turn");
                    waited=true;
                }
                leader=lane==Plan.DETOUR?new Vec3(11426.5,82.5,7993):new Vec3(11430,81,7999);
            }
            check(!observe(b,c,OTHER,t+1,to,leader)&&!observe(b,c,HERO,t+1,to,WestRoute.WATCH),
                    "distance or stranger");
            check(observe(b,c,HERO,++t,to,leader),"failed at "+to+" goal "+goal);
            travelled+=stride;
            var saved=b.westPack.current(c);
            check(saved.route()==null||saved.route()==lane,"unwanted lane switch");
            if(to.x>11430.2&&to.x<11434.8&&lane==Plan.DETOUR)
                check(to.z+.72<7993,"hit timber post with pannier");
            if(to.x>11458&&to.x<11462){
                check(lane==Plan.DETOUR?to.z<7994:to.z>7996,"wrong track");
                crossed=true;
            }
            if(to.x>11457&&!rejoined){
                t+=80;
                check(!observe(b,c,HERO,t,LAMP,LAMP)&&!pay(b,c,HERO,t,LAMP),"offscreen delivery");
                b=reload(b);check(saved.equals(b.westPack.current(c)),"lost paused feet");rejoined=true;
            }
        }
        var row=b.westPack.current(c);
        int wage=lane==Plan.PASS?q.road():q.north();
        check(waited&&crossed&&rejoined&&travelled>110&&row.arrived()&&row.wage()==wage,"did not reach lamp");
        check(!pay(b,c,HERO,t,LOAD)&&!pay(b,c,OTHER,t,row.feet())&&!pay(b,c,HERO,until,row.feet())&&
                !pay(b,c,HERO,t-1,row.feet())&&b.coins(HERO)==old,"stale payout");
        b=reload(b);
        check(pay(b,c,HERO,t+5,row.feet())&&!pay(b,c,HERO,t+6,row.feet()),"double payout");
        b=reload(b);
        check(b.coins(HERO)==old+wage&&!pay(b,c,HERO,t+11,row.feet())&&quote(b,c,HERO,44,t+11)==null&&
                WestArrows.sold(b,c)==previous,"lost nested transaction");
        if(side==2&&lane==Plan.DETOUR&&start<2000){
            corrupt(b,s->s.remove("westPack"));corrupt(b,s->s.putInt("version",24));
            corrupt(b,s->s.getCompound("westPack").putUUID("who",OTHER));
            corrupt(b,s->s.getCompound("westPack").putUUID("batch",OTHER));
            corrupt(b,s->s.getCompound("westPack").remove("early"));
            corrupt(b,s->s.getCompound("westPack").putDouble("x",Double.NaN));
            corrupt(b,s->s.getCompound("westPack").putDouble("x",LOAD.x));
            corrupt(b,s->s.getCompound("westPack").putLong("sample",row.signed()));
            corrupt(b,s->s.getCompound("westPack").putInt("winner",1));
            corrupt(b,s->s.getCompound("westPack").putInt("lane",3));
            corrupt(b,s->s.getCompound("westPack").putLong("paid",until));
            corrupt(b,s->s.getCompound("westPack").putInt("road",0));
            var t2=b.save(new CompoundTag());
            var invoice=t2.getCompound("westPack");invoice.putInt("road",5);invoice.putInt("north",7);
            var oldRates=VoyageBook.read(disk(t2));
            check(!oldRates.locked()&&oldRates.westPack.current(c).wage()==7&&oldRates.coins(HERO)==old+wage&&
                    !pay(oldRates,c,HERO,t+12,row.feet()),"repriced past payment");
            var other=field(16000,2,false);
            check(quote(b,other,HERO,42,other.fight().ended())!=null,"new battle blocked");
        }
        trips++;
    }
    public static void main(String[] args)throws IOException{
        for(int t:new int[]{31,16000})for(int side=0;side<=2;side++)for(var lane:new Plan[]{Plan.PASS,Plan.DETOUR})
            run(side,lane,t,false);
        run(0,Plan.PASS,61,true);
        System.out.println("OK west pack trips="+trips+" checks="+checks+" compressed="+streams+" damaged="+bad);
    }
}
