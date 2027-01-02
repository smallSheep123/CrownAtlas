package cn.crownatlas;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;

import static cn.crownatlas.WestCampaign.*;
import static cn.crownatlas.WestRoute.Plan;

/** The live-body handover is exercised separately by regional_west_camp.
 * Here the actual ford clock, old saves, simultaneous rosters and
 * read-only failures can be checked without a client or a Level. */
public final class WestCampCheck {
    private static final UUID WORLD=new UUID(217,1),VISITOR=new UUID(217,2);
    private static final long FIRST_DETOUR=14400,CALL=16400;
    private static int checks,corrupt,loads;
    private static void check(boolean ok,String why){
        if(!ok)throw new AssertionError("west camp "+checks+" "+why);
        checks++;
    }
    private static CompoundTag disk(WestCampaign c){return c.save(new CompoundTag());}
    private static boolean same(CompoundTag a,CompoundTag b){
        // A NaN DoubleTag does not equal its own freshly decoded value.
        return a.equals(b)||a.toString().contains("NaN")&&a.toString().equals(b.toString());
    }
    private static WestCampaign load(CompoundTag t)throws Exception{
        var out=new ByteArrayOutputStream();NbtIo.writeCompressed(t,out);
        var file=NbtIo.readCompressed(new ByteArrayInputStream(out.toByteArray()));
        var c=read(file);loads++;
        check(same(t,disk(c)),"lossy disk round trip");
        return c;
    }
    private static void damage(CompoundTag current,Consumer<CompoundTag> change)throws Exception{
        var tag=current.copy();change.accept(tag);
        var broken=load(tag);
        check(broken.locked(),"accepted corrupt data "+corrupt);
        broken.step(20000,new SandFront());
        check(!broken.meet(VISITOR)&&same(tag,disk(broken)),"replaced a broken record");corrupt++;
    }
    private static ListTag rows(CompoundTag t){return t.getCompound("camp").getList("slots",Tag.TAG_COMPOUND);}
    private static CompoundTag roster(CompoundTag current,int side){
        var t=current.copy();var camp=new CompoundTag();var slots=new ListTag();
        camp.putLong("departure",FIRST_DETOUR);camp.putLong("called",CALL);
        camp.putString("order","DETOUR");camp.putUUID("owner",VISITOR);
        camp.putUUID("batch",battleId(WORLD,FIRST_DETOUR));
        for(int i=0;i<COUNT;i++)if(SandFront.side(i)==side){
            var at=WestRoute.at(i,Plan.DETOUR,WestRoute.duration(Plan.DETOUR));
            var row=new CompoundTag();row.putInt("slot",i);
            row.putDouble("x",at.x);row.putDouble("y",at.y);row.putDouble("z",at.z);
            slots.add(row);
        }
        camp.put("slots",slots);t.putInt("v",5);t.put("camp",camp);return t;
    }
    public static void main(String[] args)throws Exception{
        var front=new SandFront();var c=new WestCampaign(WORLD);
        c.step(FIRST_DETOUR,front);var prior=c.batch();
        check(c.plan()==Plan.DETOUR&&c.phase()==Phase.MARCH&&c.meet(VISITOR),"not the actual detour");
        check(!WestCamp.ready(c,CALL),"marching order interrupted");
        front.step(16000,true,0);
        for(long t=16000;t<CALL;t++){
            c.step(t,front);
            check(WestCamp.ready(c,CALL)==(t>=16062),"formation still walking "+t);
            check(c.batch().equals(prior)&&!c.orderAvailable(front,t),"early order");
        }
        check(disk(c).getInt("v")==1&&!load(disk(c)).locked(),"old crossing");
        for(var plan:Plan.values()){
            int rest=WestRoute.duration(plan)+80;
            check(!WestCamp.ordinary(FIRST_DETOUR,plan,FIRST_DETOUR+rest-1),"stole march");
            check(WestCamp.ordinary(FIRST_DETOUR,plan,FIRST_DETOUR+rest)==(plan!=Plan.BATTLE),"eligible plan");
            check(!WestCamp.ordinary(FIRST_DETOUR+1,plan,CALL)&&
                    !WestCamp.ordinary(FIRST_DETOUR,plan,FIRST_DETOUR+PERIOD),"bad origin");
        }
        var before=disk(c);
        for(int delay:new int[]{0,1,199,200}){
            var copy=load(before);copy.step(CALL+delay,front);
            check((copy.plan()==Plan.BATTLE)==(delay<200),"changed dispatch window "+delay);
        }
        c.step(CALL,front);
        check(!c.met(VISITOR)&&c.started()==CALL&&c.fight()!=null&&c.orderAvailable(front,CALL)&&
                !WestCamp.ready(c,CALL)&&disk(c).getInt("v")==2,"failed open-road order");
        var current=disk(c);
        for(int side=1;side<=2;side++){
            var held=load(roster(current,side));var camp=held.scene.camp;
            check(!held.locked()&&camp.count()==12&&prior.equals(camp.batch())&&
                    !camp.batch().equals(held.batch())&&!held.met(VISITOR)&&held.scene.vacant(),"camp became live army");
            check(camp.marching()&&!camp.hostile(null,null)&&!held.scene.attended(held.batch()),
                    "old bodies changed war authority");
            for(int i=0;i<COUNT;i++)check(camp.inCompany(i)==(SandFront.side(i)==side)&&
                    !SandFront.group(held.batch(),i).equals(SandFront.group(prior,i)),"wrong soldier identity");
            held.scene.clear();
            check(camp.count()==12,"disconnect erased roster");
            for(int i=0;i<COUNT;i++)if(SandFront.side(i)==side){
                int n=camp.count();camp.forget(i);camp.forget(i);
                check(camp.count()==n-1&&!camp.inCompany(i),"duplicate release");
                var saved=load(disk(held));
                check(saved.scene.camp.count()==n-1&&!saved.locked()&&!saved.scene.camp.inCompany(i),
                        "released slot came back");
            }
            check(current.equals(disk(held))&&camp.batch()==null,"did not return to v2");
        }
        var t=roster(current,1);
        damage(t,n->n.putInt("v",2));
        damage(t,n->n.remove("camp"));
        damage(t,n->n.getCompound("camp").putLong("departure",14401));
        damage(t,n->n.getCompound("camp").putLong("called",17000));
        damage(t,n->n.getCompound("camp").putLong("called",16000));
        damage(t,n->n.getCompound("camp").putUUID("owner",new UUID(0,0)));
        damage(t,n->n.getCompound("camp").putUUID("batch",c.batch()));
        damage(t,n->n.getCompound("camp").putString("order","BATTLE"));
        damage(t,n->rows(n).clear());
        damage(t,n->rows(n).getCompound(0).putInt("slot",-1));
        damage(t,n->rows(n).getCompound(0).putInt("slot",24));
        damage(t,n->rows(n).getCompound(1).putInt("slot",0));
        damage(t,n->rows(n).getCompound(1).putInt("x",11574));
        damage(t,n->rows(n).getCompound(0).putDouble("y",Double.POSITIVE_INFINITY));
        damage(t,n->rows(n).getCompound(0).putDouble("z",0));
        damage(t,n->rows(n).getCompound(0).putDouble("x",Double.NaN));
        damage(t,n->rows(n).getCompound(0).remove("x"));
        damage(t,n->{var duplicate=rows(n).getCompound(0).copy();duplicate.putInt("slot",1);rows(n).set(1,duplicate);});
        damage(t,n->n.getCompound("camp").putInt("unknown",1));
        check(!WestCamp.left(35*35,false)&&WestCamp.left(35*35+.1,false)&&
                !WestCamp.left(81*81,true)&&WestCamp.left(81*81+.1,true),"sight hysteresis");
        for(int total=0;total<=48;total++)for(int added=0;added<=4;added++){
            int inc=WestCamp.room(total,added);
            check(inc+total<=Math.max(32,total)&&inc+added<=4&&inc>=0,"shared budget");
        }
        var held=load(t);var field=load(current);
        for(int now=16401;now<=19400;now++){
            front.step(now,false,0);field.step(now,front);held.step(now,front);
            check(field.phase()==held.phase()&&field.batch().equals(held.batch())&&
                    field.fight().winner()==held.fight().winner(),"changed distant resolution");
            if(now%281==0)held=load(disk(held));
        }
        check(held.fight().ended()>0&&!WestCamp.ready(held,19401)&&
                held.fight().save().equals(field.fight().save()),"changed casualties");
        System.out.println("WEST_CAMP_OK checks="+checks+" reloads="+loads+" bad="+corrupt+
                " handover=16400 remote=same sides=2 released=v2");
    }
}
