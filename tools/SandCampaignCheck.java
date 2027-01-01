package cn.crownatlas;

import cn.crownatlas.conflict.Conflict.Phase;
import java.util.HashSet;
import java.util.UUID;
import java.util.function.Consumer;
import java.io.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;
import static cn.crownatlas.SandFront.*;

/** Preserve the original roster until two distinct completed truces, then
 * field one larger force. No soldier, wage or casualty is cloned on reload. */
public final class SandCampaignCheck {
    private static final long FIRST=211,SPAN=MUSTER+BATTLE,CYCLE=SPAN+REST;
    private static final UUID PLAYER=new UUID(17,29);
    private static int checks,reads,blocked;
    private static void ok(boolean good,String reason){
        checks++;
        if(!good)throw new AssertionError(reason);
    }
    private static CompoundTag save(SandFront f){return f.save(new CompoundTag());}
    private static CompoundTag zip(CompoundTag t)throws IOException{
        var out=new ByteArrayOutputStream();NbtIo.writeCompressed(t,out);reads++;
        return NbtIo.readCompressed(new ByteArrayInputStream(out.toByteArray()));
    }
    private static SandFront again(SandFront f)throws IOException{
        var t=save(f);var restored=SandFront.read(zip(t));
        ok(!restored.locked()&&t.equals(save(restored))&&f.count()==restored.count(),"roster round trip");
        return restored;
    }
    private static void bad(SandFront f,Consumer<CompoundTag> corrupt)throws IOException{
        var t=save(f);corrupt.accept(t);
        var loaded=SandFront.read(zip(t));
        ok(loaded.locked()&&!loaded.step(999999,true,1)&&t.equals(save(loaded)),"keep damaged history locked");
        blocked++;
    }
    private static CompoundTag last(CompoundTag t){return t.getCompound("campaign").getCompound("latest");}
    private static CompoundTag prior(CompoundTag t){return t.getCompound("campaign").getCompound("prior");}
    private static SandFront third(int a,int b)throws IOException{
        var f=new SandFront();
        ok(f.step(FIRST,true,0)&&!f.relief()&&save(f).getInt("v")==1,"v1 initial roster");
        var mark=f.batch();
        ok(!f.inCompany(24)&&f.hp(24)==0&&f.arrows(1)==32,"no hidden troops");
        ok(f.step(FIRST+SPAN,true,a)&&f.owner()==a&&!f.nextRelief(),"first judgement");
        f=again(f);
        ok(f.step(FIRST+CYCLE,true,0)&&!f.relief()&&!f.batch().equals(mark),"normal second muster");
        ok(f.incumbent()==a&&save(f).getInt("v")== (a==0?1:4),"single result");
        ok(f.step(FIRST+CYCLE+SPAN,true,b)&&f.owner()==b,"second judgement");
        boolean doubleSize=a==b&&b!=0;
        ok(f.nextRelief()==doubleSize&&!f.step(FIRST+CYCLE*2-1,true,0),"promise at truce");
        f=again(f);
        ok(f.step(FIRST+CYCLE*2,false,0)&&f.phase()==Phase.PEACE&&f.nextRelief()==doubleSize,"deferred army");
        f=again(f);
        ok(f.step(FIRST+CYCLE*2,true,0)&&f.phase()==Phase.STANDOFF&&f.relief()==doubleSize,"third muster");
        ok(f.incumbent()==b&&f.count()==(doubleSize?48:24),"expected field size");
        return again(f);
    }
    private static void defects(SandFront f)throws IOException{
        bad(f,t->t.remove("campaign"));
        bad(f,t->t.putInt("v",1));
        bad(f,t->last(t).putUUID("field",t.getUUID("world")));
        bad(f,t->prior(t).putUUID("field",last(t).getUUID("field")));
        bad(f,t->prior(t).putInt("winner",3-last(t).getInt("winner")));
        bad(f,t->prior(t).putLong("began",-1));
        bad(f,t->last(t).putInt("winner",0));
        bad(f,t->last(t).putLong("began",prior(t).getLong("ended")+REST-1));
        bad(f,t->last(t).putLong("ended",t.getLong("opened")-REST+1));
        bad(f,t->last(t).putLong("ended",Long.MAX_VALUE));
        bad(f,t->last(t).putString("name","wrong"));
        bad(f,t->t.getList("army",Tag.TAG_COMPOUND).remove(47));
        bad(f,t->t.getList("army",Tag.TAG_COMPOUND).getCompound(39).putFloat("hp",0));
    }
    private static void relief(int side)throws IOException{
        long at=FIRST+2*CYCLE,war=at+MUSTER,end=at+SPAN;
        var f=third(side,side);defects(f);
        var batch=f.batch();
        var groups=new HashSet<UUID>();
        ok(f.alive(1)==24&&f.alive(2)==24&&f.arrows(1)==64&&f.arrows(2)==64,"new men and quivers");
        for(int i=0;i<MAX;i++){
            ok(f.inCompany(i)&&f.hp(i)==20&&f.spent(i)==0,"initial soldier");
            ok(side(i)==(i%6<3?1:2)&&group(batch,i)!=null,"rank and file");
            groups.add(group(batch,i));
        }
        ok(groups.size()==8&&!f.inCompany(MAX)&&group(batch,MAX)==null,"eight files");
        ok(f.join(PLAYER,side)&&f.step(war,true,0)&&f.opposing(batch,24,47),"volunteer");
        int target=side==1?46:44;
        var b=new VoyageBook();
        b.credit(PLAYER,-4);
        ok(f.shot(batch,target,1)&&!f.shot(batch,target,1)&&f.wound(batch,target,10),"east hit");
        ok(b.wages.witness(b,f,PLAYER,batch,target,20,10,war),"combat pay eligible");
        ok(!b.wages.witness(b,f,PLAYER,batch,target,20,10,war),"no duplicate");
        f=again(f);b=VoyageBook.read(zip(b.save(new CompoundTag())));
        ok(!b.locked()&&f.hp(target)==10&&f.spent(target)==1&&!f.shot(batch,target,1),"rejoin expense");
        ok(f.step(end,true,side)&&f.owner()==side&&f.relief()&&!f.nextRelief(),"no rolling escalation");
        f=again(f);
        var offer=b.wages.quote(b,f,PLAYER,side,end);
        ok(offer!=null&&b.wages.collect(b,f,PLAYER,side,end,offer)&&b.coins(PLAYER)==2+offer.amount(),"wage");
        b=VoyageBook.read(zip(b.save(new CompoundTag())));
        ok(!b.locked()&&!b.wages.collect(b,f,PLAYER,side,end,offer),"no duplicate wage");
        ok(f.step(end+REST,true,0)&&!f.relief()&&f.incumbent()==0&&f.hp(target)==0,"disband");
        f=again(f);
        ok(f.count()==24&&f.alive(1)==12&&f.arrows(2)==32&&!f.wound(batch,target,0),"old batch");
        ok(f.join(PLAYER,side)&&f.reserve.eligible(b,PLAYER,side,end+REST),"claim survives return to 24");
    }
    private static void terms(int side)throws IOException{
        var f=third(side,side);long war=f.opened()+MUSTER;
        ok(f.step(war,true,0)&&!f.talkable(PLAYER,war),"neither side spent");
        ok(f.wound(f.batch(),24,0)&&f.wound(f.batch(),47,0)&&f.talkable(PLAYER,war),"two losses");
        var talk=SandPact.propose(f,PLAYER,side,war);
        ok(talk!=null&&f.agree(talk,PLAYER,3-side,war+1),"ceasefire");
        f=again(f);
        ok(f.agreed()&&f.owner()==0&&f.relief()&&!f.nextRelief(),"still forty-eight records");
        ok(f.step(war+1+REST,true,0)&&!f.relief()&&f.incumbent()==0,"terms break streak");
    }
    public static void main(String[] args)throws Exception{
        for(int a=0;a<=2;a++)for(int b=0;b<=2;b++){
            var f=third(a,b);
            var other=again(f);
            var end=f.opened()+SPAN;
            ok(f.step(end,false,0),"remote end");
            for(int k=1;k<=15&&other.phase()!=Phase.TRUCE;k++){
                other.step(end-BATTLE+100L*k,false,0);other=again(other);
            }
            ok(other.phase()==Phase.TRUCE&&save(other).equals(save(f)),"batched and reloaded combat");
        }
        for(int side=1;side<=2;side++){relief(side);terms(side);}
        System.out.println("SAND_CAMPAIGN_OK checks="+checks+" nbt="+reads+" rejected="+blocked+" sizes=24,24,48,24");
    }
}
