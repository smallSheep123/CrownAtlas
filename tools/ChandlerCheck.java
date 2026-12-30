package cn.crownatlas;

import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.ChandlerWay.*;
import static java.lang.Math.*;

/** Pure checks for the visitor's movement decisions and saved ownership.
 * Collision and lighting on real terrain belong to the guest_market survey. */
public final class ChandlerCheck {
    private static int steps,rests,reloaded;
    private static double distance;
    private static void test(boolean ok,String why){if(!ok)throw new AssertionError(why);}
    private static GuestPresence city(){
        var p=new GuestPresence();
        var ship=new UUID(7,6);
        var rider=new Object();
        test(p.offer(rider,ship,6,7,false,0,0)&&p.cast(rider,ship,4,6,7,true)&&
                p.land(rider,7,22000,0,true),"arrival");
        p.detach(rider);
        return p;
    }
    private static void spine(Vec3 at){
        var h=HarbourPlan.ALL[7];
        double u=(at.x-h.x-.5)*h.ux,v=(at.z-h.z-.5)*h.vz;
        if(v>172.5)test(u< -24.4&&u> -29.5,"pier post");
        else if(v>151.5&&v<165.5)test(abs(u)<3.5,"water");
        else if(v>=149.5&&v<=151.5)test(abs(u)<3.5,"stairs off course");
        else if(v>140.2&&v<141.8)test(u<23.2,"crossed counter");
        else if(v>138&&v<141)test(u<26.5,"crossed net mender");
    }
    private static ChandlerWay step(ChandlerWay w,boolean due,boolean dry,boolean signed,boolean open){
        if(!w.near(w.feet)||w.advance(due,dry,signed,open)){
            Vec3 d=centre(w.leg()).subtract(w.feet);
            double length=min(.0756,d.length());
            w.feet=w.feet.add(d.normalize().scale(length));
            distance+=length;
        }else rests++;
        spine(w.feet);steps++;
        var tag=w.write();
        w=ChandlerWay.read(tag);
        test(w!=null&&w.write().equals(tag),"reloaded a different position "+tag);
        String variant=w.returning()?"home.":w.node()<=COUNTER?"market.":"bank.";
        test(ShipGuest.is(w.identity())&&ShipGuest.voice(w.identity()).equals(variant),"wrong speaker");
        reloaded++;
        return w;
    }
    private static void tour(boolean wet,boolean missed,boolean delay,boolean recall){
        var pose=SailingLane.berth(7);
        var f=ShipFrame.of(pose.x(),pose.z(),pose.yaw());
        var start=new Vec3(f.wx(12.75,missed?1:-1),66,f.wz(12.75,missed?1:-1));
        var w=new ChandlerWay(start,missed);
        boolean stall=false,backtracked=false;
        int atCounter=0;
        for(int i=0;i<2500&&w.node()!=SHOP;i++){
            if(delay&&w.leg()==8&&w.node()==9&&!backtracked&&w.feet.distanceToSqr(centre(9))>10){
                w.retry();backtracked=true;
            }
            w=step(w,false,!wet,true,true);
            if(w.node()==COUNTER&&w.pause()>0)atCounter++;
            if(w.node()==SHOP)stall=true;
        }
        test(stall&&atCounter==(wet?12:82)&&delay==backtracked,"front to canopy");
        for(int t=0;t<900;t++){
            w=step(w,t>=600,t<720,false,t>=720);
            test(!w.ready()&&w.node()==SHOP&&w.leg()==SHOP,"walked away without weather or ship");
        }
        boolean change=false;
        for(int i=0;i<6000&&!w.ready();i++){
            if(recall&&w.node()==9)change=true;
            if(change&&w.node()==SHOP){recall=false;change=false;}
            w=step(w,true,true,false,!change);
            test(!w.returning()||w.leg()!=COUNTER,"repeated business on the way to the ship");
        }
        test(w.ready()&&w.feet.distanceToSqr(centre(ON))<.13,"missing homeward file");
        var presence=city();
        presence.visit=new ChandlerVisit(w);
        var old=presence.write();
        var p=GuestPresence.read(old);
        test(p!=null&&p.occupied()&&p.visit.way.ready()&&p.write().equals(old),"waiting state");
        var borrower=new ShipRecord(7);
        var who=new UUID(5,7);
        borrower.commission(who,ShipRecord.Job.WATCH,6);
        test(!p.recover(new Object(),borrower)&&!p.offer(new Object(),borrower.id,7,6,true,80000,0),
                "another hull took the street guest");
        var boarding=GuestWalk.embark(-f.u(w.feet.x,w.feet.z),f.v(w.feet.x,w.feet.z));
        test(abs(-boarding.u()-f.u(w.feet.x,w.feet.z))<1e-6&&boarding.y()==66,"jump to gangway");
        for(int t=0;t<135;t++){
            double a=boarding.u(),b=boarding.v();
            boarding.tick(true,false,false,true,false,false,wet,false,0);
            test(hypot(a-boarding.u(),b-boarding.v())<=GuestWalk.STEP+1e-5,"step through gate");
            if(abs(boarding.u()+5)<.7)test(abs(boarding.v())<1.16,"gate post");
        }
        test(boarding.aboard(),"homeward boat");
    }
    private static void ledger(){
        test(!due(45999,22000)&&due(46000,22000)&&!due(0,22000)&&!due(999999,-1),"time travel");
        var book=new VoyageBook();book.visitor=city();
        var a=new UUID(44,22);
        book.credit(a,7);
        var actor=book.visitor.write();
        test(GuestPresence.read(actor).visit==null,"invented local body on legacy record");
        book.visitor.visit=new ChandlerVisit(new ChandlerWay(centre(OFF),false));
        var ship=new ShipRecord(7);
        test(book.offer(ship)&&book.bookPassage(ship,a,ShipRecord.Job.PASSAGE,8)&&book.coins(a)==10,
                "passenger blocked Amber");
        var encoded=book.save(new CompoundTag());
        var resumed=VoyageBook.read(encoded);
        test(!resumed.locked()&&resumed.visitor.occupied()&&resumed.coins(a)==10&&
                resumed.cancel(resumed.contract(a),a)&&resumed.coins(a)==13,"corrupt independent refund");
        for(String key:new String[]{"stop","next","home","pause","x","y","z"}){
            var bad=encoded.copy();bad.getCompound(GuestPresence.KEY).getCompound("exchange").remove(key);
            var h=VoyageBook.read(bad);
            test(!h.locked()&&h.visitor==null&&h.coins(a)==10&&h.contract(a)!=null,"loss leaked into payroll");
        }
        for(double x:new double[]{Double.NEGATIVE_INFINITY,Double.NaN,0,80000,-16369}){
            var bad=encoded.copy();bad.getCompound(GuestPresence.KEY).getCompound("exchange").putDouble("x",x);
            var h=VoyageBook.read(bad);
            test(h.visitor==null&&!h.locked()&&h.coins(a)==10,"accepted corrupt position");
        }
    }
    public static void main(String[] args){
        ledger();
        for(int i=0;i<16;i++)tour((i&1)>0,(i&2)>0,(i&4)>0,(i&8)>0);
        System.out.printf("CHANDLER_OK tours=16 ticks=%d pauses=%d metres=%.2f checkedTags=%d%n",steps,rests,distance,reloaded);
    }
}
