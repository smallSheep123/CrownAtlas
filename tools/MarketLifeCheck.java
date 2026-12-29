package cn.crownatlas;

import java.io.*;
import java.util.HashSet;
import java.util.Locale;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import static java.lang.Math.*;

/** Real StreetLife v1 data, including mid-segment and covered night returns.
 * The separate survey observes entity interactions on actual paving. */
public final class MarketLifeCheck {
    private static void require(boolean ok,String why){if(!ok)throw new AssertionError(why);}
    static CompoundTag roundtrip(CompoundTag source)throws IOException{
        var bytes=new ByteArrayOutputStream();
        NbtIo.write(source,new DataOutputStream(bytes));
        var read=NbtIo.read(new DataInputStream(new ByteArrayInputStream(bytes.toByteArray())));
        return StreetLife.load(read).save(new CompoundTag());
    }
    public static void main(String[] args)throws IOException{
        var init=new StreetLife().save(new CompoundTag());
        var previous=init.copy();
        var lanes=MarketLife.workers();
        var roles=new HashSet<Wayfarer.Role>();
        var ids=new HashSet<String>();
        var feet=new HashSet<Long>();
        var slots=new HashSet<Integer>();
        int transitions=0;
        double length=0;
        for(var r:lanes){
            var j=MarketLife.job(r.id());
            require(j!=null&&ids.add(r.id())&&roles.add(r.role()),"duplicate job");
            require(slots.add(j.slot)&&j.slot>=0&&j.slot<20,"same activation tick");
            require(j.closed(17000)&&!j.closed(1700)&&j.first>0,"workday");
            require(j.pause(0)>18&&j.pause(r.outward())>16,"shift delay");
            require(init.contains(r.id())&&init.getInt("version")==1,"missing default");
            previous.remove(r.id());
            double outward=0;
            var a=r.stops();
            for(int n=0;n<a.length;n++){
                var s=a[n];
                require(feet.add(((long)s.x()<<32)^(s.z()&0xffffffffL)),"shared foot");
                int parent=s.parent();
                if(n>0){
                    require(parent<n,"parent cycle");
                    var p=a[parent];
                    double d=hypot(s.x()-p.x(),s.z()-p.z());
                    require(d>=1&&d<=7&&abs(s.y()-p.y())<=1,"long or steep leg");
                    if(n!=r.night())outward+=d;
                }
                for(int destination:new int[]{0,r.night(),r.outward()}){
                    int k=n,hops=0;
                    while(k!=destination){
                        int next=r.next(k,destination);
                        require(next==a[k].parent()||a[next].parent()==k,"cuts through walls");
                        require(++hops<a.length,"loop");
                        k=next;
                    }
                    int leg=r.next(n,destination);
                    var next=a[leg];
                    var t=init.getCompound(r.id());
                    t.putInt("node",n);t.putInt("leg",leg);t.putInt("goal",destination);
                    t.putString("shift",destination==0?"RAIN":destination==r.night()?"NIGHT":"DAY");
                    t.putInt("pause",n==destination?24:0);
                    t.putLong("lastPresent",5421);
                    t.putDouble("x",(s.x()+next.x()+1)*.5);
                    t.putDouble("z",(s.z()+next.z()+1)*.5);
                    t.putDouble("y",(s.y()+next.y())*.5);
                    var after=roundtrip(init);
                    require(after.equals(init),"route state or feet lost at "+r.id()+" "+n+"->"+destination);
                    transitions++;
                }
            }
            require(outward>=7&&r.dayGoal(0)==r.outward()&&r.dayGoal(r.outward())==0,"short work route");
            length+=outward;
        }
        require(ids.size()==6&&MarketLife.job("redwork/6")==null&&MarketLife.job("deck/redwork/1")==null,
                "unscoped actor mapping");
        var restored=roundtrip(previous);
        for(String old:previous.getAllKeys())require(previous.get(old).equals(restored.get(old)),"old worker changed");
        for(String id:ids)require(restored.contains(id),"old v1 save did not gain "+id);
        require(restored.getAllKeys().size()==previous.getAllKeys().size()+ids.size(),"duplicate after upgrade");
        require(roundtrip(restored).equals(restored),"not idempotent");
        System.out.printf(Locale.ROOT,"MARKET_CHECK jobs=%d stops=%d legsNBT=%d slots=%d previous=%d total=%d outAndBack=%.2f%n",
                ids.size(),feet.size(),transitions,slots.size(),previous.getAllKeys().size()-1,
                restored.getAllKeys().size()-1,2*length);
    }
}
