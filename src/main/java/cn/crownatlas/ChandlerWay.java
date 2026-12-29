package cn.crownatlas;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.StreetLifeRoutes.Stop;

/** At Twinmast the lower counters of the red exchange face the water.
 * Walk around its west end; the net mender uses the eastern half at night.
 * Two toes at the pier keep the disembarking and boarding files apart. */
final class ChandlerWay {
    static final int SHOP=0, COUNTER=3, FORK=13, OFF=14, ON=15;
    private static final Stop[] STOPS={
        stop(26,139,0,117),stop(22,139,0,0),stop(22,143,1,0),stop(28,143,2,178),
        stop(23,146,3,0),stop(13,147,4,0),stop(1,147,5,0),stop(1,157,6,0),
        stop(1,168,7,0),stop(-12,168,8,0),stop(-26,168,9,0),stop(-26,175,10,0),
        stop(-26,186,11,0),stop(-26,196,12,0),stop(-26,199,FORK,0),stop(-25,201,FORK,90)
    };
    private static Stop stop(int u,int v,int parent,float yaw){
        var h=HarbourPlan.ALL[7];
        return new Stop(h.x(u,v),v<150?67:66,h.z(u,v),parent,yaw);
    }
    static Vec3 centre(int i){
        var s=STOPS[i];return new Vec3(s.x()+.5,s.y(),s.z()+.5);
    }
    private int node,leg,pause;
    private boolean home;
    Vec3 feet;

    ChandlerWay(Vec3 at,boolean missed){
        feet=at;node=leg=missed?ON:OFF;
    }
    Stop target(){return STOPS[leg];}
    static boolean ramp(Stop stop){return stop==STOPS[OFF]||stop==STOPS[ON];}
    int leg(){return leg;}
    int node(){return node;}
    int pause(){return pause;}
    boolean returning(){return home;}
    String identity(){
        return home?ShipGuest.PIER:node<=COUNTER?ShipGuest.SHOP:ShipGuest.BANK;
    }
    boolean ready(){return home&&node==ON&&leg==ON&&near(feet);}
    boolean near(Vec3 pos){return pos.distanceToSqr(centre(leg))<.12;}
    static boolean due(long now,long arrival){
        return arrival>=0&&now>=arrival&&now-arrival>=GuestPresence.VISIT;
    }
    void retry(){leg=node;pause=36;}
    // Called only on physically reaching the next stop. A change of plan
    // turns her around on a surveyed corner rather than cutting a diagonal.
    boolean advance(boolean eligible,boolean dry,boolean reserved,boolean open){
        if(node!=leg){
            node=leg;
            if(node==COUNTER&&!home)pause=dry?83:13;
            if(node==SHOP)pause=100;
        }
        if(pause>0){pause--;return false;}
        boolean boarding=eligible&&(reserved||dry&&open);
        if(node==SHOP)home=boarding;
        else if(home&&!boarding)home=false;
        if(node==(home?ON:SHOP))return false;
        // The exchange is finished. Turn from the open side passage
        // directly towards the quay instead of revisiting the counter.
        if(!home)leg=STOPS[node].parent();
        else if(node==COUNTER-1)leg=COUNTER+1;
        else leg=node==FORK?ON:node+1;
        return true;
    }
    CompoundTag write(){
        var t=new CompoundTag();
        t.putInt("stop",node);t.putInt("next",leg);t.putInt("pause",pause);
        t.putBoolean("home",home);
        t.putDouble("x",feet.x);t.putDouble("y",feet.y);t.putDouble("z",feet.z);
        return t;
    }
    static ChandlerWay read(CompoundTag t){
        if(!t.contains("stop",Tag.TAG_INT)||!t.contains("next",Tag.TAG_INT)||
                !t.contains("pause",Tag.TAG_INT)||!t.contains("home",Tag.TAG_BYTE)||
                !t.contains("x",Tag.TAG_DOUBLE)||!t.contains("y",Tag.TAG_DOUBLE)||
                !t.contains("z",Tag.TAG_DOUBLE))return null;
        int n=t.getInt("stop"),k=t.getInt("next"),p=t.getInt("pause");
        boolean home=t.getBoolean("home");
        boolean shortcut=home&&n==COUNTER-1&&k==COUNTER+1;
        if(n<0||n>ON||k<0||k>ON||p<0||p>100||home&&(n==OFF||k==OFF)||
                n!=k&&!shortcut&&(home?STOPS[k].parent()!=n:STOPS[n].parent()!=k))return null;
        var a=new Vec3(t.getDouble("x"),t.getDouble("y"),t.getDouble("z"));
        if(!(a.y>=65.95&&a.y<=67.10))return null;
        // A short detour around a pedestrian or retreat after an obstruction
        // can be off-centre, but never at another port or high on a roof.
        // The dock-side handover starts just past the open gate, before
        // the two half steps. Only the surveyed outer files are legal.
        var pier=SailingLane.berth(7);
        double along=a.x-pier.x();
        boolean valid=n==k&&!home&&(n==OFF||n==ON)&&along>=5.5&&along<=14.5&&
                Math.abs(a.z-pier.z()-(n==OFF?-1:1))<.46&&
                (along>=10.65||a.y==67)&&(along<=12.25||a.y==66);
        for(int i=1;i<=ON+1;i++){
            int from=i==ON+1?COUNTER-1:i;
            int parent=i==ON+1?COUNTER+1:STOPS[i].parent();
            if(from!=n&&parent!=n)continue;
            Vec3 b=centre(from),d=centre(parent).subtract(b);
            double q=Math.max(0,Math.min(1,a.subtract(b).dot(d)/d.lengthSqr()));
            if(a.distanceToSqr(b.add(d.scale(q)))<=12){valid=true;break;}
        }
        if(!valid)return null;
        var way=new ChandlerWay(a,false);
        way.node=n;way.leg=k;way.home=home;way.pause=p;
        return way;
    }
}
