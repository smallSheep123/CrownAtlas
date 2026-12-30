package cn.crownatlas;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;

import static cn.crownatlas.HookCast.*;
import static cn.crownatlas.ShipRecord.Job.*;
import static cn.crownatlas.ShipRecord.Stage.*;

/** Timed interactions and the actual account in the save, independent of
 * wall-clock speed. A missed cast is never a deduction or an advance. */
public final class HookCastCheck {
    private static final UUID WATCHMAN=new UUID(39,1),OTHER=new UUID(39,2);
    private static int checks,reloads;
    private HookCastCheck(){}
    private static void check(boolean ok,String name){
        if(!ok)throw new AssertionError(name);
        checks++;
    }
    private static void advance(ShipRecord v,boolean arrival){
        var lane=SailingLane.between(6,7);
        double s=arrival?lane.length():2079.0;
        var p=lane.at(s);
        v.course=new VesselCourse(6,7,s,p.x(),p.z(),p.yaw(),0,0,false,0,true);
        v.sailingTicks=arrival?40000:4600;
        v.stage=arrival?ARRIVAL:SAILING;
    }
    private static void reject(CompoundTag t){
        try{new ShipRecord(t);throw new AssertionError("accepted broken account");}
        catch(IllegalArgumentException expected){checks++;}
    }
    private static VoyageBook reload(VoyageBook b)throws Exception{
        var out=new ByteArrayOutputStream();
        NbtIo.writeCompressed(b.save(new CompoundTag()),out);
        var copy=VoyageBook.read(NbtIo.readCompressed(new ByteArrayInputStream(out.toByteArray())));
        check(!copy.locked(),"locked after drill");
        reloads++;return copy;
    }
    private static void money(int mask)throws Exception{
        var b=new VoyageBook();
        var v=new ShipRecord(6);
        check(b.offer(v)&&b.bookPassage(v,WATCHMAN,WATCH,7),"contract");
        advance(v,false);
        var c=v.guard.cast;
        for(int i=0;i<3;i++){
            double station=HookCast.v(i);
            for(int tick=0;tick<PERIOD;tick++){
                c.tick(station);
                if(c.age()==LAND&&(mask&(1<<i))!=0)
                    check(c.zone()==i&&c.turnAside()&&!c.turnAside(),"duplicate cast");
            }
        }
        check(!b.settle(v,WATCHMAN)&&b.coins(WATCHMAN)==6&&v.wage()==0,"paid early");
        b=reload(b);v=b.contract(WATCHMAN);
        check(v.guard.cast.paid()==mask&&v.guard.cast.zone()<0&&!v.escort.active(),"resume drill");
        var t=v.write();
        if(mask==0)check(!t.contains("railDrill"),"old format");
        for(int n:new int[]{-1,8,16,Integer.MAX_VALUE}){t.putInt("railDrill",n);reject(t);}
        t.putByte("railDrill",(byte)1);reject(t);
        t.putInt("railDrill",1);t.putLong("time",0);reject(t);
        for(var job:ShipRecord.Job.values())if(job!=WATCH){
            t=v.write();t.putInt("railDrill",1);t.putString("job",job.name());reject(t);
        }
        var more=new CompoundTag();more.putInt("extraHands",1);
        v.assist.load(more,v);
        v.drillPassed=true;v.stations=1;v.work=4;
        advance(v,true);b=reload(b);v=b.contract(WATCHMAN);
        int earned=5+4+14+1+Integer.bitCount(mask);
        check(v.wage()==earned&&!b.settle(v,OTHER),"arrival wage");
        check(b.settle(v,WATCHMAN)&&!b.settle(v,WATCHMAN),"receipt");
        check(v.guard.wage()==0&&v.free()&&b.coins(WATCHMAN)==6+earned,"reset");
        check(b.bookPassage(v,WATCHMAN,WATCH,6)&&v.guard.wage()==0,"stale credit");
        check(b.cancel(v,WATCHMAN),"cancel next");
    }
    private static void pitch(int side,int first,int mask,int response){
        var h=new HookCast();h.load(mask);
        int seen=0,paid=mask;
        for(int n=0;n<3*PERIOD+10;n++){
            h.tick(v(first));
            if(n>=3*PERIOD){check(h.image(side)==0&&!h.hanging(),"extra hook");continue;}
            int age=n%PERIOD+1,z=h.zone(),bit=1<<z;
            if(age==1){
                check((seen&bit)==0&&z>=0&&z<=2,"station repeated");
                if((~paid&~seen&7)!=0)check((paid&bit)==0,"repeated before fresh");
                if(seen==0&&(mask&(1<<first))==0)check(first==z,"ignored nearest");
                seen|=bit;
            }
            int image=h.image(side);
            boolean caught=age>response&&response>=LAND&&response<WINDOW;
            if(age<WIND||age>=WINDOW||caught)check(image==0,"lingering line");
            else check(Integer.signum(image)==side&&target(image)==z&&
                    Math.abs(travel(image,0)-Math.min(1,(age-WIND)/(double)FLY))<1e-6,"desync");
            boolean valid=age>=LAND&&age<WINDOW&&!caught;
            check(valid==h.hanging()&&h.missed()==(!caught&&age==WINDOW),"window");
            if(response==age){
                check(h.turnAside()==valid&&!h.turnAside(),"invalid action");
                if(valid)paid|=bit;
            }
            check(h.paid()==paid&&h.wage()==Integer.bitCount(paid),"wage");
        }
        check(seen==7,"missed station");h.clear();
        check(h.paid()==paid&&h.image(side)==0&&!h.turnAside(),"cut short");h.reset();
        check(h.paid()==0,"stuck wages");
    }
    public static void main(String[] args)throws Exception{
        for(int mask=0;mask<8;mask++){
            money(mask);
            for(int side:new int[]{-1,1})for(int i=0;i<3;i++)
                for(int at=1;at<=PERIOD;at++)pitch(side,i,mask,at);
        }
        for(double x=.5;x<5;x+=.05){
            check(reachable(x,0,0,1,0,0)==(x<=3.5),"range");
            check(!reachable(x,0,0,-1,0,0)&&!reachable(x,0,0,0,0,1),"backwards");
        }
        System.out.println("HookCastCheck PASS checks="+checks+" NBT="+reloads+" windows=4464");
    }
}
