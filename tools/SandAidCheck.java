package cn.crownatlas;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import static cn.crownatlas.SandFront.*;
import static cn.crownatlas.SandAid.*;

/** Only this small rule test sets up wounded files. The first-person
 * route waits for a real arrow or sword and uses the ordinary inputs. */
public final class SandAidCheck {
    private static final UUID A=new UUID(108,1),B=new UUID(108,2);
    private static final long BEGIN=420,WAR=BEGIN+MUSTER,START=WAR+7,AT=START+TICKS,END=WAR+BATTLE;
    private static int checks,rejected;
    private static void check(boolean ok,String expected){
        if(!ok)throw new AssertionError(expected);
        checks++;
    }
    private static CompoundTag zip(CompoundTag t)throws IOException{
        var out=new ByteArrayOutputStream();NbtIo.writeCompressed(t,out);
        return NbtIo.readCompressed(new ByteArrayInputStream(out.toByteArray()));
    }
    private static SandFront read(SandFront f)throws IOException{
        var raw=f.save(new CompoundTag());
        var next=SandFront.read(zip(raw));
        check(!next.locked()&&next.save(new CompoundTag()).equals(raw),"field on disk");
        return next;
    }
    private static VoyageBook read(VoyageBook b)throws IOException{
        var raw=b.save(new CompoundTag());var next=VoyageBook.read(zip(raw));
        check(!next.locked()&&next.save(new CompoundTag()).equals(raw),"purse on disk");return next;
    }
    private static void bad(SandFront f,Consumer<CompoundTag> edit)throws IOException{
        var raw=f.save(new CompoundTag());edit.accept(raw.getCompound("dressing"));
        var broken=SandFront.read(zip(raw));
        check(broken.locked()&&broken.save(new CompoundTag()).equals(raw),"quarantine");
        rejected++;
    }
    private static SandFront start(int side){
        var f=new SandFront();
        check(f.step(BEGIN,true,0)&&f.join(A,side)&&f.step(WAR,true,0),"start");
        return f;
    }
    private static void aid(int side,int slot,int supply,float before)throws IOException{
        var b=new VoyageBook();var f=start(side);
        var old=f.save(new CompoundTag());
        check(!old.contains("dressing")&&!read(f).locked()&&quote(f,b,A,slot,0,supply,START)==null,"legacy, full health");
        check(f.wound(f.batch(),slot,before)&&f.hp(slot)==before,"wound");
        check(quote(f,b,B,slot,0,supply,START)==null&&quote(f,b,A,slot,-1,supply,START)==null&&
                quote(f,b,A,slot,0,-1,START)==null&&quote(f,b,A,slot,0,65,START)==null,"volunteer and hand");
        var bid=quote(f,b,A,slot,0,supply,START);
        check(bid!=null&&bid.batch().equals(f.batch())&&bid.silver()==6,"price");
        check(!finish(f,b,bid,A,slot,before,0,supply,START,AT-1)&&!finish(f,b,bid,A,slot,before,0,supply,START,AT+1),"duration");
        check(!finish(f,b,bid,A,slot,before,1,supply,START,AT)&&!finish(f,b,bid,A,slot,before,0,supply+1,START,AT)&&
                !finish(f,b,bid,B,slot,before,0,supply,START,AT)&&!finish(f,b,bid,A,slot+1,before,0,supply,START,AT)&&
                !finish(f,b,bid,A,slot,before-1,0,supply,START,AT),"changed watch, slot, coat or witness");
        var other=start(side);
        check(other.wound(other.batch(),slot,before)&&!finish(other,b,bid,A,slot,before,0,supply,START,AT),"different battle");
        check(b.coins(A)==6&&f.hp(slot)==before&&f.dressing()==null,"failure took nothing");
        check(finish(f,b,bid,A,slot,before,0,supply,START,AT),"first dressing");
        var stamp=f.dressing();
        check(stamp.before()==before&&stamp.after()==Math.min(20,before+6)&&stamp.after()==f.hp(slot)&&
                stamp.wool()==(supply>0)&&stamp.at()==AT&&stamp.patient()==slot&&stamp.helper().equals(A),"exact recovery");
        check(b.coins(A)==(supply>0?6:5)&&!b.wages.earned(A,f.batch(),side),"no bonus");
        b=read(b);f=read(f);
        check(stamp.equals(f.dressing())&&!finish(f,b,bid,A,slot,f.hp(slot),0,supply,START,AT)&&
                quote(f,b,A,slot,0,supply,AT)==null,"same patient after reload");
        int second=(slot+6)%LIMIT;
        check(f.wound(f.batch(),second,7)&&quote(f,b,A,second,0,supply,AT)==null,"one other friend");
        check(f.wound(f.batch(),slot,0)&&read(f).hp(slot)==0,"wounded again and dead");
        check(f.step(END,true,side)&&f.allegiance(A)==0&&read(f).dressing().equals(stamp)&&
                b.wages.quote(b,f,A,side,END)==null,"neutral truce");
        check(f.step(END+REST,true,0)&&f.dressing()==null&&f.join(A,side)&&f.step(END+REST+MUSTER,true,0)&&
                f.wound(f.batch(),slot,10)&&quote(f,b,A,slot,0,supply,f.tick())!=null,"new battle");
    }
    private static void invalid()throws IOException{
        var f=start(1);var b=new VoyageBook();
        check(f.wound(f.batch(),3,6)&&quote(f,b,A,3,0,0,START)==null,"enemy");
        check(f.wound(f.batch(),0,3)&&f.wound(f.batch(),1,9),"allies");
        b.credit(A,-6);
        check(quote(f,b,A,0,0,0,START)==null,"no credit");
        var bid=quote(f,b,A,0,0,1,START);
        check(bid!=null&&f.wound(f.batch(),0,0)&&!finish(f,b,bid,A,0,0,0,1,START,AT)&&
                quote(f,b,A,0,0,1,AT)==null,"dead during dressing");
        var live=quote(f,b,A,1,0,1,START);
        check(f.wound(f.batch(),1,4)&&finish(f,b,live,A,1,4,0,1,START,AT)&&f.hp(1)==10&&b.coins(A)==0,"current wound");
        bad(f,t->t.remove("before"));
        bad(f,t->t.putFloat("after",21));
        bad(f,t->t.putUUID("batch",B));
        bad(f,t->t.putUUID("helper",B));
        bad(f,t->t.putInt("patient",3));
        bad(f,t->t.putLong("at",END+1));
        bad(f,t->t.putLong("at",WAR-1));
        bad(f,t->t.putBoolean("spare",true));
        f=start(1);
        check(f.wound(f.batch(),1,10),"fresh field");
        var older=quote(f,b,A,1,0,1,START);
        b.credit(A,1);
        check(!finish(f,b,older,A,1,10,0,1,START,AT)&&f.dressing()==null,"purse changed");
        check(f.step(END-1,true,0)&&quote(f,b,A,1,0,1,END-1)==null&&f.step(END,true,0)&&
                quote(f,b,A,1,0,1,END)==null,"truce boundary");
    }
    private static void outcome()throws IOException{
        var f=start(1);
        var b=new VoyageBook();
        check(f.wound(f.batch(),0,10)&&f.wound(f.batch(),3,13),"two lines");
        var noHelp=read(f);
        var bid=quote(f,b,A,0,0,0,START);
        check(finish(f,b,bid,A,0,10,0,0,START,AT)&&f.step(END,true,0)&&noHelp.step(END,true,0),"battle resolved");
        check(read(f).owner()==1&&noHelp.owner()==2&&Waystation.sandQuote(134,123,f,END)==2&&
                Waystation.sandQuote(134,123,noHelp,END)==3,"health influences outcome and actual coach fare");
    }
    public static void main(String[] args)throws IOException{
        for(int i=0;i<LIMIT;i++)for(int n:new int[]{0,1,13})aid(side(i),i,n,n==13?18.5f:7.5f);
        invalid();outcome();
        System.out.println("SAND_AID_OK slots=24 treatments=72 rejected="+rejected+" checks="+checks+" wage=false changedFare=true");
    }
}
