package cn.crownatlas;

import java.lang.reflect.Field;
import java.util.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.phys.Vec3;

/** Visits real districts without creating a level or touching chunks.
 * Assert work budgets structurally so slow machines still run the check. */
public final class CounterSurveyCheck {
    private static final TreeMap<Integer,Object> towns=new TreeMap<>();
    private static Field active,cold,keepers,stalls;
    private static java.lang.reflect.Method request,save;
    private static long now;
    private static Field field(Class<?> c,String name)throws Exception{
        var f=c.getDeclaredField(name);f.setAccessible(true);return f;
    }
    private static void require(boolean ok,String why){if(!ok)throw new AssertionError(why);}
    private static StreetLife.Resident[] residents(List<?> list)throws Exception{
        require(list.size()==1,"expected one local market");
        return (StreetLife.Resident[])keepers.get(list.get(0));
    }
    private static void visit(CounterDistrict d,Object yard)throws Exception{
        request.invoke(d,yard,++now);
    }
    private static void retire(List<?> list,CounterDistrict d)throws Exception{
        save.invoke(list.get(0),cold.get(d));
        list.remove(0);
    }
    private static Map<?,?> setup()throws Exception{
        var ledger=new StreetLife();
        var c=CounterDistrict.class;
        var yard=Class.forName(c.getName()+"$Yard");
        var group=Class.forName(c.getName()+"$Group");
        var cells=Class.forName(c.getName()+"$Cells");
        var stands=field(yard,"stands");
        active=field(c,"active");cold=field(c,"cold");
        keepers=field(group,"keepers");stalls=field(StreetLife.class,"stalls");
        request=c.getDeclaredMethod("visit",yard,long.class);request.setAccessible(true);
        save=group.getDeclaredMethod("write",CompoundTag.class);save.setAccessible(true);
        for(var a:((Map<?,?>)field(cells,"INDEX").get(null)).values()){
            for(var y:(Object[])a){
                var m=(CounterFolk.Member)((List<?>)stands.get(y)).get(0);
                var old=towns.put(m.town(),y);
                require(old==null||old==y,"yard mismatch");
            }
        }
        require(towns.size()==24&&stalls.get(ledger)!=null,"missing city");
        return (Map<?,?>)field(SettlementPlan.class,"index").get(null);
    }
    private static void storage()throws Exception{
        // Separate dimension-bound SavedData holders with deliberately
        // different wait counters; only the NBT handed to load may persist.
        var a=new StreetLife();var d=(CounterDistrict)stalls.get(a);
        List<?> list=(List<?>)active.get(d);
        int index=0;
        for(Object y:towns.values()){
            visit(d,y);
            for(var who:residents(list)){
                who.wait=++index;
                int node=who.keeper.wet();
                var stand=who.route.stops()[node];
                who.saved=new Vec3(stand.x()+.5,stand.y(),stand.z()+.5);
                who.node=who.leg=node;
                who.lastPresent=12345;
                who.yielding=true;
            }
            retire(list,d);
        }
        var data=a.save(new CompoundTag());
        var copy=StreetLife.load(data.copy());
        var b=(CounterDistrict)stalls.get(copy);
        var other=(CounterDistrict)stalls.get(new StreetLife());
        List<?> loaded=(List<?>)active.get(b),blank=(List<?>)active.get(other);
        int seen=0;
        for(Object y:towns.values()){
            visit(d,y);visit(b,y);visit(other,y);
            var edited=residents(list);var read=residents(loaded);var fresh=residents(blank);
            for(int i=0;i<read.length;i++){
                var who=read[i];
                require(who.route!=fresh[i].route&&who.route!=edited[i].route&&who.route.stops()!=fresh[i].route.stops(),
                        "cross-ledger sharing");
                require(edited[i].write().equals(who.write())&&fresh[i].wait==0&&fresh[i].saved==null,"crossed save");
                require(who.node==who.keeper.wet()&&who.wait==++seen&&who.saved!=null&&who.lastPresent==12345&&who.yielding,"lost state");
            }
            retire(list,d);retire(loaded,b);retire(blank,other);
        }
        require(seen==50&&copy.save(new CompoundTag()).equals(data),"changed serialized data");
        System.out.println("STORAGE restored="+seen+" cold=50 duplicate=0 shared=0");
    }
    public static void main(String[] args)throws Exception{
        var plans=setup();
        require(plans.isEmpty(),"expected a cold start");
        var d=new CounterDistrict();
        var list=(List<?>)active.get(d);
        var previous=new HashMap<String,StreetLife.Resident>();
        int reused=0;
        for(int pass=0;pass<=40;pass++)for(var y:towns.values()){
            visit(d,y);
            var staff=residents(list);
            visit(d,y);
            require(residents(list)==staff,"another observer duplicated the group");
            for(var who:staff){
                var old=previous.put(who.route.id(),who);
                if(pass==0)require(old==null,"duplicate seller");
                else{
                    require(old!=who&&old.gait!=who.gait&&old.approach!=who.approach,"shared mutable state");
                    require(old.route==who.route,"repeated terrain survey");
                    reused++;
                }
            }
            retire(list,d);
        }
        require(reused==2000&&previous.size()==50&&plans.isEmpty(),"market triggered a city plan");
        storage();
        require(plans.isEmpty(),"loading a distant market generated a city");
        int stops=0;
        for(var m:CounterFolk.ALL){
            var route=previous.get(m.id()).route;
            var t=Atlas.graph.towns.get(m.town());
            var f=SettlementPlan.get(m.town()).forum;
            int[] spot=f.stands.get(m.index());
            require(f.procession.get(m.index())==m.trade(),"trade mismatch");
            for(int i=0;i<route.stops().length;i++){
                var p=route.stops()[i];
                int dx=p.x()-t.x()-spot[0],dz=p.z()-t.z()-spot[1];
                int along=dx*Routes.DX[f.gate]+dz*Routes.DZ[f.gate];
                int side=dz*Routes.DX[f.gate]-dx*Routes.DZ[f.gate];
                boolean roof=i>m.far();
                require(along==(roof?m.rain():m.start()+i)&&side==(roof?Integer.signum(m.side()):m.side()),
                        "stand and street disagree: "+m.id());
                require(p.y()==Atlas.at(p.x(),p.z()).y()+1,"wrong terrain");
                stops++;
            }
        }
        require(stops==333,"missing stops");
        System.out.println("COUNTER_SURVEY_OK towns="+towns.size()+" stops="+stops+" reused="+reused+" coldPlans=0");
    }
}
