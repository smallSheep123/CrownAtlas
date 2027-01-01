package cn.crownatlas;

import cn.crownatlas.conflict.Conflict.Phase;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.SandFront.*;

/** Exercises the real wage codec and battle clock. Live paths and clicks
 * are checked separately in a new game, never supplied by this fixture. */
public final class SandReserveCheck {
    private static final UUID A=new UUID(83,1),B=new UUID(83,2);
    private static int tests,reads,rejected;
    private static void check(boolean ok,String what){
        if(!ok)throw new AssertionError(what);
        tests++;
    }
    private static CompoundTag state(SandFront f){return f.save(new CompoundTag());}
    private static CompoundTag purse(VoyageBook b){return b.save(new CompoundTag());}
    private static CompoundTag disk(CompoundTag t)throws IOException{
        var bytes=new ByteArrayOutputStream();
        NbtIo.writeCompressed(t,bytes);reads++;
        return NbtIo.readCompressed(new ByteArrayInputStream(bytes.toByteArray()));
    }
    private static SandFront reload(SandFront f)throws IOException{
        var t=state(f);var next=SandFront.read(disk(t));
        check(!next.locked()&&!next.isDirty()&&state(next).equals(t),"same field after reload");
        return next;
    }
    private static VoyageBook reload(VoyageBook b)throws IOException{
        var t=purse(b);var next=VoyageBook.read(disk(t));
        check(!next.locked()&&!next.isDirty()&&purse(next).equals(t),"same purse after reload");
        return next;
    }
    private static void bad(SandFront f,Consumer<CompoundTag> corrupt)throws IOException{
        var t=state(f);corrupt.accept(t);
        var read=SandFront.read(disk(t));
        check(read.locked()&&!read.isDirty()&&!read.step(1000000,true,1)&&read.reserve.side()==0&&
                state(read).equals(t),"preserve unsupported reserve");
        rejected++;
    }
    private static CompoundTag medal(CompoundTag t){return t.getList("citations",Tag.TAG_COMPOUND).getCompound(0);}
    private static int slot(int side){return side==1?1:5;}
    private static int lead(int side){return side==1?0:3;}
    private static void finish(SandFront f,VoyageBook b,int side,int winner,boolean pay){
        long war=f.opened()+MUSTER,end=war+BATTLE;int foe=lead(3-side);
        check(f.sideOf(A)==side&&f.step(war,true,0)&&f.wound(f.batch(),foe,13)&&
                b.wages.witness(b,f,A,f.batch(),foe,20,13,war),"verified loss in signed fight");
        if(winner==0)check(f.wound(f.batch(),lead(side),13),"tie");
        check(f.step(end,true,winner)&&f.phase()==Phase.TRUCE&&f.owner()==winner,"proper result");
        if(pay){
            var quote=b.wages.quote(b,f,A,side,end);
            check(b.wages.collect(b,f,A,side,end,quote)&&!b.wages.collect(b,f,A,side,end,quote),"real receipt once");
        }
    }
    // v1 front + v21 purse as produced by .76, without a new tag.
    private static SandFront next(VoyageBook b,int side,int winner,boolean pay)throws IOException{
        var f=new SandFront();
        check(f.step(83,true,0)&&f.join(A,side),"first enlistment");
        check(!f.reserve.eligible(b,A,side,83),"no first-time privilege");
        finish(f,b,side,winner,pay);
        check(state(f).getInt("v")==1&&purse(b).getInt("version")==21,"unchanged historical format");
        f=reload(f);
        check(f.step(f.tick()+REST,true,0)&&f.phase()==Phase.STANDOFF&&!f.reserve.eligible(b,A,side,f.tick()),
                "old volunteer not automatically re-enlisted");
        check(f.join(A,side)&&f.join(B,side)&&f.reserve.side()==0,"normal second formation");
        return reload(f);
    }
    private static void access(int side)throws IOException{
        for(int winner=0;winner<=2;winner++)for(boolean paid:new boolean[]{false,true}){
            var book=new VoyageBook();
            var f=next(book,side,winner,paid);var b=reload(book);
            var t=state(f);var cash=purse(b);var r=f.reserve;long now=f.tick();
            check(r.eligible(b,A,side,now)==(paid&&winner==side),"paid win only");
            check(!r.eligible(b,B,side,now)&&!r.eligible(b,A,3-side,now)&&!r.eligible(new VoyageBook(),A,side,now)&&
                    !r.eligible(b,A,side,now-1)&&!r.eligible(b,A,side,now+MUSTER),"player, side and window");
            check(!r.propose(b,A,B,side,now,true)&&!r.propose(b,B,f.batch(),side,now,true)&&
                    !r.propose(b,A,f.batch(),3-side,now,true)&&!r.propose(b,A,f.batch(),side,now,false),
                    "stale or wrong proposal");
            check(t.equals(state(f))&&cash.equals(purse(b))&&!f.isDirty()&&!b.isDirty(),"no preview migration");
            if(!paid||winner!=side)check(!r.propose(b,A,f.batch(),side,now,true),"no paid win");
        }
    }
    private static SandFront chosen(VoyageBook b,int side)throws IOException{
        var f=next(b,side,side,true);
        long now=f.tick()+100;var id=f.batch();var cash=purse(b);
        check(f.reserve.propose(b,A,id,side,now,true)&&f.isDirty()&&f.reserve.sponsor(A,side)&&
                !f.reserve.propose(b,A,id,side,now,true)&&!f.reserve.release(A,id,side,now),"accept once");
        check(state(f).getInt("v")==2&&state(f).contains("reserve")&&state(f).getList("citations",10).size()==1,
                "one non-payable citation");
        f=reload(f);
        check(f.reserve.propose(b,A,id,side,now+8,false)&&f.reserve.side()==0&&f.sideOf(A)==side&&
                !f.reserve.propose(b,A,id,side,now+9,false),"cancel does not withdraw");
        check(f.reserve.propose(b,A,id,side,now+11,true)&&f.withdraw(A)&&f.reserve.side()==0&&!f.join(A,3-side)&&
                !f.reserve.propose(b,A,id,side,now+20,true),"withdrawing also cancels, no colour switch");
        check(f.join(A,side)&&f.reserve.propose(b,A,id,side,now+30,true)&&cash.equals(purse(b)),"same colours again");
        return reload(f);
    }
    private static void live(int side)throws IOException{
        var b=new VoyageBook();var f=chosen(b,side);var id=f.batch();int first=slot(side);
        long war=f.tick()+MUSTER;
        check(f.reserve.side()==side&&f.reserve.signalTick()==-1&&f.step(war,true,0)&&f.reserve.remaining(war)==400,
                "new countdown");
        for(int i=0;i<LIMIT;i++)check(f.reserve.holding(i,war)==(i==first||i==first+6)&&f.hp(i)==20,"two existing men");
        check(f.alive(side)==12&&f.arrows(side)==32&&f.reserve.survivors(),"unchanged strength");
        var feet=SandField.post(first);
        check(f.remember(id,first,feet,RoadReserve.gate(group(id,first),first%6))&&f.wound(id,first,8)&&
                f.reserve.holding(first,war+25)&&f.wound(id,first+6,0)&&!f.reserve.holding(first+6,war+25),
                "not invulnerable and no discharge on contact");
        f.step(war+161,true,0);f=reload(f);
        check(f.reserve.remaining(war+161)==239&&f.last(first).equals(feet)&&f.hp(first)==8&&
                f.hp(first+6)==0&&f.alive(side)==11,"real injury persisted");
        check(!f.withdraw(A)&&!f.reserve.propose(b,A,id,side,war+165,false)&&
                !f.reserve.release(B,id,side,war+170)&&!f.reserve.release(A,B,side,war+170)&&
                !f.reserve.release(A,id,3-side,war+170)&&!f.reserve.release(A,id,side,war+90)&&
                !f.reserve.release(A,id,side,war+300),"same sponsor, colours, battle and elapsed window");
        check(f.reserve.release(A,id,side,war+180)&&!f.reserve.release(A,id,side,war+181)&&
                !f.reserve.holding(first,war+180)&&f.reserve.remaining(war+180)==0,"one early signal");
        f=reload(f);
        check(f.reserve.signalTick()==war+180&&!f.reserve.release(A,id,side,war+189)&&
                f.last(first).equals(feet)&&f.hp(first)==8&&f.hp(first+6)==0,"no reload movement, reset or healing");
        check(!f.reserve.holding(first,war+160)&&f.reserve.remaining(war+160)==0&&
                f.reserve.heldAtStart(first,war+100)&&!f.reserve.heldAtStart(first,war+200),
                "stale level clock cannot undo a signal or grant an earlier strike");
        check(f.step(war+BATTLE,true,side)&&f.reserve.side()==0&&
                b.wages.quote(b,f,A,side,war+BATTLE)==null,"proposing alone earns nothing");
        f=reload(f);
        check(f.step(f.tick()+REST,false,0)&&f.phase()==Phase.PEACE&&f.reserve.side()==0,"stand down");
        f=reload(f);
        check(f.step(war+BATTLE+REST,true,0)&&f.join(A,side)&&f.reserve.eligible(b,A,side,f.tick())&&
                f.reserve.side()==0,"must suggest again");
    }
    private static void remote(int side)throws IOException{
        var b=new VoyageBook();var f=chosen(b,side);
        long war=f.tick()+MUSTER;
        var ordinary=reload(f);var early=reload(f);var jump=reload(f);var dense=reload(f);
        check(ordinary.reserve.propose(b,A,f.batch(),side,war-1,false),"comparison from identical batch");
        check(early.step(war,true,0)&&early.reserve.release(A,f.batch(),side,war),"immediate release");
        int west=slot(side),enemy=lead(3-side);
        for(var x:new SandFront[]{f,ordinary,early})check(x.step(war+100,false,0),"advance unseen");
        for(int i=0;i<LIMIT;i++)check(ordinary.hp(i)==early.hp(i)&&ordinary.spent(i)==early.spent(i),
                "no damage multiplier");
        check(f.hp(enemy)>ordinary.hp(enemy)&&f.hp(enemy+6)>ordinary.hp(enemy+6)&&
                f.hp(enemy+12)==ordinary.hp(enemy+12)&&f.hp(enemy+18)==ordinary.hp(enemy+18)&&
                f.effort(west)==null&&ordinary.effort(west)!=null,"only west delays attacks");
        check(f.step(war+399,false,0)&&f.reserve.remaining(war+399)==1,"last waiting tick");
        f=reload(f);
        check(f.step(war+400,false,0)&&f.reserve.remaining(war+400)==0&&!f.reserve.release(A,f.batch(),side,war+400)&&
                f.effort(west)==null&&f.step(war+500,false,0)&&f.effort(west)!=null,"automatic catch-up from next interval");
        check(reload(f).reserve.remaining(war+390)==0,"completed automatic release cannot rewind");
        f.step(war+BATTLE,false,0);jump.step(war+BATTLE,false,0);
        for(long now=war;now<=war+BATTLE;now++){
            dense.step(now,false,0);
            if((now-war)%137==0)dense=reload(dense);
        }
        check(jump.phase()==Phase.TRUCE&&state(f).equals(state(jump))&&state(dense).equals(state(jump)),
                "one resolution across saves, elapsed ticks and long absence");
        var defend=chosen(new VoyageBook(),side);
        check(defend.step(war,true,0)&&defend.wound(defend.batch(),lead(side),0)&&
                defend.step(war+200,false,0)&&defend.hp(west)<20&&defend.effort(west)!=null&&
                defend.reserve.holding(west,war+200)&&defend.effort(west+6)==null,"defend a breached file only");
    }
    private static void legacy()throws IOException{
        var b=new VoyageBook();var f=next(b,1,1,true);
        // Decline the first opportunity, then lose. This replaces the old
        // wage but must neither erase the win nor duplicate its money.
        finish(f,b,1,2,true);
        f=reload(f);b=reload(b);
        check(b.coins(A)==13&&f.step(f.tick()+REST,true,0)&&f.join(A,2)&&
                !f.reserve.eligible(b,A,2,f.tick()),"no favour for opposite banner");
        finish(f,b,2,2,true);
        f=reload(f);b=reload(b);
        check(f.step(f.tick()+REST,true,0)&&f.join(A,1)&&f.reserve.propose(b,A,f.batch(),1,f.tick(),true)&&
                b.coins(A)==18&&state(f).getList("citations",10).size()==2,"two separate allegiances remembered");
        var raw=purse(b);raw.getList("sandWages",10).getCompound(0).putInt("winner",7);
        check(!f.reserve.eligible(VoyageBook.read(raw),A,1,f.tick()),"no authority from damaged purse");
        finish(f,b,1,2,false);
        check(f.step(f.tick()+REST,true,0)&&f.join(A,2)&&f.reserve.eligible(b,A,2,f.tick())&&b.coins(A)==18,
                "second win survives unclaimed defeat");
    }
    private static void corruption()throws IOException{
        var f=chosen(new VoyageBook(),1);long war=f.tick()+MUSTER;
        bad(f,t->t.putInt("v",1));bad(f,t->t.putInt("v",3));bad(f,t->t.remove("citations"));
        bad(f,t->medal(t).putInt("winner",2));bad(f,t->medal(t).putLong("closed",0));
        bad(f,t->medal(t).putInt("slot",0));bad(f,t->medal(t).putFloat("remaining",20));
        bad(f,t->medal(t).putUUID("player",B));bad(f,t->medal(t).putUUID("battle",B));
        bad(f,t->t.getList("citations",10).add(medal(t).copy()));
        bad(f,t->t.getCompound("reserve").putUUID("who",B));bad(f,t->t.getCompound("reserve").putInt("side",2));
        bad(f,t->t.getCompound("reserve").putUUID("batch",A));bad(f,t->t.getCompound("reserve").putLong("sent",war));
        bad(f,t->t.getCompound("reserve").remove("sent"));
        f.step(war,true,0);
        bad(f,t->t.getCompound("reserve").putLong("sent",war-1));
        bad(f,t->t.getCompound("reserve").putLong("sent",war+201));
        f.step(war+450,true,0);
        bad(f,t->t.getCompound("reserve").putLong("sent",war+400));
    }
    private static void flags(){
        for(int side=1;side<=2;side++){
            var base=SandField.flag(side);var at=Vec3.atCenterOf(base);
            check(SandColors.at(base)==side&&SandColors.at(base.above())==side&&SandColors.at(base.below())==0,
                    "distinct stone and pole");
            for(double height:new double[]{1.62,1.27}){
                var eye=SandField.watch().add(0,height,0);
                var entry=eye.lerp(at,1-.5/Math.abs(eye.z-at.z));
                check(eye.distanceTo(at)<4.5&&entry.y>base.getY()&&entry.y<base.getY()+1,"ray enters stone first");
            }
            var seen=new SandColors.Offer(A,side,side,true,1,100);
            check(seen.matches(A,side,side,true,1,460)&&!seen.matches(A,side,side,true,1,461)&&
                    !seen.matches(A,side,side,true,1,99)&&!seen.matches(B,side,side,true,1,102)&&
                    !seen.matches(A,side,side,false,1,102)&&!seen.matches(A,side,side,true,-1,102)&&
                    !seen.matches(A,side,-side,true,1,102)&&!seen.matches(A,3-side,side,true,1,102),
                    "held click cannot invert the plan or confirm the other target");
        }
    }
    public static void main(String[] args)throws IOException{
        flags();
        for(int side=1;side<=2;side++){access(side);live(side);remote(side);}
        legacy();corruption();
        System.out.println("SAND_RESERVE_OK checks="+tests+" compressed="+reads+" rejected="+rejected+
                " v1+v2 wages=21 west=1,7/5,11 signal=180 auto=400");
    }
}
