package cn.crownatlas;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import static cn.crownatlas.SandFront.*;

/** One real front, two possible destinations and the same camp order.
 * The isolated first-person journey verifies the item handover itself. */
public final class SandWagonCheck {
    private static final UUID A=new UUID(104,1),B=new UUID(104,2);
    private static final long BEGIN=320,WAR=BEGIN+MUSTER,END=WAR+BATTLE,LAST=END+REST-1;
    private static int checks;
    private static void check(boolean condition,String label){
        if(!condition)throw new AssertionError(label);
        checks++;
    }
    private static CompoundTag zip(CompoundTag tag)throws IOException{
        var out=new ByteArrayOutputStream();
        NbtIo.writeCompressed(tag,out);
        return NbtIo.readCompressed(new ByteArrayInputStream(out.toByteArray()));
    }
    private static VoyageBook reload(VoyageBook old)throws IOException{
        var tag=old.save(new CompoundTag());
        var b=VoyageBook.read(zip(tag));
        check(!b.locked()&&b.save(new CompoundTag()).equals(tag),"purse on disk");
        return b;
    }
    private static SandFront stage(int winner)throws IOException{
        var f=new SandFront();
        var b=new VoyageBook();
        check(f.step(BEGIN,true,0)&&b.fleece.station(b,f,A,BEGIN,123,134)==null,"premature order");
        check(f.step(WAR,true,0)&&b.fleece.station(b,f,A,WAR,135,134)==null,"battle");
        check(f.step(END,true,winner)&&winner==f.owner(),"truce owner");
        var saved=SandFront.read(zip(f.save(new CompoundTag())));
        check(!saved.locked()&&saved.owner()==winner&&f.batch().equals(saved.batch()),"front on disk");
        return saved;
    }
    private static void post(int winner,int to)throws IOException{
        var f=stage(winner);
        var b=new VoyageBook();
        var book=b.fleece;
        boolean open=winner!=(to==123?1:2);
        int fare=Waystation.sandQuote(134,to,f,END);
        int base=to==123?3:4;
        int price=base+(winner==0?3:4);
        check(fare==(open?base:base-1),"discount only on the other road");
        var start=book.station(b,f,A,END,to,134);
        check((start!=null)==open,"losing side buys");
        check(book.station(b,f,A,END,134,to)==null&&book.station(b,f,A,END,to,to==123?115:136)==null,"wrong driver");
        check(book.station(b,f,A,END-1,to,134)==null&&book.station(b,f,A,LAST+1,to,134)==null,"expired");
        var camp=book.quote(b,f,A,END);
        check(camp.price()==2&&b.coins(A)==6&&!b.isDirty(),"camp remains optional");
        if(!open)return;
        int other=to==123?135:123;
        check(start.post()==to&&start.offer().price()==price,"quoted price");
        check(!book.deliver(b,f,B,END,to,134,start)&&!book.deliver(b,f,A,END,other,134,start)&&
                !book.deliver(b,f,A,END,to,134,null)&&!book.pay(b,f,A,END,start.offer()),"session binding");
        check(!book.deliver(b,stage(winner),A,END,to,134,start)&&!book.deliver(b,f,A,LAST+1,to,134,start),"wrong field or time");
        check(!book.deliver(b,f,A,END,to,134,new FleeceOrder.Bid(to,camp)),"camp quote in town");
        check(!book.deliver(b,f,A,END,to,134,new FleeceOrder.Bid(to,new FleeceOrder.Offer(A,f.batch(),6,price+1))),"changed price");
        var local=reload(b);
        check(local.fleece.pay(local,f,A,END,camp)&&local.coins(A)==8&&
                !local.fleece.deliver(local,f,A,END,to,134,start)&&local.fleece.station(local,f,B,END,to,134)==null,
                "camp exhausted order");
        b.credit(A,-fare);
        check(!book.deliver(b,f,A,END,to,134,start)&&b.coins(A)==6-fare,"fare changed wallet");
        var finalOffer=book.station(b,f,A,LAST,to,134);
        check(book.deliver(b,f,A,LAST,to,134,finalOffer)&&!book.deliver(b,f,A,LAST,to,134,finalOffer),"single payment");
        b=reload(b);
        var receipt=FleeceOrder.Receipt.read(b.save(new CompoundTag()).getCompound("sandFleece"));
        check(receipt.silver()==price&&b.coins(A)==6-fare+price&&b.coins(B)==6,"net earnings");
        check(b.fleece.filled(f)&&b.fleece.quote(b,f,B,LAST)==null&&b.fleece.station(b,f,A,LAST,other,134)==null&&
                b.fleece.station(b,f,A,LAST,to,134)==null&&!b.fleece.pay(b,f,A,LAST,camp),"single truce order after reload");
        check(f.step(LAST+1,true,0)&&f.step(LAST+1+MUSTER+BATTLE,true,winner),"second field");
        check(b.fleece.station(b,f,A,f.tick(),to,134)!=null&&!b.fleece.deliver(b,f,A,f.tick(),to,134,finalOffer),
                "next order reopens, no replay");
        var rich=new VoyageBook();
        rich.credit(A,Long.MAX_VALUE-6-price+1);
        check(rich.fleece.quote(rich,f,A,f.tick())!=null&&rich.fleece.station(rich,f,A,f.tick(),to,134)==null,"overflow");
    }
    private static void payroll()throws IOException{
        var f=new SandFront();
        var b=new VoyageBook();
        check(f.step(BEGIN,true,0)&&f.join(A,1)&&f.step(WAR,true,0),"volunteer");
        float hp=f.hp(22);
        check(f.wound(f.batch(),22,0)&&b.wages.witness(b,f,A,f.batch(),22,hp,0,WAR+8)&&f.step(END,true,1),"service");
        var before=b.fleece.station(b,f,A,END,135,134);
        var due=b.wages.quote(b,f,A,1,END);
        check(before!=null&&due!=null&&b.wages.collect(b,f,A,1,END,due),"earned pay");
        check(!b.fleece.deliver(b,f,A,END,135,134,before),"new purse");
        check(b.fleece.deliver(b,f,A,END,135,134,b.fleece.station(b,f,A,END,135,134)),"independent delivery");
        b=reload(b);
        check(b.wages.paid(A,f.batch())&&b.fleece.filled(f)&&b.coins(A)==6+SandWages.WIN+8,"both on disk");
    }
    public static void main(String[] args)throws IOException{
        for(int side=0;side<=2;side++)for(int to:new int[]{123,135})post(side,to);
        payroll();
        System.out.println("SAND_WAGON_OK outcomes=3 posts=2 payroll=true checks="+checks);
    }
}
