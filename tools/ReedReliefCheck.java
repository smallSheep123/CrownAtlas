package cn.crownatlas;

import cn.crownatlas.conflict.Conflict.Phase;
import com.google.gson.JsonParser;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;
import static cn.crownatlas.ReedGateDesk.Action.*;
import static cn.crownatlas.ReedMuster.Stage.*;

/** Receipts are exercised against real service history, not hand-written rank fields. */
public final class ReedReliefCheck {
    private static final long START=100, CYCLE=ReedFront.MUSTER+ReedFront.BATTLE+ReedFront.REST,
            CALL=START+3*CYCLE,WAR=CALL+ReedFront.MUSTER,END=WAR+ReedFront.BATTLE;
    private static final UUID A=new UUID(123,1),OTHER=new UUID(123,2);
    private static int checks,reads;
    private static void test(boolean val,String name){if(!val)throw new AssertionError(name);checks++;}
    private static ReedFront reload(ReedFront f)throws IOException{
        var bin=new ByteArrayOutputStream();var t=f.save(new CompoundTag());
        NbtIo.writeCompressed(t,bin);
        var g=ReedFront.read(NbtIo.readCompressed(new ByteArrayInputStream(bin.toByteArray())));
        test(!g.locked()&&!g.isDirty()&&g.save(new CompoundTag()).equals(t),"read back");
        reads++;return g;
    }
    private static ReedFront call(int side){
        var f=new ReedFront();
        int foe=side==1?3:0;
        test(f.step(START,true,0)&&f.enlist(A,side)&&f.join(A,side)&&f.step(START+ReedFront.MUSTER,true,0)&&
                f.witness(A,f.batch(),foe,20,15)&&f.wound(foe,15)&&f.step(START+CYCLE-ReedFront.REST,true,side)&&
                f.promote(A,side),"earned existing merit");
        test(f.step(CALL,true,0)&&f.summon(A,f.batch(),side,CALL)&&f.muster(A).stage()==CALLED,"new summons");
        test(ReedRelief.offer(f,A,CALL,true)==null&&!f.closeExcused(A,f.batch(),side,CALL),"received not excused");
        return f;
    }
    private static ReedRelief.Visit ask(ReedFront f,long t,boolean hurt,ReedRelief.Kind kind){
        var o=ReedRelief.offer(f,A,t,hurt);
        test(o!=null&&o.kind()==kind&&o.batch().equals(f.batch()),"offer "+kind);
        var v=new ReedRelief.Visit(o,t);
        test(!ReedRelief.accept(f,A,t,hurt,v)&&!ReedRelief.accept(f,A,t+201,hurt,v)&&
                !ReedRelief.accept(f,OTHER,t+8,hurt,v)&&!ReedRelief.accept(f,A,t+8,hurt,null),"confirm bound to visit");
        return v;
    }
    private static void checkCareer(ReedFront f,int side,int reports){
        var s=f.service(A,side);
        test(s.rank()==ReedService.Rank.REGULAR&&s.banner()==side&&s.merit()==1&&!s.pending()&&
                s.muster().reports()==reports&&!s.muster().held(),"original rank and history");
    }
    private static void optional(int side)throws IOException{
        var f=call(side);
        test(f.reply(A,f.batch(),side,CALL,DECLINE)&&ReedRelief.offer(f,A,CALL+1,false)==null&&
                !f.closeExcused(A,f.batch(),side,CALL+1),"no bypass on active refusal");
        f.observeDuty(A,CALL+1,false);
        f=reload(f);
        test(f.muster(A).stage()==VOLUNTARY&&!f.closeExcused(A,f.batch(),3-side,CALL+2)&&
                !f.closeExcused(A,OTHER,side,CALL+2)&&!f.closeExcused(A,f.batch(),side,WAR),"only before deadline");
        var v=ask(f,CALL+2,false,ReedRelief.Kind.EXCUSE);
        var reported=reload(f);
        test(reported.reply(A,f.batch(),side,CALL+3,REPORT)&&!ReedRelief.accept(reported,A,CALL+9,false,v)&&
                reported.muster(A).reports()==1,"voluntary report still available until confirmed");
        test(ReedRelief.accept(f,A,CALL+9,false,v)&&f.isDirty()&&f.muster(A).stage()==EXCUSED&&
                !ReedRelief.accept(f,A,CALL+10,false,v)&&!f.reply(A,f.batch(),side,WAR-1,REPORT),"close once");
        f=reload(f);test(f.step(WAR,true,0)&&f.step(END,true,side),"past deadline");
        checkCareer(f,side,0);
        test(f.retire(A,side),"retire after excusal");
    }
    private static void hurt(int side)throws IOException{
        var f=call(side);
        int foe=side==1?3:0;
        test(f.reply(A,f.batch(),side,CALL,REPORT)&&f.join(A,side)&&f.step(WAR,true,0)&&
                f.witness(A,f.batch(),foe,20,15)&&f.wound(foe,15)&&f.service(A,side).pending(),"pending after damage");
        var v=ask(f,WAR+1,true,ReedRelief.Kind.RELEASE);
        test(ReedRelief.offer(f,A,WAR+1,false)==null&&!ReedRelief.accept(f,A,WAR+8,false,v)&&
                f.service(A,side).pending(),"no longer wounded");
        test(ReedRelief.accept(f,A,WAR+9,true,v)&&!ReedRelief.accept(f,A,WAR+10,true,v)&&
                f.allegiance(A)==-side&&!f.join(A,3-side)&&f.hp(foe)==15,"withdraw, no side switch or healing");
        f=reload(f);checkCareer(f,side,1);
        test(f.join(A,side)&&f.withdraw(A)&&f.step(END,true,side),"no pending credit after rejoin");
        checkCareer(reload(f),side,1);
        test(f.retire(A,side),"can retire after being wounded");
    }
    private static void review(int side)throws IOException{
        var f=call(side);
        test(f.reply(A,f.batch(),side,CALL,DECLINE),"confirmed decline");
        for(long t=CALL+1;t<=WAR;t++)f.observeDuty(A,t,true);
        test(f.step(WAR,true,0)&&f.muster(A).held(),"suspended");
        var old=ask(f,END-5,false,ReedRelief.Kind.REVIEW);
        test(f.step(END,true,side)&&!ReedRelief.accept(f,A,END+5,false,old)&&
                Waystation.quote(3,158,f,A,END)==2,"phase invalidates offer, no concession");
        f=reload(f);
        var v=ask(f,END+1,false,ReedRelief.Kind.REVIEW);
        test(ReedRelief.accept(f,A,END+8,false,v)&&f.isDirty()&&!ReedRelief.accept(f,A,END+9,false,v)&&
                !f.reply(A,f.batch(),side,END+9,REVIEW),"same review ledger as front post");
        f=reload(f);checkCareer(f,side,0);
        test(Waystation.quote(3,158,f,A,END+9)==1&&f.payroll(A,side).size()==1,"benefit restored once");
        test(f.step(END+ReedFront.REST,true,0)&&f.muster(A).next()==2,"normal duty cycle");
    }
    public static void main(String[] args)throws IOException{
        for(int side:new int[]{1,2}){optional(side);hurt(side);review(side);}
        var t=call(1).save(new CompoundTag());
        var row=t.getList("service",Tag.TAG_COMPOUND).getCompound(0);
        row.remove("muster");row.putInt("v",1);
        var old=reload(ReedFront.read(t));
        test(old.muster(A).stage()==UNSIGNED&&ReedRelief.offer(old,A,CALL,false)==null&&
                !old.closeExcused(A,old.batch(),1,CALL),"no forced signing of old career");
        for(String lang:new String[]{"en_us","zh_cn"}){
            try(var r=new InputStreamReader(ReedReliefCheck.class.getResourceAsStream(
                    "/assets/crownatlas/lang/"+lang+".json"),StandardCharsets.UTF_8)){
                var json=JsonParser.parseReader(r).getAsJsonObject();
                for(String key:"hint release excuse review left closed restored stale".split(" ")){
                    String s=json.get("journey.crownatlas.front.relief."+key).getAsString();
                    test(!s.isBlank()&&!s.contains("%"),lang+" "+key);
                }
            }
        }
        System.out.printf("REED_RELIEF_OK checks=%d compressed=%d sides=2 languages=2%n",checks,reads);
    }
}
