package cn.crownatlas;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import static cn.crownatlas.MarchDelivery.Kind.SEED;
import static java.lang.Math.*;

/** Goldvale and Greenfield must agree on the same deed, including when its
 * body is out of sight or remains unloaded for several login cycles. */
public final class GoldSaddleCheck {
    private static final UUID RIDER=new UUID(205,1),A=new UUID(205,2),B=new UUID(205,3);
    private static int tests,reads;
    private static void check(boolean ok,String problem){
        if(!ok)throw new AssertionError(problem);
        tests++;
    }
    private static VoyageBook reload(VoyageBook b)throws IOException{
        var bytes=new ByteArrayOutputStream();
        var saved=b.save(new CompoundTag());
        NbtIo.writeCompressed(saved,bytes);
        var copy=VoyageBook.read(NbtIo.readCompressed(new ByteArrayInputStream(bytes.toByteArray())));
        check(!copy.locked()&&!copy.isDirty()&&saved.equals(copy.save(new CompoundTag())),"receipt changed");
        reads++;
        return copy;
    }
    private static void route(){
        var west=CoachMotion.station(123,115);
        var east=CoachMotion.station(123,134);
        check(round(CoachMotion.route(115,123).length())==1573&&east.x()-west.x()==240&&east.z()==west.z(),
                "road survey changed");
        check(Waystation.fare(115,123)==3&&Waystation.fare(123,134)==3&&SaddleBook.PRICE==12,
                "advertised purse changed");
        check(!CoachLead.serves(115,123)&&!CoachLead.serves(123,115)&&!CoachLead.serves(123,134)&&
                !CoachLead.serves(134,123)&&CoachLead.serves(0,1),"wrong horse carrier");
        for(var site:SaddleYard.GOLD_PITCHES){
            var buyer=site.add(0,.5,-3);
            check(SaddleYard.gold(site)&&SaddleYard.atPitch(buyer,site)&&
                    !SaddleYard.atPitch(buyer.add(0,0,-2),site),"buy from a distance");
            check(hypot(site.x-east.x(),site.z-east.z())<8&&east.y()-site.y==.5&&
                    site.z-east.z()>4&&east.yaw()==-90,"carriage or driver blocked");
            for(var other:SaddleYard.PITCHES){
                check(!SaddleYard.gold(other)&&SaddleYard.atPitch(other.add(-3,0,0),other)&&
                        !SaddleYard.atPitch(other,site)&&!SaddleYard.atPitch(site,other),"site leak");
            }
            double top=Double.NEGATIVE_INFINITY;
            for(int x=(int)floor(site.x-.72);x<ceil(site.x+.72);x++)
                for(int z=(int)floor(site.z-.72);z<ceil(site.z+.72);z++){
                    var ground=Atlas.at(x,z);
                    check(!ground.water()&&!ground.span(),"wet pitch");
                    top=max(top,ground.y()+(ground.step()?1.5:1));
                }
            check(abs(top-site.y)<=.65,"unsafe shoulder "+site+" top="+top);
            check(CoachLead.Hitch.at(123,134,site)==null,"remote hitch");
        }
    }
    private static void seeds(VoyageBook b,int day){
        long t=24000L*day+1500;
        var before=b.coins(RIDER);
        var q=b.parcels.quote(b,RIDER,SEED.stall,true,t);
        check(q!=null&&q.action()==MarchDelivery.Action.TAKE&&b.parcels.commit(b,RIDER,SEED.stall,true,t,q)&&
                b.coins(RIDER)==before&&RoadLoad.parcels(b,RIDER)==6000,"fail to take seed");
        var pay=b.parcels.quote(b,RIDER,SEED.driver,true,t+8000);
        check(pay!=null&&pay.action()==MarchDelivery.Action.DELIVER&&
                b.parcels.commit(b,RIDER,SEED.driver,true,t+8000,pay)&&
                !b.parcels.commit(b,RIDER,SEED.driver,true,t+8000,pay)&&
                b.coins(RIDER)==before+7&&RoadLoad.parcels(b,RIDER)==0,"failed or repeated sale");
    }
    private static void roundTrip()throws IOException{
        var b=new VoyageBook();
        check(b.coins(RIDER)==6&&!b.mounts.buy(b,RIDER,A,6),"new purse");
        seeds(b,0);
        b=reload(b);
        check(b.coins(RIDER)==13&&!b.mounts.buy(b,RIDER,A,12)&&b.mounts.buy(b,RIDER,A,13)&&
                !b.mounts.buy(b,RIDER,A,13)&&b.coins(RIDER)==1,"purchase after walking");
        b=reload(b);
        check(A.equals(b.mounts.owned(RIDER))&&b.coins(RIDER)==1&&!new SaddleYard.Sightings().canSell(b.mounts,RIDER),
                "deed and seed receipt not saved together");

        // Earn another horse's price through later deliveries, then load a
        // real bale. Neither an unload nor another stall grants a new horse.
        seeds(b,1);seeds(b,2);
        b.atMarket(0);
        var salt=Freight.Good.SALT;
        check(b.trade(RIDER,b.market().revision,salt.home,salt,0,Freight.Cord.BLUE)==Freight.Result.BOUGHT,"salt");
        var bale=b.market().pack(RIDER).get(0);
        check(b.moveMountCargo(RIDER,A,b.market().revision,bale.serial(),true)==SaddleFreight.Result.MOVED,"saddlebag");
        long price=b.coins(RIDER);
        check(price>=SaddleBook.PRICE,"second sale not affordable");
        for(int n=0;n<3;n++){
            b=reload(b);
            var seen=new SaddleYard.Sightings();
            check(!seen.canSell(b.mounts,RIDER)&&!b.mounts.buy(b,RIDER,B,price)&&!b.mounts.lost(b,RIDER,B)&&
                    !b.isDirty()&&b.mounts.matches(RIDER,RIDER,RIDER,A)&&b.market().pack(A).size()==1&&
                    b.market().pack(A).get(0).equals(bale)&&b.market().pack(B).isEmpty()&&b.coins(RIDER)==price,
                    "other stall recalled, replaced or charged");
        }
        check(b.mounts.lost(b,RIDER,A)&&!b.mounts.lost(b,RIDER,A)&&b.mounts.buy(b,RIDER,B,price),
                "only death releases a new purchase");
        b=reload(b);
        check(B.equals(b.mounts.owned(RIDER))&&b.coins(RIDER)==price-12&&b.market().pack(A).isEmpty()&&
                b.market().pack(B).isEmpty(),"resurrected cargo");
    }
    public static void main(String[] args)throws IOException{
        route();roundTrip();
        System.out.println("GOLD_SADDLE_OK checks="+tests+" compressed="+reads+" walk=1573 street=240 pitch=3 price=12 silver=1");
    }
}
