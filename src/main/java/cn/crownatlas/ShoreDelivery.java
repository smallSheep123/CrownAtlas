package cn.crownatlas;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.nbt.CompoundTag;
import static cn.crownatlas.StreetLifeRoutes.*;
import static cn.crownatlas.Freight.Good.*;
import static java.lang.Math.*;

/** The foreman's load is a visual reference to one sale, never an account.
 * Keep the original survey indices (including the night branch) intact.
 * A second bundle waits at the covered crane, never at its destination. */
final class ShoreDelivery {
    enum Desk {
        ICE(FISH,-47,142,68,140), LOOM(CANVAS,-27,139,67,138),
        LIGHT(WICK,21,142,68,141), SMOKE(SALT,-24,142,67,141),
        LAMP(CANDLES,-42,144,68,143), BOOKS(AMBER,28,142,67,141);
        final Freight.Good good;
        final int u,v,y,bench;
        Desk(Freight.Good good,int u,int v,int y,int bench){
            this.good=good;this.u=u;this.v=v;this.y=y;this.bench=bench;
        }
        static Desk local(int port,Freight.Good g){
            // A non-speciality sale still goes to that harbour's own stall.
            return switch(port){
                case 4 -> ICE;
                case 5 -> LOOM;
                case 6 -> LIGHT;
                case 7 -> g==AMBER?BOOKS:SMOKE;
                case 8 -> LAMP;
                default -> throw new IllegalArgumentException("no harbour");
            };
        }
    }
    static Route extend(Route r,int port){
        var h=HarbourPlan.ALL[port];
        var path=new ArrayList<>(List.of(r.stops()));
        int quay=9;
        // The northern night watch has no inland leg, so cross the
        // T-head on the same file used at the other four harbours.
        if(port==4){
            int i=1;
            for(int[] p:new int[][]{{-27,169},{-14,169},{-1,169},{-1,158},{-1,148}})
                i=add(h,path,i,p[0],p[1]);
            quay=i;
        }
        var desk=Desk.local(port,null);
        int branch=port==5?r.night():quay;
        if(port==5)branch=add(h,path,branch,desk.u,140);
        else branch=along(h,path,branch,desk.u);
        int books=port==7?along(h,path,quay,Desk.BOOKS.u):-1;
        add(h,path,branch,desk.u,desk.v);
        if(port==7)add(h,path,books,Desk.BOOKS.u,Desk.BOOKS.v);
        return new Route(r.id(),r.role(),path.toArray(Stop[]::new),r.night(),r.outward());
    }
    private static int along(HarbourPlan h,List<Stop> path,int parent,int u){
        int x=-1;
        while(x!=u){
            x+=max(-12,min(12,u-x));
            int next=-1;
            for(int i=0;i<path.size();i++){
                var s=path.get(i);
                if(s.parent()==parent&&s.x()==h.x(x,148)&&s.z()==h.z(x,148)){next=i;break;}
            }
            parent=next<0?add(h,path,parent,x,148):next;
        }
        return parent;
    }
    private static int add(HarbourPlan h,List<Stop> path,int parent,int u,int v){
        path.add(new Stop(h.x(u,v),v<150?67:66,h.z(u,v),parent,h.vz<0?0:180));
        return path.size()-1;
    }

    static final int LIFT=22, PUT=38;
    private long serial;
    private int lift,lower;
    private boolean collect;
    boolean active(){return serial>0;}
    boolean collecting(){return collect;}
    boolean walking(){return lift==LIFT;}
    int mark(HarbourGoods.Lot lot){
        return lot!=null&&serial==lot.serial()&&lift>=9?lot.good().ordinal()+1|(lot.cord().ordinal()<<3):0;
    }
    static int station(Route route,int port,Freight.Good good){
        return route.stops().length-(Desk.local(port,good)==Desk.SMOKE?2:1);
    }
    int target(Route route,int port,HarbourGoods.Lot lot,boolean nearby){
        if(lot==null){clear();return -1;}
        if(lot.serial()!=serial){
            serial=lot.serial();lift=lower=0;collect=nearby;
        }
        return collect?0:station(route,port,lot.good());
    }
    void collected(){collect=false;}
    void pick(){if(!collect&&lift<LIFT)lift++;}
    boolean put(long pending){
        if(!active()||pending!=serial||!walking())return false;
        if(++lower<PUT)return false;
        lower=0;
        return true;
    }
    void clear(){serial=0;collect=false;lift=lower=0;}
    // Save gesture progress beside the resident's normal route and feet.
    // The authoritative book must still have this exact lot on reappearance.
    void write(CompoundTag t){
        if(!active())return;
        t.putLong("shoreLot",serial);
        t.putBoolean("shoreCollect",collect);
        t.putInt("shoreLift",lift);
        t.putInt("shorePut",lower);
    }
    void read(CompoundTag t){
        clear();
        long id=t.getLong("shoreLot");
        int up=t.getInt("shoreLift"),down=t.getInt("shorePut");
        boolean depot=t.getBoolean("shoreCollect");
        if(id<=0||id>Freight.LIMIT||up<0||up>LIFT||down<0||down>=PUT||
                (depot&&up!=0)||(up<LIFT&&down!=0))return;
        serial=id;collect=depot;lift=up;lower=down;
    }
}
