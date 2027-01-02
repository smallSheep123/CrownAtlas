package cn.crownatlas;

import java.io.*;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.nbt.*;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.WestCampaign.*;
import static cn.crownatlas.WestRoute.Plan;

public final class WestClashCheck {
    private static final UUID WORLD=new UUID(0x157L,6528),HERO=new UUID(141,132),STRANGER=new UUID(6,12);
    private static int checks,corruptions,returns;
    private static void check(boolean ok,String what){
        checks++;if(!ok)throw new AssertionError("west "+checks+" "+what);
    }
    private static CompoundTag disk(WestCampaign c){return c.save(new CompoundTag());}
    private static WestCampaign reload(WestCampaign c)throws IOException{
        var out=new ByteArrayOutputStream();
        var t=disk(c);NbtIo.writeCompressed(t,out);
        var read=WestCampaign.read(NbtIo.readCompressed(new ByteArrayInputStream(out.toByteArray())));
        check(!read.locked()&&t.equals(disk(read)),"reload "+t.getString("phase"));
        returns++;return read;
    }
    private static void bad(WestCampaign c,Consumer<CompoundTag> change){
        var t=disk(c);
        change.accept(t);
        var read=WestCampaign.read(t);
        check(read.locked(),"accepted damaged data "+corruptions);
        read.step(27000,new SandFront());
        check(disk(read).equals(t),"overwrote damage");
        corruptions++;
    }
    private static CompoundTag first(CompoundTag t){
        return t.getCompound("clash").getList("men",Tag.TAG_COMPOUND).getCompound(0);
    }
    private static WestCampaign dispatch(SandFront f)throws IOException{
        var c=new WestCampaign(WORLD);
        c.step(14400,f);check(c.plan()==Plan.DETOUR,"prior march");var march=c.batch();
        for(int i=14401;i<16400;i++){
            f.campaign(i,false,false,0);c.step(i,f);
            check(c.batch().equals(march)&&c.fight()==null,"no preemption");
        }
        check(f.opened()==16000,"real ford clock");
        f.campaign(16400,false,false,0);c.step(16400,f);
        check(!c.batch().equals(march)&&c.plan()==Plan.BATTLE&&c.fight().opened()==17400,"call");
        return reload(c);
    }
    private static void volunteer(WestCampaign c,boolean sign){
        var w=c.fight();
        check(w.ally(HERO)==0&&!w.permits(HERO,17401),"neutral");
        check(!w.join(null,1,16500)&&!w.join(new UUID(0,0),1,16500)&&!w.join(HERO,3,16500)&&
                !w.join(HERO,1,16399)&&!w.join(HERO,1,18900),"invalid contract");
        if(!sign)return;
        check(c.meet(HERO)&&w.join(HERO,1,17100),"sign on");
        check(!w.join(STRANGER,1,17101)&&!w.join(HERO,2,17102)&&w.ally(STRANGER)==0,"no double membership");
        check(!w.permits(HERO,17399)&&w.permits(HERO,17400),"not before war");
        check(RoadEngagement.west(c,HERO,true)==null,"no early vigor");
    }
    private static void remote()throws IOException{
        var f=new SandFront();var a=dispatch(f);var b=reload(a);
        volunteer(a,false);
        for(int t=16400;t<=18900;t++){
            f.campaign(t,false,false,0);
            a.step(t,f);
            if(t%37==0)a=reload(a);
        }
        b.step(18900,f);
        check(a.phase()==Phase.REST&&a.fight().ended()>17400&&disk(a).equals(disk(b)),"remote catch up");
        int losses=0,arrows=0;
        for(int i=0;i<COUNT;i++){
            losses+=a.fight().hp(i)<20?1:0;
            arrows+=a.fight().spent(i);
        }
        check(losses>=4&&arrows>=8&&a.fight().alive(1)+a.fight().alive(2)<24,"actual remote cost");
        var frozen=disk(a);a.step(18900,f);
        check(disk(a).equals(frozen),"double settlement");
        a.step(25000,f);check(a.phase()==Phase.IDLE,"quiet");
        var was=a.batch();a.step(26400,f);
        check(a.plan()!=Plan.BATTLE&&a.fight()==null&&!was.equals(a.batch()),"next route");
    }
    private static void local()throws IOException{
        var f=new SandFront();var c=dispatch(f);
        volunteer(c,true);c=reload(c);
        var id=c.batch();
        f.campaign(17400,false,true,0);c.step(17400,f);
        var w=c.fight();
        check(c.phase()==Phase.WAR&&w.ally(HERO)==1,"deployment");
        var battle=RoadEngagement.west(c,HERO,true);
        check(battle!=null&&RoadEngagement.west(c,HERO,false)==null&&RoadEngagement.west(c,STRANGER,true)==null,
                "only active volunteer");
        for(int i=0;i<COUNT;i++){
            var group=SandFront.group(id,i);
            int banner=2+SandFront.side(i);
            check(battle.member(banner,i,group)&&!battle.member(banner,i,SandFront.group(STRANGER,i))&&
                    !battle.member(7-banner,i,group),"company");
            var effort=RoadReserve.gate(group,i%6);
            var feet=WestMelee.post(i);
            check(w.updated(i,20,0,feet,effort)&&w.feet(i).equals(feet)&&w.effort(i).points()==100,"identity");
            check(!w.updated(i,20,0,feet,effort),"unchanged snapshot");
        }
        check(!battle.member(3,24,SandFront.group(id,24))&&!battle.member(2,-1,id),"no extra units");
        check(!battle.matches(new RoadEngagement(RoadEngagement.Site.SAND,id).shot(true)),"no shared bolts");
        check(w.updated(0,12,0,null,null)&&w.updated(2,20,1,null,null)&&
                !w.updated(0,13,0,null,null)&&!w.updated(0,6,1,null,null)&&
                !w.updated(2,20,3,null,null)&&!w.updated(2,20,0,null,null),"one way");
        check(!w.updated(0,Float.NaN,0,null,null)&&!w.updated(0,12,0,Vec3.ZERO,RoadReserve.gate(id,0)),"illegal feet");
        bad(c,t->t.remove("clash"));bad(c,t->t.putString("phase","MARCH"));
        bad(c,t->t.putString("order","PASS"));bad(c,t->t.getCompound("clash").putUUID("batch",WORLD));
        bad(c,t->t.getCompound("clash").putInt("side",0));bad(c,t->t.getCompound("clash").putLong("at",1));
        bad(c,t->t.getCompound("clash").putLong("settled",1));bad(c,t->t.getCompound("clash").putInt("period",-1));
        bad(c,t->first(t).putInt("spent",1));bad(c,t->first(t).putFloat("hp",Float.NaN));
        bad(c,t->first(t).putLongArray("effort",new long[4]));bad(c,t->first(t).putDouble("z",Double.NaN));
        bad(c,t->first(t).putDouble("x",0));bad(c,t->first(t).remove("y"));
        // The actual hit above already owns this exchange. Merely
        // observing the next tick must not dirty it a second time.
        check(!w.advance(17401,true,false)&&w.rounds()==0,"handoff");
        c=reload(c);w=c.fight();var before=w.hp(0);
        check(w.advance(17500,false,false)&&w.rounds()==1&&w.hp(0)==before&&w.spent(2)==1,"no double charge");
        check(w.withdraw(HERO)&&!w.withdraw(HERO)&&w.ally(HERO)==0&&!w.join(HERO,2,17502),"withdrawal");
        c=reload(c);w=c.fight();
        check(w.withdrawn(HERO)&&!w.permits(HERO,17501)&&RoadEngagement.west(c,HERO,true)==null,"stood down");
        for(int i=0;i<COUNT;i++)if(SandFront.side(i)==2)
            check(w.updated(i,0,w.spent(i),null,null)&&w.feet(i)==null&&w.effort(i)==null&&
                    !w.updated(i,20,w.spent(i),null,null),"death");
        c.step(17538,f);c=reload(c);
        check(c.phase()==Phase.REST&&c.fight().ended()==17538&&c.fight().winner()==1,"victory");
        check(!c.fight().updated(0,0,0,null,null),"late damage");
        for(int i=0;i<COUNT;i++)if(SandFront.side(i)==2)check(c.fight().hp(i)==0,"stays dead");
    }
    private static void peace()throws IOException{
        var f=new SandFront();var c=dispatch(f);
        c.step(17400,f);
        var peace=new WestClash(c.batch(),c.started());
        check(peace.advance(17450,true,true)&&peace.pact()&&peace.winner()==0,"treaty");
        check(WestClash.read(c.batch(),c.started(),peace.save()).pact(),"durable treaty");
        check(!peace.advance(18900,false,false)&&peace.alive(1)+peace.alive(2)==24,"no late casualties");
    }
    // Start at the same offset as a natural early battle. Save after each
    // four-file batch, then after the first paid local shot and sword cut.
    private static void crossing()throws IOException{
        for(int offset=1;offset<=5;offset++){
            var f=new SandFront();
            var c=new WestCampaign(WORLD);
            int start=180+offset,open=start+1400;
            f.campaign(start,true,false,0);
            f.campaign(start+400,false,false,0);c.step(start+400,f);
            check(c.early()!=null&&c.fight().opened()==open,"early call");
            f.campaign(open,false,false,0);c.step(open,f);
            var remote=reload(c);
            int boundary=open+WestClash.INTERVAL;
            remote.step(boundary,f);
            check(remote.fight().hp(0)<20&&remote.fight().hp(3)<20&&remote.fight().spent(2)==1,"first volley");
            for(int j=0;j<COUNT/WestColumn.ADD_LIMIT;j++){
                int now=boundary-offset+j;
                c.step(now,f);
                c=reload(c);
                var w=c.fight();
                if(now>=boundary)check(w.save().equals(remote.fight().save()),"one remote round per batch");
                else check(w.rounds()==0&&w.spent(2)==0&&w.hp(0)==20,"no early debit");
            }
            var w=c.fight();
            check(!w.updated(0,20,0,null,null)&&!w.updated(2,20,0,null,null),"no stale first file write");
            int now=boundary+23;
            w.advance(now,true,false);
            for(int i:new int[]{0,2}){
                var bar=RoadReserve.gate(SandFront.group(c.batch(),i),i);
                bar.advance(now,false);
                check(bar.commit(i==2)&&!bar.commit(i==2),"single paid action");
                check(w.updated(i,w.hp(i),i==2?2:0,WestMelee.post(i),bar),"real action recorded");
            }
            c=reload(c);w=c.fight();
            check(w.hp(0)==remote.fight().hp(0)&&w.spent(2)==2&&w.effort(0).recovering()&&
                    !w.effort(2).canDraw(),"one debited volley, one shot, one cut");
            for(int i:new int[]{0,2}){
                var bar=w.effort(i);
                bar.advance(now+1,false);
                check(bar.points()==80&&bar.save()[2]==1&&!bar.commit(i==2),"no refund or immediate second action");
            }
            c.step(boundary+WestClash.INTERVAL,f);c=reload(c);
            check(c.fight().hp(0)==w.hp(0)&&c.fight().spent(2)==2&&c.fight().rounds()==2,
                    "leave during paid local round");
            c.step(boundary+2*WestClash.INTERVAL,f);c=reload(c);
            check(c.fight().spent(2)==3&&c.fight().rounds()==3,"remote resumes exactly once");
        }
    }
    private static void unattended(){
        var fate=new java.util.SplittableRandom(141);
        int[] wins=new int[3];
        int survivors=0;
        for(int n=0;n<2048;n++){
            UUID batch=new UUID(fate.nextLong(),fate.nextLong());
            var far=new WestClash(batch,16400);
            far.advance(18900,false,false);
            check(far.ended()!=0,"no battle result");
            wins[far.winner()]++;
            survivors+=far.alive(1)+far.alive(2);
            if(n%16!=0)continue;
            var staggered=new WestClash(batch,16400);
            int split=fate.nextInt(17400,18901);
            staggered.advance(split,false,false);
            var back=WestClash.read(batch,16400,staggered.save());
            back.advance(18900,false,false);
            check(far.save().equals(back.save()),"leaving the area rerolled the outcome");
        }
        check(wins[1]>800&&wins[2]>800&&wins[0]<250,"one-sided unattended fights");
        System.out.println("WEST_UNATTENDED battles=2048 results="+java.util.Arrays.toString(wins)+" survivors="+survivors);
    }
    public static void main(String[] args)throws Exception{
        remote();local();peace();crossing();unattended();
        System.out.println("WEST_CLASH_OK checks="+checks+" invalid="+corruptions+" reloads="+returns);
    }
}
