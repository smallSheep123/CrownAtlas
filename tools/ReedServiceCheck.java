package cn.crownatlas;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;
import static cn.crownatlas.ReedService.Rank.*;

/** No world, currency, roster or console commands. Exercise the single
 * desk's server decisions and the complete compressed NBT boundary. */
public final class ReedServiceCheck {
    private static final UUID ZERO=new UUID(0,0),ME=new UUID(56,1),OTHER=new UUID(56,2);
    private static final UUID A=new UUID(56,3),B=new UUID(56,4),C=new UUID(56,5);
    private static int checks,reads,rejected;
    private static void check(boolean pass,String reason){
        if(!pass)throw new AssertionError(reason);
        checks++;
    }
    private static ReedService renew(ReedService s)throws IOException{
        var out=new ByteArrayOutputStream();
        NbtIo.writeCompressed(s.save(),out);
        var t=NbtIo.readCompressed(new ByteArrayInputStream(out.toByteArray()));
        var resumed=ReedService.read(ME,t);
        check(resumed.save().equals(s.save()),"changed after reload");
        reads++;return resumed;
    }
    private static void reject(ReedService s,Consumer<CompoundTag> spoil){
        var t=s.save();spoil.accept(t);var before=t.copy();
        try{ReedService.read(ME,t);throw new AssertionError("accepted "+t);}
        catch(IllegalArgumentException expected){rejected++;}
        check(before.equals(t),"mutated bad record");
    }
    private static void first(int side)throws IOException{
        int foe=3-side;
        var s=renew(ReedService.civilian(ME));
        check(s.rank()==CIVILIAN&&s.mayBack(A,side)&&s.mayBack(A,foe),"free traveller");
        check(!s.witness(ME,A,side,foe,20,0)&&!s.settle(A,side)&&s.rank()==CIVILIAN,"temporary assistance");
        check(!s.enlist(A,side,0,true)&&!s.enlist(A,side,-foe,false)&&!s.enlist(A,side,foe,false)&&
                !s.enlist(ZERO,side,0,false)&&!s.enlist(null,side,0,false),"stale desk or opposite flag");
        check(s.enlist(A,side,0,false)&&!s.enlist(A,side,0,false)&&s.rank()==RECRUIT,"opt in once");
        s=renew(s);
        check(!s.mayBack(A,foe)&&!s.mayBack(B,foe)&&!s.retire(A,side,false)&&!s.retire(A,foe,true),"active banner");
        check(!s.promote(side)&&!s.settle(A,side)&&s.merit()==0,"passage, supplies and unattended win");
        check(!s.witness(OTHER,A,side,foe,20,15)&&!s.witness(ME,A,0,foe,20,15)&&
                !s.witness(ME,A,-side,foe,20,15)&&!s.witness(ME,A,foe,side,20,15)&&
                !s.witness(ME,A,side,side,20,15),"other players and friends");
        for(float invalid:new float[]{-1,10,20,Float.NaN,Float.POSITIVE_INFINITY})
            check(!s.witness(ME,A,side,foe,10,invalid),"no injury");
        check(s.witness(ME,A,side,foe,20,19)&&!s.witness(ME,A,side,foe,19,4),"one witness");
        s=renew(s);
        check(A.equals(s.pending())&&!s.settle(B,side)&&!s.settle(A,0)&&!s.retire(A,side,true)&&
                !s.withdraw(B)&&!s.witness(ME,B,side,foe,20,0),"cannot redirect pending credit");
        check(s.withdraw(A)&&!s.withdraw(A)&&!renew(s).settle(A,side)&&s.merit()==0,"explicit withdrawal");
        check(s.witness(ME,A,side,foe,4,0),"new action after rejoining");
        s=renew(s);
        check(s.settle(A,side)&&s.won(A)&&s.merit()==1&&s.rank()==RECRUIT&&s.canPromote(),"win while away");
        check(!s.promote(foe)&&s.promote(side)&&!s.promote(side)&&s.rank()==REGULAR,"optional promotion");
        s=renew(s);
        check(!s.settle(A,side)&&!s.witness(ME,A,side,foe,20,0)&&s.merit()==1,"no replay");
        check(s.retire(A,side,true)&&!s.serving()&&s.rank()==RETIRED&&s.merit()==1&&!s.canPromote(),"peaceful retirement");
        s=renew(s);
        check(!s.mayBack(A,foe)&&!s.enlist(A,foe,0,false)&&s.enlist(A,side,0,false)&&s.rank()==REGULAR&&
                !s.witness(ME,A,side,foe,20,0)&&s.retire(A,side,true),"same-batch lock and no reset");
        check(s.mayBack(B,foe)&&s.enlist(B,foe,0,false)&&s.banner()==foe&&s.rank()==RECRUIT&&
                s.won(A)&&s.merit()==0&&!s.promote(foe),"new flag, old history, no transferred promotion");
        check(s.witness(ME,B,foe,side,20,14)&&s.settle(B,side)&&!s.won(B),"defeat closes the record");
        s=renew(s);
        check(!s.settle(B,foe)&&!s.witness(ME,B,foe,side,10,0)&&s.merit()==0,"no changed result");
        check(s.witness(ME,C,foe,side,20,16)&&s.settle(C,foe)&&renew(s).merit()==1,"new campaign");
    }
    private static void malformed(){
        var s=ReedService.civilian(ME);
        reject(s,t->t.putUUID("player",OTHER));
        reject(s,t->t.putInt("v",2));
        reject(s,t->t.putInt("banner",3));
        reject(s,t->t.putBoolean("serving",true));
        reject(s,t->t.putUUID("retiredAt",A));
        reject(s,t->t.putBoolean("promoted",true));
        check(s.enlist(A,1,1,false)&&s.witness(ME,A,1,2,20,3),"test roster");
        reject(s,t->t.putUUID("pending",ZERO));
        reject(s,t->t.putUUID("retiredAt",A));
        check(s.settle(A,1)&&s.promote(1),"test promotion");
        reject(s,t->t.putUUID("pending",A));
        reject(s,t->t.putInt("banner",2));
        reject(s,t->t.getList("results",Tag.TAG_COMPOUND).getCompound(0).putInt("result",0));
        reject(s,t->t.getList("results",Tag.TAG_COMPOUND).getCompound(0).putUUID("battle",ZERO));
        reject(s,t->{var rows=t.getList("results",Tag.TAG_COMPOUND);rows.add(rows.get(0).copy());});
        check(s.retire(A,1,true),"test retirement");
        reject(s,t->t.remove("retiredAt"));
        reject(s,t->t.putUUID("retiredAt",ZERO));
    }
    public static void main(String[] args)throws IOException{
        first(1);first(2);malformed();
        System.out.printf("REED_SERVICE_OK checks=%d compressed=%d rejected=%d%n",checks,reads,rejected);
    }
}
