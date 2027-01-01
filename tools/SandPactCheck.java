package cn.crownatlas;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import static cn.crownatlas.SandFront.*;
import static cn.crownatlas.conflict.Conflict.Phase.*;

/** Same losses, three consequences: carry a message, force a decision, or leave. */
public final class SandPactCheck {
    private static final UUID CIVIL=new UUID(125,1),OTHER=new UUID(125,2);
    private static final long START=560,W=START+MUSTER;
    private static int checks,saves;
    private static void check(boolean success,String reason){
        if(!success)throw new AssertionError(reason);
        checks++;
    }
    private static SandFront battle(int l,int r,int entry){
        var f=new SandFront();
        check(f.step(START,true,0)&&!f.talkable(CIVIL,START),"muster");
        if(entry>0){
            check(f.join(CIVIL,1),"volunteer");
            if(entry==2)check(f.withdraw(CIVIL),"withdraw");
        }
        check(f.step(W,true,0)&&f.phase()==WAR,"battle");
        for(int i=0;i<LIMIT;i++){
            int leftToRemove=side(i)==1?l--:r--;
            if(leftToRemove>0)check(f.wound(f.batch(),i,0),"casualty");
        }
        return f;
    }
    private static SandFront copy(SandFront f)throws Exception{
        var t=f.save(new CompoundTag());var out=new ByteArrayOutputStream();
        NbtIo.writeCompressed(t,out);
        var n=SandFront.read(NbtIo.readCompressed(new ByteArrayInputStream(out.toByteArray())));
        check(!n.locked()&&n.save(new CompoundTag()).equals(t),"changed settlement");
        saves++;return n;
    }
    private static void bad(CompoundTag t){
        var f=SandFront.read(t);
        check(f.locked()&&f.save(new CompoundTag()).equals(t)&&!f.step(W+500,true,1)&&
                !f.talkable(CIVIL,W+500),"bad record used");
    }
    private static void prices(SandFront f,long t,int d1,int d2){
        check(Waystation.sandQuote(134,123,f,t)==Waystation.fare(134,123)-d1&&
                Waystation.sandQuote(134,135,f,t)==Waystation.fare(134,135)-d2&&
                Waystation.sandQuote(123,134,f,t)==Waystation.fare(123,134)&&
                Waystation.sandQuote(135,134,f,t)==Waystation.fare(135,134),"two outgoing fares only");
    }
    private static void costs(int left,int right,int first)throws Exception{
        var f=battle(left,right,0);
        var offer=SandPact.propose(f,CIVIL,first,W+8);
        boolean ok=left>0&&right>0&&left<12&&right<12&&Math.abs(left-right)<=2;
        check((offer!=null)==ok&&f.talkable(CIVIL,W+8)==ok,"disparity");
        if(!ok)return;
        int second=3-first;
        var forced=copy(f);
        var other=copy(f);
        var future=copy(f);
        forced.step(W+BATTLE,true,1);check(!forced.agreed()&&forced.owner()==1,"forced outcome");
        prices(forced,W+BATTLE,1,0);
        other.step(W+BATTLE,false,0);
        check(!other.agreed()&&other.phase()==TRUCE,"absent broker");
        f.step(W+308,true,0);
        check(!f.agree(offer,OTHER,second,W+308)&&!f.agree(offer,CIVIL,first,W+308)&&
                !f.agree(null,CIVIL,second,W+308),"invalid second seal");
        check(f.agree(offer,CIVIL,second,W+308)&&!f.agree(offer,CIVIL,second,W+308),"deadline");
        check(f.phase()==TRUCE&&f.agreed()&&f.remaining(W+308)==REST&&f.owner()==0&&
                f.alive(1)==12-left&&f.alive(2)==12-right&&!f.wound(f.batch(),0,0),"no post-truce damage");
        future.step(W+309,true,0);
        check(!future.agree(offer,CIVIL,second,W+309)&&future.phase()==WAR,"stale proposal");
        f=copy(f);
        var q=SandDispatch.report(f,W+308);
        check(q!=null&&q.west()==Waystation.fare(134,123)-1&&q.south()==Waystation.fare(134,135)-1,"coach");
        for(String key:new String[]{"offered","first","wheat","copper","battle","by"}){
            var broken=f.save(new CompoundTag());broken.getCompound("pact").remove(key);bad(broken);
        }
        var premature=f.save(new CompoundTag());premature.remove("pact");bad(premature);
        var over=f.save(new CompoundTag());over.getCompound("pact").putLong("offered",W+7);bad(over);
        var paid=f.save(new CompoundTag());paid.putInt("owner",1);bad(paid);
        long next=W+308+REST;
        prices(f,next-1,1,1);prices(f,next,0,0);
        check(f.step(next,true,0)&&f.phase()==STANDOFF&&!f.agreed()&&f.alive(1)==12&&f.alive(2)==12,"next muster");
        f.step(next+MUSTER,true,0);
        check(!f.agree(offer,CIVIL,second,next+MUSTER),"batch reuse");
        copy(f);
    }
    public static void main(String[] args)throws Exception{
        for(int a=0;a<=12;a++)for(int b=0;b<=12;b++)for(int flag=1;flag<=2;flag++)costs(a,b,flag);
        for(int i=1;i<=2;i++)check(!copy(battle(2,2,i)).talkable(CIVIL,W+42),"soldier negotiating");
        var np=battle(3,1,0);
        var seal=SandPact.propose(np,CIVIL,2,W+2);
        check(seal!=null&&np.wound(np.batch(),6,0)&&!np.agree(seal,CIVIL,1,W+60),"new casualty");
        var f=battle(1,1,0);
        check(f.agree(SandPact.propose(f,CIVIL,2,W+98),CIVIL,1,W+100),"end-of-tick seal");
        copy(f);
        var draw=battle(1,1,0);
        draw.step(W+BATTLE,true,0);
        check(!copy(draw).agreed()&&draw.owner()==0,"normal draw");
        prices(draw,W+BATTLE,0,0);
        for(var src:new SandIntel.Source[]{SandIntel.Source.FLAG,SandIntel.Source.COACH}){
            boolean desk=src==SandIntel.Source.COACH;
            var tip=new SandIntel(src,SandIntel.News.PACT,W+100,desk?2:0,desk?3:0);
            check(tip.equals(SandIntel.read(tip.save())),"lost report");
        }
        System.out.println("SAND_PACT_OK checks="+checks+" nbt="+saves+" pairs=338 first=both");
    }
}
