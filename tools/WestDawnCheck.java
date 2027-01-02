package cn.crownatlas;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import static cn.crownatlas.WestCampaign.*;
import static cn.crownatlas.WestRoute.Plan;

/** The first local muster can precede the first timetable slot. Exercise
 * the same signal, dispositions, truce and receipts as later encounters. */
public final class WestDawnCheck {
    private static final UUID ROAD=new UUID(190,3),WHO=new UUID(190,7);
    private static int checks,rounds;
    private static void check(boolean ok,String what){
        if(!ok)throw new AssertionError("dawn "+checks+" "+what);
        checks++;
    }
    private static CompoundTag disk(CompoundTag t)throws IOException{
        var out=new ByteArrayOutputStream();NbtIo.writeCompressed(t,out);
        rounds++;return NbtIo.readCompressed(new ByteArrayInputStream(out.toByteArray()));
    }
    private static WestCampaign reload(WestCampaign c)throws IOException{
        var t=c.save(new CompoundTag());var r=WestCampaign.read(disk(t));
        check(!r.locked()&&t.equals(r.save(new CompoundTag())),"changed on rejoin");
        return r;
    }
    private static void damaged(WestCampaign c,Consumer<CompoundTag> corrupt){
        var t=c.save(new CompoundTag());corrupt.accept(t);
        var r=WestCampaign.read(t);r.step(17000,new SandFront());
        check(r.locked()&&r.save(new CompoundTag()).equals(t),"rewrote broken dispatch");
    }
    private static void early(int start)throws IOException{
        var f=new SandFront();var c=new WestCampaign(ROAD);
        long call=start+400,war=start+1400;
        for(long t=0;t<call;t++){
            f.campaign(t,t==start,false,0);c.step(t,f);
            check(c.plan()==null&&c.phase()==Phase.IDLE&&c.batch()==null,"false start");
        }
        c=reload(c);c.step(call,f);c=reload(c);
        var id=c.batch();
        check(f.opened()==start&&c.phase()==Phase.MARCH&&c.started()==call&&c.plan()==Plan.BATTLE&&
                c.fight().opened()==war&&WestTransfer.paired(f,c)&&!id.equals(f.batch())&&
                c.fight().ally(WHO)==0&&f.sideOf(WHO)==0,"not a neutral on a paired order");
        check(c.early()!=null&&c.early().ford().equals(f.batch())&&c.early().origin().equals(f.world()),"wrong dispatch");
        var another=new SandFront();another.step(start,true,0);
        check(!WestTransfer.paired(another,c),"same-time foreign field");
        damaged(c,t->t.remove("early"));damaged(c,t->t.remove("ford"));damaged(c,t->t.putInt("v",2));
        damaged(c,t->t.putUUID("early",ROAD));damaged(c,t->t.putUUID("ford",WHO));
        damaged(c,t->t.putString("order","PASS"));
        c.step(call,f);
        var saved=f.save(new CompoundTag());
        f=SandFront.read(disk(saved));check(!f.locked()&&WestTransfer.paired(f,c),"lost call on reload");
        for(long t=call+1;t<=war+WestClash.LIMIT;t++){
            f.campaign(t,false,false,0);c.step(t,f);
            check(id.equals(c.batch())&&c.plan()==Plan.BATTLE&&WestTransfer.paired(f,c),"camp overtaken");
            if(t==war-1||t==war+15||t==FIRST)c=reload(c);
            if(t<war)check(c.phase()==Phase.MARCH&&c.fight().alive(1)+c.fight().alive(2)==24,"early fighting");
            if(t==war)check(c.phase()==Phase.WAR&&c.fight().opened()==war,"wrong first blow");
        }
        check(c.phase()==Phase.REST&&c.fight().ended()>=war&&c.fight().ended()<=war+1500,"unresolved");
        c=reload(c);c.step(c.fight().ended()+CAMP,f);
        check(c.phase()==Phase.IDLE&&c.batch().equals(id),"backdated regular pass");
        c.step(FIRST+PERIOD,f);
        check(c.phase()==Phase.MARCH&&c.plan()==orders(f,FIRST+PERIOD)&&c.started()==FIRST+PERIOD&&
                c.fight()==null&&c.early()==null&&!id.equals(c.batch())&&c.save(new CompoundTag()).getInt("v")==1,
                "unrelated normal departures changed");
        reload(c);
    }
    private static void noBackfill()throws IOException{
        var f=new SandFront();f.step(100,true,0);
        for(int late:new int[]{501,699,1500,2399}){
            var c=reload(new WestCampaign(ROAD));c.step(late,f);
            check(c.started()<0&&c.early()==null,"late retroactive order");
        }
        f.step(3000,true,1);
        var c=new WestCampaign(ROAD);c.step(3000,f);
        check(c.fight()==null&&c.plan()==Plan.PASS&&c.started()==FIRST,"old battle revived");
        f=new SandFront();c=new WestCampaign(ROAD);
        c.step(FIRST-1,f);check(c.batch()==null,"unconnected armies");
        c.step(FIRST,f);var regular=c.batch();check(c.plan()==Plan.PASS,"lost peace crossing");
        f.step(FIRST+5,true,0);c.step(FIRST+405,f);
        check(c.fight()==null&&regular.equals(c.batch())&&c.phase()==Phase.MARCH,"replaced a real column");
        c=new WestCampaign(ROAD);f=new SandFront();f.step(2000,true,0);c.step(FIRST,f);
        var plain=c.save(new CompoundTag());
        check(c.early()==null&&c.plan()==Plan.BATTLE&&plain.getInt("v")==2&&!plain.contains("early"),
                "rewrote normal battle format");
        reload(c);damaged(c,t->t.putUUID("early",WHO));
    }
    private static void truce()throws IOException{
        var f=new SandFront();var c=new WestCampaign(ROAD);
        f.step(100,true,0);c.step(500,f);f.step(1500,true,0);c.step(1500,f);
        check(f.wound(f.batch(),0,0)&&f.wound(f.batch(),3,0),"two armies");
        var sealed=SandPact.propose(f,WHO,1,1508);
        check(sealed!=null&&f.agree(sealed,WHO,2,1520),"pact");
        c.step(1520,f);c=reload(c);
        check(c.phase()==Phase.REST&&c.fight().pact()&&c.fight().winner()==0,"truce did not reach west");
    }
    private static void transfer()throws IOException{
        var f=new SandFront();var c=new WestCampaign(ROAD);var b=new VoyageBook();
        f.step(90,true,0);check(f.join(WHO,1),"sign");c.step(490,f);
        var q=WestTransfer.request(f,c,WHO,7,57,1200);
        check(q!=null&&WestTransfer.confirm(q,f,c,WHO,7,57,1208),"early transfer");
        c=reload(c);f=SandFront.read(disk(f.save(new CompoundTag())));
        check(WestTransfer.pledge(f,c,WHO)==1&&f.allegiance(WHO)==-1&&f.sideOf(WHO)==0&&
                b.coins(WHO)==6&&!b.wages.earned(WHO,c.batch(),1)&&!b.wages.earned(WHO,f.batch(),1),
                "dual allegiance or free payment");
    }
    private static void arrows()throws IOException{
        var f=new SandFront();var c=new WestCampaign(ROAD);
        f.step(100,true,0);c.step(500,f);f.step(1500,true,0);c.step(1500,f);
        var w=c.fight();
        check(w.updated(5,0,0,null,null),"lost soldier");
        w.advance(2999,true,false);c.step(3000,f);c=reload(c);
        check(c.fight().winner()==1,"surviving officer");
        var s=new WestArrows.Stock(){
            int left=12;
            public int arrows(int slot){return slot==0?left:0;}
            public void remove(int slot,int amount){check(slot==0&&left==amount,"wrong stack");left-=amount;}
        };
        var b=new VoyageBook();b.credit(WHO,-1);
        var q=WestArrows.quote(b,c,WHO,0,11,3001,s);
        check(q!=null&&WestArrows.sell(b,c,WHO,0,11,3010,s,q)&&s.left==0&&b.coins(WHO)==9,"seller");
        var n=disk(b.save(new CompoundTag()));b=VoyageBook.read(n);
        check(!b.locked()&&WestArrows.sold(b,c)&&b.coins(WHO)==9&&
                !WestArrows.sell(b,c,WHO,0,11,3011,s,q),"duplicated receipt");
        for(String k:new String[]{"early","ford"}){
            var bad=n.copy();bad.getCompound("westArrows").remove(k);var r=VoyageBook.read(bad);
            check(r.locked()&&r.save(new CompoundTag()).equals(bad),"forged early receipt");
        }
    }
    private static void hearing()throws IOException{
        var f=new SandFront();var c=new WestCampaign(ROAD);
        check(!c.orderAvailable(f,0),"unraised flags");
        f.step(50,true,0);
        check(!c.orderAvailable(f,49)&&c.orderAvailable(f,50)&&c.orderAvailable(f,450)&&
                !c.orderAvailable(f,451),"missed dawn order");
        c.step(450,f);
        check(c.orderAvailable(f,451)&&c.orderAvailable(f,1449)&&!c.orderAvailable(f,1450),"dawn clock");
        var other=new SandFront();other.step(50,true,0);
        check(!c.orderAvailable(other,452),"unrelated early order");
        // On the regular timetable the crossing patrol has priority. The
        // prospective field order never matured and cannot produce an arrow.
        c=new WestCampaign(ROAD);f=new SandFront();c.step(FIRST,f);f.step(FIRST+2,true,0);
        for(long now=FIRST+2;now<FIRST+900;now++){
            c.step(now,f);
            check(!c.orderAvailable(f,now),"announced a blocked column");
        }
        for(int open:new int[]{2000,6200,12117,16000}){
            for(int delay:new int[]{0,1,199,200}){
                var field=new SandFront();var pass=new WestCampaign(ROAD);
                field.step(open,true,0);
                long call=open+400L;
                check(!pass.orderAvailable(field,open)&&!pass.orderAvailable(field,call),"promised before movement");
                pass.step(call+delay,field);
                check(pass.orderAvailable(field,call+delay)==(delay<200),"failed dispatch timing");
                check(!pass.orderAvailable(field,call-1)&&!pass.orderAvailable(field,open+1400L),"outside interval");
                if(delay>=200)continue;
                var restored=reload(pass);
                check(restored.orderAvailable(field,open+1399L),"lost confirmed dispatch");
                field.step(open+1400L,true,0);restored.step(open+1400L,field);
                check(!restored.orderAvailable(field,open+1400L),"muster became a scout report");
            }
        }
    }
    public static void main(String[] args)throws Exception{
        for(int t:new int[]{0,61,600,1093,1999})early(t);
        noBackfill();truce();transfer();arrows();hearing();
        System.out.println("WEST_DAWN_OK checks="+checks+" reloads="+rounds+" dispatch=400 war=1400 next=14400");
    }
}
