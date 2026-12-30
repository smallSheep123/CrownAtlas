package cn.crownatlas;

import java.io.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import static cn.crownatlas.CounterErrand.*;
import static java.lang.Math.*;

/** Timetable and actual resident NBT. The two working shopkeepers and
 * live exchange are checked separately in the north_market survey. */
public final class CounterErrandCheck {
    private static void expect(boolean ok,String label){if(!ok)throw new AssertionError(label);}
    private static CompoundTag disk(CompoundTag tag)throws IOException{
        var bytes=new ByteArrayOutputStream();
        NbtIo.write(tag,new DataOutputStream(bytes));
        var loaded=NbtIo.read(new DataInputStream(new ByteArrayInputStream(bytes.toByteArray())));
        return StreetLife.load(loaded).save(new CompoundTag());
    }
    public static void main(String[] args)throws IOException{
        var old=MarketLife.workers()[MarketLife.Job.FLETCHER.ordinal()];
        var route=branch(old);
        expect(route.outward()==old.outward()&&route.night()==old.night(),"changed duty");
        for(int i=0;i<old.stops().length;i++)for(int j=0;j<old.stops().length;j++)
            expect(route.stops()[i].equals(old.stops()[i])&&route.next(i,j)==old.next(i,j),"old path");
        for(int i:new int[]{WOOD,ARROW}){
            var buyer=route.stops()[i];
            var member=CounterFolk.member(i==WOOD?TOOLS:FEATHERS);
            var keeper=CounterRoute.at(member).stops()[member.counter()];
            expect(buyer.x()+1==keeper.x()&&buyer.z()==keeper.z()&&abs(keeper.y()-buyer.y())<=1,"customer side");
            expect(member.work()!=member.rain()&&!member.closed(OPEN)&&!member.closed(STOP-1),"availability");
        }
        var initial=new StreetLife().save(new CompoundTag());
        expect(disk(initial).equals(initial),"old save compatibility");
        int samples=0;
        for(int i=0;i<route.stops().length;i++)for(int goal:new int[]{0,route.night(),route.outward(),WOOD,ARROW}){
            var resident=new StreetLife.Resident(old);
            resident.node=i;resident.goal=goal;resident.leg=route.next(i,goal);resident.wait=10;
            resident.order.start(6000);
            var root=initial.copy();
            root.put(old.id(),resident.write());
            var saved=disk(root);
            expect(saved.equals(root),"changed section "+i+" -> "+goal);
            var resumed=new StreetLife.Resident(old);
            resumed.read(saved.getCompound(old.id()));
            expect(!resumed.order.due(6001)&&resumed.order.due(30000),"repeated errand");
            for(int n=0,j=i;j!=goal;n++,samples++){
                expect(n<route.stops().length,"no return");
                int next=route.next(j,goal);
                var a=route.stops()[j];var b=route.stops()[next];
                expect(next>=0&&next!=j&&hypot(b.x()-a.x(),b.z()-a.z())<=5.01,"cut across stalls");
                j=next;
            }
        }
        var c=new CounterErrand();
        int ticks=0;
        for(int day=0;day<10;day++)for(int clock=0;clock<24000;clock++,ticks++){
            long now=day*24000L+clock;
            expect(c.due(now)==(clock==OPEN),"opening clock");
            if(c.due(now))c.start(now);
            expect(!c.due(now)&&c.valid(now)==(clock>=OPEN&&clock<STOP),"closed or repeated");
        }
        var broken=new CompoundTag();broken.putLong("shaftDay",Long.MAX_VALUE);
        c.read(broken);expect(c.due(OPEN)&&!c.valid(OPEN),"future date");
        System.out.println("COUNTER_ERRAND_OK ticks="+ticks+" edges="+samples+" saves="+(route.stops().length*5)+" old=unchanged");
    }
}
