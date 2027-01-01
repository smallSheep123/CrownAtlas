package cn.crownatlas;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import static cn.crownatlas.EscortLedger.*;
import static cn.crownatlas.GreenBounty.*;

/** Rule and compressed-save checks. RoadWatch validates the actual body and damage source in game. */
public final class GreenBountyCheck {
    private static final UUID A=new UUID(119,1),B=new UUID(119,2),ZERO=new UUID(0,0);
    private static final String KEY="greenBounty",PREV="beforeGreenBounty";
    private static int checks,loads;
    private static void check(boolean ok,String why){
        if(!ok)throw new AssertionError(why);
        checks++;
    }
    private static CompoundTag zip(CompoundTag tag)throws IOException{
        var out=new ByteArrayOutputStream();
        NbtIo.writeCompressed(tag,out);loads++;
        return NbtIo.readCompressed(new ByteArrayInputStream(out.toByteArray()));
    }

    private VoyageBook book=new VoyageBook();
    private RoadCamp camp=new RoadCamp();
    private CompoundTag purse(){return book.save(new CompoundTag());}
    private CompoundTag post(){return camp.save(new CompoundTag());}
    private Offer offer(){return quote(book,camp,A);}
    private void reload()throws IOException{
        var b=purse();var c=post();
        book=VoyageBook.read(zip(b));camp=RoadCamp.read(zip(c));
        check(!book.locked()&&camp.count()>=0&&purse().equals(b)&&post().equals(c),"round trip");
    }
    private void sign(long now){
        var q=offer();long silver=book.coins(A);
        check(status(book,camp,A)==Status.OPEN&&!accept(book,camp,B,q,now),"wrong signer");
        check(accept(book,camp,A,q,now)&&book.isDirty()&&camp.isDirty(),"sign");
        check(status(book,camp,A)==Status.TAKEN&&!accept(book,camp,A,q,now)&&
                !collect(book,camp,A,q,now)&&book.coins(A)==silver,"repeated signature");
    }
    private boolean strike(int slot,float hp,boolean mine,long now){
        float previous=camp.hp(slot);
        camp.report(slot,hp,0,now);
        return witness(book,camp,A,slot,previous,hp,mine,now);
    }
    private void finish(long now,boolean mine){
        camp.report(3,0,0,now-2);
        camp.report(4,0,0,now-1);
        check(strike(5,0,mine,now)&&status(book,camp,A)==Status.READY,"last blow");
    }
    private void legacy()throws IOException{
        var old=purse();var plain=post();
        check(old.getInt("version")==1&&!old.contains(KEY)&&!old.contains(PREV)&&
                plain.getInt("format")==1&&!plain.contains("site")&&!plain.contains("raised"),"unused extension");
        check(offer()!=null&&!accept(book,camp,A,null,1)&&!strike(3,0,true,2),"unsigned fight");
        camp.report(4,0,0,3);camp.report(5,0,0,4);
        var empty=post();
        reload();
        check(purse().equals(old)&&post().equals(empty)&&empty.getInt("format")==1&&offer()==null&&
                status(book,camp,A)==Status.QUIET&&!book.account(A),"retroactive bounty");
        check(camp.returnIfAway(48004,true,false)&&camp.patrol.deploy(B,48005,true),"legacy patrol");
        var guarded=post();
        reload();
        check(guarded.getInt("format")==2&&post().equals(guarded)&&purse().equals(old),"legacy patrol changed");
        sign(48006);
        check(post().getInt("format")==3&&post().getCompound("watch").equals(guarded.getCompound("watch"))&&
                purse().getInt("version")==23&&purse().getInt(PREV)==1,"wrapper or patrol lost");
        reload();
    }
    private void patrol(boolean personal,boolean local)throws IOException{
        sign(10);
        camp.report(3,0,0,20);camp.report(4,0,0,21);
        check(strike(5,2,personal,22)==personal&&offer()==null,"first wound");
        check(camp.patrol.deploy(B,30,false),"deploy patrol");
        reload();
        if(local)check(strike(5,0,false,170)==personal,"local patrol finish");
        else check(camp.patrol.update(170,camp,false),"distant patrol round");
        reload();
        check(camp.count()==0&&book.coins(A)==6&&status(book,camp,A)==
                (local&&personal?Status.READY:Status.QUIET),"unearned or missing patrol credit");
    }
    private void escort()throws IOException{
        sign(10);
        var c=book.escorts.view(A);
        check(book.escorts.act(book,A,Place.FARM,Act.START,0,c.revision,6,11,2,true)==Answer.OK,"start freight");
        c=book.escorts.live(A);
        check(book.escorts.act(book,A,Place.FIELD,Act.STOP,0,c.revision,6,12,2,true)==Answer.OK,"pause freight");
        check(status(book,camp,A)==Status.ESCORT&&offer()==null&&!strike(3,0,true,13),"escort contribution");
        check(book.escorts.act(book,A,Place.FIELD,Act.ABORT,0,c.revision,6,14,2,true)==Answer.OK,"abort freight");
        reload();
        check(status(book,camp,A)==Status.TAKEN&&book.coins(A)==6,"paused ticket lost");
        camp.report(4,0,0,15);
        check(!strike(5,0,false,16)&&offer()==null,"freight hit counted later");
    }
    private void splitSave(boolean restoreCamp)throws IOException{
        sign(10);
        var signed=purse();var full=post();
        check(strike(3,18,true,11),"first personal hit");
        reload();
        var ticket=purse().getCompound(KEY);var wounded=post();
        check(ticket.hasUUID("strike")&&wounded.hasUUID("strike")&&
                ticket.getUUID("strike").equals(wounded.getUUID("strike")),"unpaired witness");
        if(restoreCamp)camp=RoadCamp.read(zip(full));
        else book=VoyageBook.read(zip(signed));
        check(camp.hp(3)==(restoreCamp?20:18)&&!book.locked(),"wrong rollback fixture");
        camp.report(3,0,0,12);camp.report(4,0,0,13);
        check(!strike(5,0,false,14)&&camp.count()==0,"patrol completed a split receipt");
        reload();
        check(offer()==null&&book.coins(A)==6,"payment from a split save");
    }
    private void proof()throws IOException{
        sign(10);
        var original=purse();
        var foreign=new RoadCamp();foreign.report(3,18,0,11);
        check(!witness(book,foreign,A,3,20,18,true,11)&&!witness(book,camp,A,3,20,18,true,11),"wrong post or unreported hit");
        camp.report(3,18,0,11);
        for(int slot:new int[]{-1,0,2,4,MULE})
            check(!witness(book,camp,A,slot,20,18,true,11),"unrelated slot");
        for(float hp:new float[]{Float.NaN,Float.POSITIVE_INFINITY,21,18,17})
            check(!witness(book,camp,A,3,hp,18,true,11),"invalid damage");
        check(!witness(book,camp,B,3,20,18,true,11)&&!witness(book,camp,A,3,20,18,true,9)&&
                !witness(book,camp,A,3,20,17,true,11)&&purse().equals(original),"unrelated damage");
        check(witness(book,camp,A,3,20,18,true,11)&&!witness(book,camp,A,3,20,18,true,11)&&offer()==null,
                "hit repeated or paid early");
        reload();
        var live=post();var wounded=purse();
        finish(40,false);
        var q=offer();var ready=purse();
        var before=VoyageBook.read(zip(wounded));
        check(quote(before,camp,A)==null&&!collect(before,camp,A,q,41),"partial save invented completion");
        check(!collect(book,camp,B,q,41)&&!collect(book,camp,A,null,41)&&!collect(book,camp,A,q,39)&&
                !collect(book,new RoadCamp(),A,q,41)&&ready.equals(purse()),"invalid payment");
        var stale=RoadCamp.read(zip(live));
        check(status(book,stale,A)==Status.CLOSED&&!collect(book,stale,A,q,41),"camp rolled back");
        reload();
        check(q.equals(offer())&&!camp.returnIfAway(48039,true,false)&&camp.returnIfAway(48040,true,false),
                "unclaimed reward or relief time");
        reload();
        var later=offer();
        check(!collect(book,camp,A,q,48041)&&!accept(book,camp,A,later,48041)&&
                collect(book,camp,A,later,48045)&&book.coins(A)==9,"old award after replacement");
        check(!accept(book,camp,A,offer(),48044),"accepted before last payment");
        sign(48046);
        finish(48050,true);
        check(!collect(book,camp,A,later,48051)&&book.coins(A)==9,"old offer paid a new bounty");
        var earlier=RoadCamp.read(zip(live));
        check(status(book,earlier,A)==Status.CLOSED&&quote(book,earlier,A)==null,"old band restored");
        check(camp.leaveFind(A,B),"independent camp find");
        var current=offer();var cleared=post();
        check(collect(book,camp,A,current,48051)&&book.isDirty()&&book.coins(A)==12,"second band");
        reload();
        check(!collect(book,camp,A,current,48052)&&status(book,camp,A)==Status.PAID&&offer()==null&&
                book.coins(A)==12&&post().equals(cleared)&&book.escorts.live(A)==null,"replay, lost find or phantom escort");
    }
    private void capacity()throws IOException{
        sign(1);finish(5,true);
        var q=offer();
        book.credit(A,Long.MAX_VALUE-8);
        var full=purse();
        check(status(book,camp,A)==Status.FULL&&offer()==null&&!collect(book,camp,A,q,6)&&
                purse().equals(full),"overflow consumed ticket");
        reload();
        book.credit(A,-1);
        check(collect(book,camp,A,offer(),7)&&book.coins(A)==Long.MAX_VALUE,"exact wallet limit");
        reload();
        check(status(book,camp,A)==Status.PAID&&book.coins(A)==Long.MAX_VALUE,"maximum balance lost");
    }
    // NBT FloatTag.equals uses ==. Separate NaN objects read from
    // disk do not compare equal. Preserve the tag type and every bit of
    // this field, then compare the rest of both compounds in full.
    private static boolean preserved(CompoundTag source,CompoundTag result){
        String key="remaining";
        if(!source.contains(key,net.minecraft.nbt.Tag.TAG_FLOAT))return source.equals(result);
        if(!result.contains(key,net.minecraft.nbt.Tag.TAG_FLOAT)||
                Float.floatToRawIntBits(source.getFloat(key))!=Float.floatToRawIntBits(result.getFloat(key)))
            return false;
        var a=source.copy();var b=result.copy();
        a.remove(key);b.remove(key);
        return a.equals(b);
    }
    private void bad(boolean ledger,Consumer<CompoundTag> change)throws IOException{
        var data=ledger?purse():post();change.accept(data);
        var b=ledger?VoyageBook.read(zip(data)):book;
        var c=ledger?camp:RoadCamp.read(zip(data));
        check((ledger?b.locked():c.count()==RoadCamp.BROKEN)&&status(b,c,A)==Status.CLOSED&&
                !collect(b,c,A,offer(),99)&&preserved(data,ledger?b.save(new CompoundTag()):c.save(new CompoundTag())),
                "damaged record consumed or overwritten");
    }
    private static void flight(){
        var same=new Band(A,0);
        var arrow=new Flight(A,same,99,B,100);
        for(long t:new long[]{99,100,299,300,301,Long.MAX_VALUE})
            check(arrow.matches(A,same,99,B,t)==(t>=100&&t<=300),"arrow age "+t);
        check(!arrow.matches(B,same,99,B,100)&&!arrow.matches(A,same,98,B,100)&&
                !arrow.matches(A,same,99,A,100)&&!arrow.matches(A,new Band(A,48000),99,B,100)&&
                !arrow.matches(A,new Band(B,0),99,B,100)&&
                !new Flight(A,same,99,B,98).matches(A,same,99,B,100),"wrong arrow or duty");
    }
    // A v3 band can outlive its contract. A pending receipt must survive
    // a bad camp read, but it cannot pay against a fabricated new band.
    private void closedDisk()throws IOException{
        sign(20);finish(30,true);
        var due=offer();var original=post();var before=purse();long silver=book.coins(A);
        check(original.getInt("format")==3&&due!=null,"ready commission");
        var root=java.nio.file.Files.createTempDirectory("green-commission-");
        var file=root.resolve("picket.dat");
        try{
            var envelope=new CompoundTag();
            envelope.put("data",original);
            NbtIo.writeCompressed(envelope,file.toFile());
            byte[] saved=java.nio.file.Files.readAllBytes(file);
            byte[] truncated=java.util.Arrays.copyOf(saved,8);
            java.nio.file.Files.write(file,truncated);
            var broken=RoadCamp.missing(file);
            check(broken.count()==RoadCamp.BROKEN&&status(book,broken,A)==Status.CLOSED&&
                    quote(book,broken,A)==null&&!collect(book,broken,A,due,40),"stale pay at damaged post");
            broken.setDirty();broken.save(file.toFile());
            check(java.util.Arrays.equals(truncated,java.nio.file.Files.readAllBytes(file))&&
                    book.coins(A)==silver&&purse().equals(before),"truncated camp or purse changed");
            java.nio.file.Files.write(file,saved);
            camp=RoadCamp.read(NbtIo.readCompressed(file.toFile()).getCompound("data"));
            check(original.equals(post())&&status(book,camp,A)==Status.READY,"restored commission");
            check(collect(book,camp,A,offer(),42)&&!collect(book,camp,A,due,43)&&
                    book.coins(A)==silver+PAY,"single payment on restored post");
            reload();
        }finally{
            java.nio.file.Files.deleteIfExists(file);
            java.nio.file.Files.delete(root);
        }
    }
    private void earlierCamp()throws IOException{
        sign(100);
        var backup=RoadCamp.read(zip(post()));
        check(strike(3,18,true,200),"personal hit after backup");
        backup.report(3,0,0,150);backup.report(4,0,0,150);backup.report(5,0,0,150);
        check(backup.returnIfAway(48150,true,false)&&status(book,backup,A)==Status.CLOSED&&
                quote(book,backup,A)==null,"replacement earlier than recorded hit");
        var change=post();
        change.putUUID("strike",B);
        var wrong=RoadCamp.read(zip(change));
        check(wrong.count()==3&&status(book,wrong,A)==Status.CLOSED,"foreign strike");
        bad(false,t->t.putFloat("guard0",19));
        bad(false,t->t.putInt("woundSlot",4));
    }
    private void damaged()throws IOException{
        sign(10);finish(20,true);
        bad(true,t->t.putInt("version",24));
        bad(true,t->t.putInt("version",1));
        bad(true,t->t.remove(KEY));
        bad(true,t->t.putInt(PREV,23));
        bad(true,t->t.getCompound(KEY).putUUID("owner",B));
        bad(true,t->t.getCompound(KEY).remove("strike"));
        bad(true,t->t.getCompound(KEY).putLong("hit",9));
        bad(true,t->t.getCompound(KEY).putLong("paid",19));
        bad(true,t->t.getCompound(KEY).putInt("cleared",20));
        bad(true,t->t.getCompound(KEY).putBoolean("unexpected",false));
        bad(false,t->t.putUUID("site",ZERO));
        bad(false,t->t.remove("raised"));
        bad(false,t->t.putLong("raised",1));
        bad(false,t->t.putInt("format",2));
        bad(false,t->t.putUUID("strike",ZERO));
        bad(false,t->t.remove("remaining"));
        bad(false,t->t.putFloat("remaining",20));
        bad(false,t->t.putFloat("remaining",Float.NaN));
        var nan=post();nan.putFloat("remaining",Float.NaN);
        var changed=zip(nan);
        check(preserved(nan,changed),"NaN lost on disk");
        changed.putFloat("remaining",0);
        check(!preserved(nan,changed),"coerced remaining");
        changed.putDouble("remaining",Double.NaN);
        check(!preserved(nan,changed),"wrong remaining type");
        changed=zip(nan);changed.remove("strike");
        check(!preserved(nan,changed),"missing witness despite NaN");
        bad(false,t->t.putInt("woundSlot",2));
        bad(false,t->t.putInt("woundSlot",MULE));
    }
    public static void main(String[] args)throws IOException{
        flight();
        new GreenBountyCheck().earlierCamp();
        new GreenBountyCheck().closedDisk();
        new GreenBountyCheck().legacy();
        for(boolean personal:new boolean[]{false,true})for(boolean local:new boolean[]{false,true})
            new GreenBountyCheck().patrol(personal,local);
        new GreenBountyCheck().escort();
        new GreenBountyCheck().splitSave(true);
        new GreenBountyCheck().splitSave(false);
        new GreenBountyCheck().capacity();
        new GreenBountyCheck().damaged();
        new GreenBountyCheck().proof();
        System.out.println("GREEN_BOUNTY_OK checks="+checks+" compressed="+loads);
    }
}
