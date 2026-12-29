package cn.crownatlas;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.util.UUID;
import java.util.function.Consumer;
import io.netty.buffer.Unpooled;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;
import net.minecraft.network.FriendlyByteBuf;
import static cn.crownatlas.WhiteSailRelay.Result.*;

/** CPU-only receipt, custody, save compatibility and purse checks. */
public final class QuayRelayCheck {
    private static final UUID A=new UUID(1,2),B=new UUID(3,4);
    private static int checks,rejected;
    static void check(boolean condition){
        checks++;
        if(!condition)throw new AssertionError("failed at check "+checks);
    }
    static VoyageBook restore(VoyageBook old)throws Exception{
        var out=new ByteArrayOutputStream();
        NbtIo.writeCompressed(old.save(new CompoundTag()),out);
        var copy=VoyageBook.read(NbtIo.readCompressed(new ByteArrayInputStream(out.toByteArray())));
        check(!copy.locked()&&!copy.whiteSail.locked());
        return copy;
    }
    static void reject(CompoundTag original,Consumer<CompoundTag> mutate){
        var t=original.copy();
        mutate.accept(t.getCompound(QuayRelay.KEY));
        var book=VoyageBook.read(t);
        check(!book.locked()&&book.whiteSail.locked());
        check(book.whiteSail.active()==0&&!book.whiteSail.arrive(0));
        check(WhiteSailRelay.pay(book,A,1)==UNAVAILABLE);
        long before=book.coins(A);
        book.credit(A,2);
        check(book.coins(A)==before+2);
        check(book.save(new CompoundTag()).get(QuayRelay.KEY).equals(t.get(QuayRelay.KEY)));
        rejected++;
    }
    /** Leaving a conversation transfers nothing. Restore at each possible
     * change of custody, including an old button and two competing players. */
    private static void handovers()throws Exception{
        var book=new VoyageBook();
        check(book.whiteSail.arrive(3));
        long first=book.whiteSail.waiting().serial();
        book=restore(book); // Declined, still on the shelf.
        check(book.whiteSail.waiting().serial()==first&&book.whiteSail.depart());
        check(!book.whiteSail.take(A,first));
        book=restore(book); // A normal porter is midway to the crane.
        check(book.whiteSail.withPorter().serial()==first&&book.whiteSail.unload());
        check(WhiteSailRelay.pay(book,A,first)==TAKEN&&book.coins(A)==6&&book.whiteSail.active()==0);

        check(book.whiteSail.arrive(4));
        long second=book.whiteSail.waiting().serial();
        check(book.whiteSail.take(A,second));
        book=restore(book); // One offline holder must not block the next arrival.
        check(book.whiteSail.arrive(5)&&book.whiteSail.depart());
        check(book.whiteSail.giveBack(A,second));
        book=restore(book);
        long third=book.whiteSail.waiting().serial();
        check(third>second&&book.whiteSail.take(B,third)&&book.whiteSail.unload());
        book=restore(book);
        check(WhiteSailRelay.pay(book,A,second)==TAKEN&&WhiteSailRelay.pay(book,A,third)==TAKEN);
        check(WhiteSailRelay.pay(book,B,second)==TAKEN&&WhiteSailRelay.pay(book,B,third)==PAID);
        book=restore(book);
        check(WhiteSailRelay.pay(book,B,third)==TAKEN&&book.coins(A)==6&&book.coins(B)==7);
        check(book.whiteSail.active()==0);
    }
    public static void main(String[] args)throws Exception{
        handovers();
        var wire=new FriendlyByteBuf(Unpooled.buffer());
        try{
            for(var kind:QuayRelay.Kind.values()){
                for(var action:WhiteSailRelay.Action.values()){
                    var offer=new WhiteSailRelay.Offer(action,kind,Long.MAX_VALUE);
                    WhiteSailWire.writeOffer(wire,offer);
                    check(WhiteSailWire.readOffer(wire).equals(offer)&&!wire.isReadable());
                }
                var goal=new WhiteSailRelay.Marker(9887281,kind,WhiteSailRelay.POST);
                for(var result:WhiteSailRelay.Result.values()){
                    var update=new WhiteSailWire.Update(A,goal,result);
                    WhiteSailWire.writeUpdate(wire,update);
                    check(WhiteSailWire.readUpdate(wire).equals(update)&&!wire.isReadable());
                }
            }
            var reset=new WhiteSailWire.Update(A,null,null);
            WhiteSailWire.writeUpdate(wire,reset);
            check(WhiteSailWire.readUpdate(wire).equals(reset)&&!wire.isReadable());
        }finally{wire.release();}
        var first=new VoyageBook();
        check(!first.save(new CompoundTag()).contains(QuayRelay.KEY));
        var q=first.whiteSail;
        check(q.active()==0&&!q.depart()&&!q.unload());
        check(!q.arrive(-1)&&!q.arrive(8));
        check(q.arrive(0)&&!q.arrive(1)&&q.waiting().kind()==QuayRelay.Kind.LETTER);
        long ticket=q.waiting().serial();
        check(!q.take(null,ticket)&&!q.take(A,ticket+1));
        check(q.take(A,ticket)&&!q.take(B,ticket)&&!q.depart());
        check(q.arrive(7)&&q.waiting().kind()==QuayRelay.Kind.HERBS);
        check(!q.take(A,q.waiting().serial())&&q.depart()&&!q.depart());
        check(q.arrive(4)&&q.active()==3);
        check(WhiteSailRelay.pay(first,B,ticket)==TAKEN&&first.coins(B)==6);
        check(WhiteSailRelay.pay(first,A,ticket+1)==TAKEN&&first.coins(A)==6);
        var saved=first.save(new CompoundTag());
        var loaded=restore(first);
        var v=loaded.whiteSail;
        check(v.carried(A).equals(q.carried(A))&&v.waiting().equals(q.waiting())
                &&v.withPorter().equals(q.withPorter()));
        check(!v.giveBack(B,ticket)&&!v.giveBack(A,ticket+1));
        check(v.giveBack(A,ticket)&&!v.giveBack(A,ticket)&&v.carried(A)==null);
        check(WhiteSailRelay.pay(loaded,A,ticket)==TAKEN&&loaded.coins(A)==6);
        check(v.unload()&&!v.unload()&&v.depart()&&v.unload());
        long returned=v.waiting().serial();
        check(v.waiting().source()==0&&returned!=ticket&&!v.take(A,ticket));
        check(v.take(A,returned)&&!v.take(B,returned));
        check(WhiteSailRelay.pay(loaded,A,returned)==PAID&&loaded.coins(A)==7);
        check(WhiteSailRelay.pay(loaded,A,returned)==TAKEN&&loaded.coins(A)==7);
        var after=restore(loaded);
        check(after.coins(A)==7&&after.whiteSail.active()==0);
        check(WhiteSailRelay.pay(after,A,returned)==TAKEN&&after.coins(A)==7);
        check(after.whiteSail.arrive(5));
        long again=after.whiteSail.waiting().serial();
        check(again!=returned&&after.whiteSail.take(A,again));
        check(WhiteSailRelay.pay(after,A,returned)==TAKEN&&after.coins(A)==7);
        check(WhiteSailRelay.pay(after,A,again)==PAID&&after.coins(A)==8);
        after.credit(B,Long.MAX_VALUE-after.coins(B));
        var r=after.whiteSail;
        check(r.arrive(6)&&r.take(B,r.waiting().serial()));
        long unpaid=r.carried(B).serial();
        check(WhiteSailRelay.pay(after,B,unpaid)==UNAVAILABLE&&r.carried(B).serial()==unpaid);
        try{r.complete(B,unpaid,()->{throw new IllegalStateException("no credit");});check(false);}
        catch(IllegalStateException expected){check(r.carried(B).serial()==unpaid);}
        check(r.giveBack(B,unpaid)&&r.depart()&&r.unload()&&r.active()==0);
        reject(saved,t->t.putInt("version",2));
        reject(saved,t->t.putInt("issued",5));
        reject(saved,t->t.putLong("issued",-1));
        reject(saved,t->t.putLong("issued",2));
        reject(saved,t->t.remove("desk"));
        reject(saved,t->t.putString("holders","0"));
        reject(saved,t->t.getCompound("porter").putLong("ticket",0));
        reject(saved,t->t.getCompound("porter").putLong("ticket",ticket));
        reject(saved,t->t.getCompound("porter").putUUID("owner",A));
        reject(saved,t->t.getCompound("porter").putInt("source",8));
        reject(saved,t->t.getCompound("porter").putInt("source",-1));
        reject(saved,t->t.getList("holders",Tag.TAG_COMPOUND).getCompound(0).remove("owner"));
        reject(saved,t->t.getList("holders",Tag.TAG_COMPOUND).getCompound(0).putIntArray("owner",new int[3]));
        reject(saved,t->{
            var held=t.getList("holders",Tag.TAG_COMPOUND);
            var extra=held.getCompound(0).copy();
            extra.putLong("ticket",4);t.putLong("issued",4);held.add(extra);
        });
        var raw=saved.copy();
        raw.putString(QuayRelay.KEY,"future");
        var future=VoyageBook.read(raw);
        check(!future.locked()&&future.whiteSail.locked());
        check(future.save(new CompoundTag()).getString(QuayRelay.KEY).equals("future"));
        var busy=new VoyageBook();
        var c=busy.whiteSail;
        for(int n=0;n<QuayRelay.CAPACITY;n++){
            check(c.arrive(n%8)&&c.take(new UUID(0,n+1),c.waiting().serial()));
        }
        check(!c.arrive(0)&&restore(busy).whiteSail.active()==QuayRelay.CAPACITY);
        reject(busy.save(new CompoundTag()),t->{
            t.putLong("issued",QuayRelay.CAPACITY+1);
            t.put("porter",new QuayRelay.Bag(QuayRelay.CAPACITY+1,1).save());
        });
        for(int n=0;n<QuayRelay.CAPACITY;n++){
            UUID id=new UUID(0,n+1);
            check(c.giveBack(id,c.carried(id).serial()));
        }
        for(int n=0;n<QuayRelay.CAPACITY;n++)check(c.depart()&&c.unload());
        var sizeBefore=busy.save(new CompoundTag()).toString().length();
        for(int i=0;i<50_000;i++)check(c.arrive(i%8)&&c.depart()&&c.unload());
        var sizeAfter=busy.save(new CompoundTag()).toString().length();
        check(c.active()==0&&sizeAfter-sizeBefore<=3);
        int old=0;
        for(String path:args){
            var disk=NbtIo.readCompressed(new File(path)).getCompound("data");
            var previous=VoyageBook.read(disk);
            check(!previous.locked()&&!previous.whiteSail.locked());
            // Normalize optional vessel fields introduced since these saves.
            if(previous.whiteSail.active()==0)check(previous.whiteSail.arrive(3));
            else check(disk.contains(QuayRelay.KEY,Tag.TAG_COMPOUND));
            var before=previous.save(new CompoundTag());
            var next=restore(previous);
            var data=next.save(new CompoundTag());
            check(data.get(QuayRelay.KEY).equals(before.get(QuayRelay.KEY)));
            check(data.get("vessels").equals(before.get("vessels"))&&data.get("purses").equals(before.get("purses")));
            old++;
        }
        System.out.printf("WHITE_SAIL checks=%d old=%d malformed=%d cycles=50000 cap=%d growth=%d%n",
                checks,old,rejected,QuayRelay.CAPACITY,sizeAfter-sizeBefore);
    }
}
