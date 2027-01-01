package cn.crownatlas;

import cn.crownatlas.conflict.Conflict;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.WestCampaign.*;
import static cn.crownatlas.WestRoute.*;
import static java.lang.Math.*;

/** Run without a client. The wound, treatment, victory, retreat, north
 * order and save/reload all go through their ordinary rule methods. */
public final class WestGuideCheck {
    private static final UUID WORLD=new UUID(159,9),HERO=new UUID(159,2),OTHER=new UUID(159,3);
    private static final int OFFICER=67;
    private static int tests,loads;
    private static void check(boolean ok,String why){
        tests++;if(!ok)throw new AssertionError(why);
    }
    private static CompoundTag disk(WestCampaign c){return c.save(new CompoundTag());}
    private static WestCampaign reload(WestCampaign c){
        var row=disk(c);var restored=WestCampaign.read(row);
        check(!restored.locked()&&row.equals(disk(restored)),"changed march");
        loads++;return restored;
    }
    private static void reject(WestCampaign c,Consumer<CompoundTag> corrupt){
        var row=disk(c);corrupt.accept(row);
        var broken=WestCampaign.read(row);
        check(broken.locked()&&row.equals(disk(broken)),"damaged order accepted");
    }
    private static SandFront treat(SandFront f,long start,int i,boolean killed){
        long open=start+SandFront.MUSTER;
        check(f.step(start,true,0)&&f.join(HERO,SandFront.side(i))&&f.step(open,true,0),"volunteer");
        var id=f.batch();
        if(SandFront.bow(i))check(f.shot(id,i,1),"used arrow");
        check(f.wound(id,i,7)&&f.bandage(id,HERO,i,open+17,7,true)&&f.hp(i)==13,"real dressing");
        check(WestGuide.survivor(f)==null,"early notice");
        check(f.wound(id,i,killed?0:11),"later injury");
        check(f.step(open+SandFront.BATTLE,true,1)&&f.phase()==Conflict.Phase.TRUCE,"missing truce");
        var copy=SandFront.read(f.save(new CompoundTag()));
        check(!copy.locked()&&copy.dressing().patient()==i,"lost the injured man");
        return copy;
    }
    private static WestCampaign proposal(SandFront f){
        long due=WestGuide.departure(f.tick());
        var c=new WestCampaign(WORLD);
        c.step(due-1,f);
        check(c.guide()==null,"one patrol too soon");
        c.step(due,f);
        c=reload(c);
        var g=c.guide();
        check(c.phase()==Phase.MARCH&&c.plan()==Plan.PASS&&c.fight()==null&&g!=null&&
                !g.north()&&g.matches(f)&&g.helper.equals(HERO)&&g.patient==f.dressing().patient()&&
                g.inCompany(g.patient)&&!g.inCompany(g.patient+1)&&!g.hostile(null,null),"bad pickup");
        check(g.source.equals(f.batch())&&f.hp(g.patient)==11&&f.spent(g.patient)==(SandFront.bow(g.patient)?1:0)
                &&SandFront.group(g.source,g.patient).equals(SandFront.group(f.batch(),f.dressing().patient()))&&
                !g.source.equals(c.batch()),"duplicate identity or fresh kit");
        check(disk(c).getInt("v")==3&&g.offer(c,HERO,OFFICER,due)==null,"unasked for");
        return c;
    }
    private static WestCampaign accept(WestCampaign c){
        long due=c.started();var g=c.guide();
        check(c.meet(HERO)&&g.offer(c,OTHER,OFFICER,due)==null&&
                g.offer(c,HERO,OFFICER,due+WestGuide.DEADLINE)==null,"uninvited");
        long t=due+WestGuide.MEETING;
        var bid=g.offer(c,HERO,OFFICER,t);
        check(bid!=null&&!c.north(bid,HERO,OFFICER,t+7)&&!c.north(bid,HERO,OFFICER+1,t+9)&&
                !c.north(bid,OTHER,OFFICER,t+9)&&!c.north(bid,HERO,OFFICER,t+201)&&
                !reload(c).north(bid,HERO,OFFICER,t+9),"stale approval");
        var late=g.offer(c,HERO,OFFICER,due+365);
        check(late!=null&&late.through()==due+WestGuide.DEADLINE&&
                !c.north(late,HERO,OFFICER,late.through()+1),"late turn");
        check(c.plan()==Plan.PASS&&c.north(bid,HERO,OFFICER,t+14)&&!c.north(bid,HERO,OFFICER,t+24),
                "duplicate confirmation");
        c=reload(c);
        check(c.plan()==Plan.DETOUR&&c.guide().north()&&c.guide().offer(c,HERO,OFFICER,t+28)==null,
                "lost confirmation");
        reject(c,n->n.putString("order","PASS"));
        reject(c,n->n.remove("met"));
        reject(c,n->n.getCompound("guide").putLong("sent",late.through()+1));
        reject(c,n->n.getCompound("guide").putInt("patient",3));
        reject(c,n->n.getCompound("guide").putLong("closed",due));
        reject(c,n->n.getCompound("guide").remove("source"));
        reject(c,n->n.putInt("v",1));
        return c;
    }
    private static double distance(Vec3 a,Vec3 b){return a.subtract(b).horizontalDistance();}
    private static void follow(WestCampaign c,SandFront f){
        var g=c.guide();var p=WestGuide.WAIT;
        var remote=p;double nearest=20,worst=0;
        int tail=WestGuide.TAIL;
        int end=duration(Plan.DETOUR)+80;
        boolean merged=false;
        for(int t=0;t<end;t++){
            c.step(c.started()+t,f);
            if(t%53==0||t==815||t==821||t==826)c=reload(c);
            var projected=c.guide().at(t);
            check(projected.equals(g.at(t))&&distance(projected,remote)<.161,"jump after reload "+t);
            remote=projected;
            var previous=at(tail-1,Plan.DETOUR,t);
            var goal=g.goal(t,p,previous);
            double d=distance(goal,p);
            if(d>.32)p=p.lerp(goal,min(.16,d)/d);
            if(previous.x<WestGuide.WAIT.x+1)check(p.equals(WestGuide.WAIT),"moved ahead of tail");
            if(p.x>11460&&p.x<11480&&abs(p.z-7992.5)<.35)merged=true;
            for(int i=0;i<COUNT;i++)if(i!=tail)nearest=min(nearest,distance(p,at(i,Plan.DETOUR,t)));
            worst=max(worst,distance(p,remote));
        }
        var last=at(tail,Plan.DETOUR,end);
        check(merged&&distance(p,last)<=.34&&nearest>1&&worst<1.5&&g.response(p,end).equals("guide.home"),
                "bad join nearest="+nearest+" deviation="+worst+" arrived="+p+" target="+last);
        check(g.goal(820,WestGuide.WAIT,at(tail-1,Plan.DETOUR,770)).equals(WestGuide.WAIT),
                "walked through a delayed company");
        c.step(c.started()+end,f);
        check(c.phase()==Phase.REST&&reload(c).guide().matches(f),"lost at east camp");
        c.step(c.started()+PERIOD,f);
        check(c.guide()==null&&disk(c).getInt("v")==1,"second rendezvous");
    }
    private static void schedules(){
        for(long close=1400;close<88000;close++){
            long due=WestGuide.departure(close);
            check(due>=close+WestClash.LIMIT+CAMP&&due+duration(Plan.DETOUR)+80+CAMP<close+SandFront.REST&&
                    due>=SandFront.FIRST&&(due-FIRST)%PERIOD==0,"no quiet slot at "+close);
        }
        for(int t=0;t<=WestGuide.DEADLINE;t++)for(int i=0;i<COUNT;i++){
            var before=at(i,Plan.PASS,t);
            check(before.equals(at(i,Plan.DETOUR,t))&&goal(i,Plan.PASS,t,before).equals(goal(i,Plan.DETOUR,t,before)),
                    "route already split "+t);
        }
        var f=new SandFront();
        var c=new WestCampaign(WORLD);
        c.step(14400,f);
        check(c.plan()==Plan.DETOUR&&c.guide()==null,"regular detour changed");
        f.step(16000,true,0);c.step(16399,f);c.step(16400,f);
        check(c.plan()==Plan.BATTLE&&c.fight()!=null&&c.guide()==null,"battle displaced");
        check(f.join(HERO,1)&&f.step(17400,true,0)&&f.wound(f.batch(),2,5)&&
                f.bandage(f.batch(),HERO,2,17417,5,false),"treat through dispatch");
        f.step(18900,true,1);
        c.step(18900,f);
        check(c.phase()==Phase.REST&&disk(c).getInt("v")==2&&c.guide()==null,"active army overwritten");
        c=reload(c);
        c.step(26400,f);
        check(c.guide()!=null&&c.guide().patient==2&&c.fight()==null,"previous clash blocked the next road");
    }
    public static void main(String[] args){
        schedules();
        for(var empty:new SandFront[]{new SandFront(),treat(new SandFront(),830,2,true),
                treat(new SandFront(),16000,5,false)}){
            var c=new WestCampaign(WORLD);
            c.step(26400,empty);
            check(c.guide()==null&&c.plan()==Plan.PASS&&disk(c).getInt("v")==1,"absent, dead or wrong side");
        }
        var first=treat(new SandFront(),570,2,false);
        var c=proposal(first);
        var g=c.guide();
        check(c.meet(HERO)&&g.offer(c,HERO,OFFICER,c.started()+160)!=null&&
                g.response(g.at(160),160).equals("guide.waiting"),"first inquiry");
        c.step(c.started()+duration(Plan.PASS)+80,first);
        check(c.phase()==Phase.REST&&c.plan()==Plan.PASS&&!reload(c).guide().north()&&
                g.at(1700).equals(WestGuide.WAIT)&&g.response(g.at(1700),1700).equals("guide.declined"),
                "automatically accepted");
        for(int i:new int[]{0,1,2,18,19,20}){
            var f=treat(new SandFront(),16000,i,false);
            var start=f.save(new CompoundTag());
            check(!g.matches(f),"foreign army");
            follow(accept(proposal(f)),f);
            check(start.equals(f.save(new CompoundTag())),"changed battle");
        }
        var large=new SandFront();
        long second=16000;
        for(int j=0;j<2;j++){
            check(large.step(second,true,0)&&large.step(second+SandFront.MUSTER+SandFront.BATTLE,true,1),"prepare wings");
            second=large.tick()+SandFront.REST;
        }
        var flank=treat(large,second,44,false);
        check(flank.relief()&&proposal(flank).guide().number()==24,"wrong outer wing");
        follow(accept(proposal(flank)),flank);
        System.out.println("WEST_GUIDE_OK checks="+tests+" reloads="+loads+" max=24 pass=11 north=12");
    }
}
