package cn.crownatlas;

import java.util.HashMap;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.CoachLead.*;
import static java.lang.Math.*;

/** Exercise the public centreline, the optional start envelope, then real
 * old-format mount, land freight and port freight records across unloads. */
public final class CoachLeadCheck {
    private static final UUID P=new UUID(124,1),H=new UUID(124,2),Q=new UUID(124,3);
    private static final HashMap<Long,Atlas.Cell> surfaces=new HashMap<>();
    private static int steps,runs;
    private static void check(boolean ok,String why){if(!ok)throw new AssertionError(why);}
    private static double ground(double x,double z){
        double top=-1e5;
        for(int i=(int)floor(x-.72);i<x+.72;i++)for(int j=(int)floor(z-.72);j<z+.72;j++){
            long key=((long)i<<32)|(j&0xffffffffL);
            var cell=surfaces.get(key);
            if(cell==null){cell=Atlas.at(i,j);surfaces.put(key,cell);}
            if(!cell.road()||cell.water()&&!cell.span()||cell.span()&&cell.dist()>Routes.WIDTH[cell.route()]-.97)
                throw new AssertionError("unsafe road "+i+","+j);
            top=max(top,cell.y()+1+(cell.step()?.5:0));
        }
        return top;
    }
    private static Vec3 pitch(int from,double behind,double side){
        var post=CoachMotion.station(from,1-from);
        var a=toRadians(post.yaw());
        return new Vec3(post.x()+behind*sin(a)+side*cos(a),post.y(),post.z()-behind*cos(a)+side*sin(a));
    }
    private static void stride(int from,double gap,double side){
        var start=pitch(from,gap,side);
        var path=Hitch.at(from,1-from,start);
        check(path!=null,"unavailable lead");
        var previous=path.target(0);
        double y=ground(start.x,start.z),distance=0,speed=0,length=path.line().length();
        check(previous.x()==start.x&&previous.z()==start.z,"horse moved on booking");
        while(distance<length){
            speed=CoachMotion.stride(speed,length-distance);
            distance=min(length,distance+speed);
            var horse=path.target(distance);var cart=path.line().at(from,distance);
            double behind=hypot(horse.x()-cart.x(),horse.z()-cart.z());
            check(behind>2.4&&behind<7,"overlapping wheel");
            double delta=hypot(horse.x()-previous.x(),horse.z()-previous.z());
            check(delta<=.66,"hoof speed");
            double high=ground(horse.x(),horse.z());
            if(abs(high-y)>1.001)throw new AssertionError("rise "+high+" at "+horse);
            check(distance<gap||horse.equals(path.line().at(from,distance-path.gap())),"cut corner");
            previous=horse;y=high;steps++;
        }
        check(previous.equals(path.target(length))&&Hitch.at(1-from,from,new Vec3(previous.x(),y,previous.z()))==null,
                "reversed without walking around the carriage");
        runs++;
    }
    private static void stand(int from){
        int to=1-from;
        check(serves(from,to)&&Waystation.fare(from,to)==2&&total(2,false)==2&&total(2,true)==3,"coach fares");
        var q=new Quote(P,H,4,from,to);
        check(option(from,to,null,null)==Offer.NONE&&option(from,to,H,null)==Offer.PARK&&
                option(from,to,H,q)==Offer.READY&&option(to,from,H,q)==Offer.PARK&&
                option(from,to,Q,q)==Offer.PARK&&!q.equals(new Quote(P,H,5,from,to))&&
                !q.equals(new Quote(Q,H,4,from,to)),"ticket substitution");
        for(double d:new double[]{-4,0,1,2.59,6.51,64})check(Hitch.at(from,to,pitch(from,d,0))==null,"wrong side");
        check(Hitch.at(from,to,null)==null&&Hitch.at(from,to,pitch(from,4,2.2))==null&&
                Hitch.at(from,to,pitch(from,4,0).add(0,3,0))==null,"remote or off road");
        for(double d:new double[]{2.61,3.5,4,5.5,6.49})for(double s:new double[]{-2,0,2})stride(from,d,s);
    }
    private static void accounts(){
        var b=new VoyageBook();
        b.credit(P,16);
        check(b.mounts.buy(b,P,H,b.coins(P)),"purchase");
        b.atMarket(0);
        var salt=Freight.Good.SALT;
        check(b.trade(P,b.market().revision,salt.home,salt,0,Freight.Cord.BLUE)==Freight.Result.BOUGHT,"salt");
        var bale=b.market().pack(P).get(0);
        check(b.moveMountCargo(P,H,b.market().revision,bale.serial(),true)==SaddleFreight.Result.MOVED,"stow");
        var view=b.land.preview(P,H,LandLedger.Stop.NORTH,0,1,b.grainPrice(0));
        check(LandLedger.transaction(b,P,H,LandLedger.Stop.NORTH,0,view,b.coins(P),LandLedger.Action.ACCEPT),"grain");
        long purse=b.coins(P);
        b.credit(P,-total(Waystation.fare(0,1),true));
        for(int i=0;i<3;i++){
            var old=b.save(new CompoundTag());
            b=VoyageBook.read(old.copy());
            check(!b.locked()&&!b.isDirty()&&old.equals(b.save(new CompoundTag()))&&H.equals(b.mounts.owned(P))&&
                    b.coins(P)==purse-3&&b.land.carryingFeed(H)&&b.land.count(H)==1&&
                    b.market().pack(P).isEmpty()&&b.market().pack(H).size()==1&&b.market().pack(H).get(0).equals(bale),
                    "manifest changed on save/load");
        }
        check(!b.mounts.lost(b,Q,H)&&b.mounts.lost(b,P,H)&&!b.mounts.lost(b,P,H),"double loss");
        b=VoyageBook.read(b.save(new CompoundTag()));
        check(!b.locked()&&b.mounts.owned(P)==null&&b.land.count(H)==0&&b.market().pack(P).isEmpty()&&
                b.market().pack(H).isEmpty()&&b.coins(P)==purse-3,"resurrected horse, cargo or money");
    }
    public static void main(String[] args){
        for(var s:CoachMotion.services())if(s.from()+s.to()!=1)
            check(!serves(s.from(),s.to())&&option(s.from(),s.to(),H,null)==Offer.NONE,"unrelated route");
        stand(0);stand(1);accounts();
        System.out.println("CoachLeadCheck OK pitches="+runs+" strides="+steps+" ground="+surfaces.size()+
                " reloads=3 silver=3 horse=1 feed=1 salt=1 loss=1");
    }
}
