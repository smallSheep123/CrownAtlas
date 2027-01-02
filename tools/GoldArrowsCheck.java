package cn.crownatlas;

import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import static cn.crownatlas.GoldArrows.*;

/** The local desk reserves room with RoadKit before committing its one-use
 * quote. Actual stacks and load are checked by AtlasSmokeGoldArrows. */
public final class GoldArrowsCheck {
    private static final UUID OWNER=new UUID(206,1),GUEST=new UUID(206,2),DRIVER=new UUID(206,3);
    private static int checks;
    private static void check(boolean ok,String why){
        if(!ok)throw new AssertionError("Goldvale arrows: "+why);
        checks++;
    }
    private static Waystation.Offer desk(int from,int to,int silver,boolean busy){
        return new Waystation.Offer(3108,91,DRIVER,4,from,to,silver,3,false,busy);
    }
    private static Quote offer(VoyageBook book,Waystation.Offer d){
        return new Quote(book,OWNER,d,400);
    }
    public static void main(String[] args){
        check(PRICE==1&&SandArms.Product.ARROWS.kit==EscortLedger.Act.ARROWS&&COUNT==12&&
                COUNT==WestArrows.COUNT,"one ordinary West Pass bundle");
        var d=desk(123,134,1,false);
        check(serves(d)&&Waystation.Board.at(123,134).here()!=null&&
                !MarchDelivery.Kind.coach(Waystation.id(123,134)),"real eastbound desk");
        var b=new VoyageBook();b.credit(OWNER,-5);
        var snapshot=b.save(new CompoundTag());
        for(var other:new Waystation.Offer[]{desk(123,115,1,false),desk(123,-1,1,false),
                desk(134,123,1,false),desk(115,123,1,false),desk(134,135,1,false)}){
            check(!serves(other)&&!offer(b,other).debit(b,OWNER,other,410,true)&&
                    !offer(b,d).debit(b,OWNER,other,410,true),"different station "+other.to());
        }
        var busy=desk(123,134,1,true);
        check(!offer(b,busy).debit(b,OWNER,busy,410,true),"busy");
        check(!offer(b,d).debit(b,GUEST,d,410,true),"another customer");
        check(!offer(b,d).debit(b,OWNER,desk(123,134,1,false),410,true),"copied session");
        check(!offer(b,d).debit(b,OWNER,d,399,true)&&!offer(b,d).debit(b,OWNER,d,1281,true),"clock");
        var full=offer(b,d);
        check(!full.debit(b,OWNER,d,410,false)&&!full.debit(b,OWNER,d,411,true),"full pack and retry");
        var other=VoyageBook.read(snapshot.copy());
        check(!other.locked()&&!offer(b,d).debit(other,OWNER,d,410,true)&&other.coins(OWNER)==1,"reopened world");
        var stale=offer(b,d);
        b.credit(OWNER,1);
        check(!stale.debit(b,OWNER,d,410,true),"changed balance");
        b.credit(OWNER,-1);
        check(snapshot.equals(b.save(new CompoundTag())),"failed checks charged a fee");
        var live=offer(b,d);
        check(live.debit(b,OWNER,d,410,true)&&b.coins(OWNER)==0,"last silver");
        var low=desk(123,134,0,false);
        check(!offer(b,low).debit(b,OWNER,low,415,true),"no funds");
        var read=VoyageBook.read(b.save(new CompoundTag()));
        check(!read.locked()&&read.coins(OWNER)==0,"unmodified balance format");
        b.credit(OWNER,1);
        check(!live.debit(b,OWNER,d,415,true)&&b.coins(OWNER)==1,"consumed quote after refund");
        System.out.println("GOLD_ARROWS_OK checks="+checks+" from=123 to=134 price="+PRICE+" arrows="+COUNT);
    }
}
