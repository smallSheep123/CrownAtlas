package cn.crownatlas;

import java.util.HashSet;
import net.minecraft.nbt.CompoundTag;
import static cn.crownatlas.StreetLifeRoutes.*;
import static java.lang.Math.*;

/** No world or game startup. All previously saved indices must still
 * identify the same physical stops when a new receiving aisle is added. */
public final class ShoreDeliveryCheck {
    private static int checks,saves,trips;
    private static void check(boolean value,String message){
        if(!value)throw new AssertionError(message);
        checks++;
    }
    private static ShoreDelivery restore(ShoreDelivery task){
        var t=new CompoundTag();
        task.write(t);
        var other=new ShoreDelivery();
        other.read(t.copy());
        var copy=new CompoundTag();
        other.write(copy);
        check(t.equals(copy),"lost gesture");
        saves++;
        return other;
    }
    private static double traverse(Route route,int from,int to){
        double distance=0;
        var stops=route.stops();
        for(int i=0;from!=to;i++){
            check(i<stops.length,"cyclic path");
            int next=route.next(from,to);
            var a=stops[from];var b=stops[next];
            double d=hypot(a.x()-b.x(),a.z()-b.z());
            check((a.parent()==next||b.parent()==from)&&d>0&&d<=13&&abs(a.y()-b.y())<=1,"skipped corner");
            from=next;distance+=d;
        }
        trips++;
        return distance;
    }
    private static void signal(Route r,int port,Freight.Good good,Freight.Cord cord){
        var task=new ShoreDelivery();
        var first=new HarbourGoods.Lot(714,good,cord,82);
        var other=new HarbourGoods.Lot(715,good,cord,83);
        int destination=ShoreDelivery.station(r,port,good);
        check(task.target(r,port,first,false)==destination,"bad assignment");
        for(int i=1;i<=ShoreDelivery.LIFT;i++){
            task.pick();task=restore(task);
            if(i<9)check(task.mark(first)==0,"goods before pickup");
            else check(Freight.kind(task.mark(first),0)==good&&Freight.cord(task.mark(first),0)==cord,"binding changed");
            check(task.mark(other)==0&&!task.put(other.serial()),"accepted foreign lot");
            check(task.walking()==(i==ShoreDelivery.LIFT),"cut pickup");
        }
        for(int i=1;i<=ShoreDelivery.PUT;i++){
            check(task.target(r,port,first,true)==destination,"lost destination");
            check(task.put(first.serial())==(i==ShoreDelivery.PUT),"bad handover time");
            task=restore(task);
        }
        check(!task.put(first.serial()),"instant retry");
        check(task.target(r,port,other,true)==0&&task.collecting(),"second load at counter");
        task.pick();
        check(task.mark(other)==0,"second lot appeared");
        task.collected();
        check(task.target(r,port,other,false)==destination,"no second dispatch");
        for(int i=0;i<10;i++)task.pick();
        check(task.mark(other)!=0&&task.target(r,port,null,false)<0&&!task.active()&&task.mark(other)==0,"removed lot");
        var bad=new CompoundTag();
        bad.putLong("shoreLot",715);bad.putInt("shoreLift",1);bad.putInt("shorePut",37);
        task.read(bad);
        check(!task.active(),"skipped gesture from damaged progress");
    }
    public static void main(String[] args){
        var old=PortLifeRoutes.workers();
        var seen=new HashSet<String>();
        int count=0;
        for(int i=0;i<old.length;i++){
            int port=i+4;
            var h=HarbourPlan.ALL[port];var r=ShoreDelivery.extend(old[i],port);
            check(r.night()==old[i].night()&&r.outward()==old[i].outward()&&r.id().equals(old[i].id()),"renumbered route");
            for(int j=0;j<old[i].stops().length;j++)check(r.stops()[j].equals(old[i].stops()[j]),"old stop "+j);
            for(var g:Freight.GOODS){
                var d=ShoreDelivery.Desk.local(port,g);
                int to=ShoreDelivery.station(r,port,g);
                var s=r.stops()[to];
                check(s.x()==h.x(d.u,d.v)&&s.z()==h.z(d.u,d.v)&&s.y()==67&&d.v>d.bench,"wrong desk");
                for(int start=0;start<r.stops().length;start++){
                    double len=traverse(r,start,to);
                    check(len<=148&&abs(len-traverse(r,to,start))<.001,"route length "+g+" "+len);
                }
                for(var dye:Freight.CORDS)signal(r,port,g,dye);
                if(g.buyer!=port)continue;
                check(g==d.good&&seen.add(s.x()+"/"+s.z()),"not a distinct receiving counter");
                StringBuilder path=new StringBuilder();
                for(int n=r.outward();;n=r.next(n,to)){
                    var t=r.stops()[n];
                    path.append(h.u(t.x(),t.z())).append(',').append(h.v(t.x(),t.z())).append(' ');
                    if(n==to)break;
                }
                System.out.println("SHORE_DESK "+port+" "+g+" "+d+" "+traverse(r,r.outward(),to)+" "+path);
                count++;
            }
        }
        check(count==6,"missing service");
        System.out.printf("SHORE_DELIVERY_OK desks=%d routes=%d saves=%d checks=%d%n",count,trips,saves,checks);
    }
}
