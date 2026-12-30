package cn.crownatlas;

import java.io.*;
import java.util.*;
import net.minecraft.nbt.*;
import static java.lang.Math.*;

/** Fixtures and loaded-entity movement are checked by the street survey.
 * This test covers the day/night graph and the unchanged v1 save format. */
public final class FootTrafficCheck {
    private static void check(boolean ok,String why){if(!ok)throw new AssertionError(why);}
    static CompoundTag cycle(CompoundTag source)throws IOException{
        var bytes=new ByteArrayOutputStream();
        NbtIo.write(source,new DataOutputStream(bytes));
        var from=NbtIo.read(new DataInputStream(new ByteArrayInputStream(bytes.toByteArray())));
        return StreetLife.load(from).save(new CompoundTag());
    }
    public static void main(String[] args)throws IOException{
        var slots=new HashSet<Integer>();
        var occupied=new HashSet<Long>();
        for(var j:MarketLife.Job.values())slots.add(j.slot);
        for(var worker:MarketLife.workers())for(var s:worker.stops())
            occupied.add(((long)s.x()<<32)^(s.z()&0xffffffffL));
        var all=new StreetLife().save(new CompoundTag());
        var old=all.copy();int hops=0;
        double metres=0;
        for(var r:FootTraffic.routes()){
            var purpose=FootTraffic.job(r.id());
            check(purpose!=null&&slots.add(purpose.slot)&&purpose.slot>=0&&purpose.slot<20,"duplicate arrival");
            check(all.contains(r.id())&&MarketLife.job(r.id())==null,"identity");
            check(r.dayGoal(0)==r.outward()&&r.dayGoal(r.outward())==0,"wrong way back");
            old.remove(r.id());
            var stops=r.stops();
            for(int i=0;i<stops.length;i++){
                var a=stops[i];
                check(occupied.add(((long)a.x()<<32)^(a.z()&0xffffffffL)),"shared stop "+a);
                if(i>0){
                    check(a.parent()<i,"loop");
                    var b=stops[a.parent()];
                    double length=hypot(a.x()-b.x(),a.z()-b.z());
                    check(length>=1&&length<=10&&abs(a.y()-b.y())<=2,"unsafe leg "+a);
                    if(i!=r.night())metres+=2*length;
                }
                for(int dest:new int[]{0,r.outward(),r.night()}){
                    int n=i,k=0;
                    while(n!=dest){
                        int nxt=r.next(n,dest);
                        check((stops[n].parent()==nxt||stops[nxt].parent()==n)&&++k<stops.length,"shortcut");
                        n=nxt;
                    }
                    var data=all.getCompound(r.id());
                    int leg=r.next(i,dest);
                    var b=stops[leg];
                    data.putInt("node",i);data.putInt("leg",leg);data.putInt("goal",dest);
                    data.putString("shift",dest==0?"RAIN":dest==r.night()?"NIGHT":"DAY");
                    data.putInt("pause",i==dest?32:0);
                    data.putLong("lastPresent",5700);
                    data.putDouble("x",(a.x()+b.x()+1)*.5);
                    data.putDouble("y",(a.y()+b.y())*.5);
                    data.putDouble("z",(a.z()+b.z()+1)*.5);
                    check(cycle(all).equals(all),"lost errand "+r.id()+" node "+i);
                    hops++;
                }
            }
        }
        var upgrade=cycle(old);
        for(var key:old.getAllKeys())check(old.get(key).equals(upgrade.get(key)),"changed "+key);
        check(upgrade.getAllKeys().size()==old.getAllKeys().size()+5&&cycle(upgrade).equals(upgrade),"v1 upgrade");
        System.out.printf(Locale.ROOT,"FOOT_CHECK slots=%d cases=%d metres=%.2f original=%d total=%d%n",
                slots.size(),hops,metres,old.getAllKeys().size()-1,all.getAllKeys().size()-1);
    }
}
