package cn.crownatlas;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Arrays;
import java.util.HashSet;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.BendJourney.*;
import static cn.crownatlas.BendJourney.Result.*;

/** No world, entity, rendering or wall-clock dependencies. */
public final class BendJourneyCheck {
    private static final UUID ROAD=new UUID(224,179);
    private static int checks,reloads,corrupt;
    private static void check(boolean ok,String why){
        if(!ok)throw new AssertionError("bend "+checks+" "+why);
        checks++;
    }
    private static CompoundTag data(BendJourney j){return j.save(new CompoundTag());}
    private static BendJourney reload(BendJourney j)throws IOException{
        var raw=data(j);var out=new ByteArrayOutputStream();
        NbtIo.writeCompressed(raw,out);
        var r=BendJourney.read(NbtIo.readCompressed(new ByteArrayInputStream(out.toByteArray())));
        check(!r.locked()&&raw.equals(data(r)),"disk round trip "+raw);
        reloads++;return r;
    }
    private static void damaged(BendJourney j,Consumer<CompoundTag> damage){
        var raw=data(j);damage.accept(raw);
        var read=BendJourney.read(raw);
        read.away(50000);read.nearby(50001,true,false);
        check(read.locked()&&!read.warn(50001)&&raw.equals(data(read)),"damage overwritten");
        corrupt++;
    }
    private static void detour()throws IOException{
        var j=reload(new BendJourney(ROAD));
        long start=2*PERIOD;
        j.away(start+DEPART);
        var batch=j.batch();
        check(j.choice(start+FORK-1)&&!j.choice(start+FORK),"fork closes before contact");
        var first=BendRoad.goal(j,PACK,start+DEPART,null);
        check(j.warn(start+FORK-1)&&!j.warn(start+FORK-1),"one decision");
        j=reload(j);
        check(j.warned()&&batch.equals(j.batch())&&!j.choice(start+FORK),"retained");
        j.nearby(start+CONTACT,false,false);
        j.nearby(start+CLEAR+15,false,false);
        check(j.result()==RUNNING,"elapsed time did not pass a stalled animal");
        j.nearby(start+CLEAR+16,false,true);
        check(j.result()==SAFE&&j.opened()<0&&j.hp(PACK)==20,"kept off the fighting line");
        j=reload(j);j.away(start+LIMIT+100);
        check(j.result()==SAFE&&j.placement(PACK,start+LIMIT+100).distanceTo(first)>76,"rejoined road");
        j.away(start+PERIOD);check(j.start()==start+PERIOD&&!batch.equals(j.batch())&&!j.warned(),"next shift");
        check(j.warn(start+PERIOD+DEPART),"next choice");
        j.away(start+PERIOD+CLEAR);
        check(j.result()==SAFE&&j.opened()<0,"unloaded detour");
    }
    private static void contact()throws IOException{
        var j=new BendJourney(ROAD);j.away(DEPART);
        var batch=j.batch();
        j.nearby(DEPART,true,true);
        check(j.opened()==-1&&j.result()==RUNNING,"no encounter at starting post");
        j.nearby(CONTACT,true,false);
        check(j.opened()==CONTACT&&!j.warn(CONTACT),"no switching after blades drawn");
        j.nearby(CONTACT+100,false,false);
        check(j.alive(false)+j.alive(true)==4&&j.hp(0)==20&&j.hp(4)==20,"no phantom strikes on site");
        long now=CONTACT+101;
        var at=BendRoad.point(1813,6);
        var strength=j.energy(0);strength.advance(now,false);
        check(strength.commit(false),"real effort");
        j.nearby(now,true,false);
        j.hit(3,14,now);j.hit(3,19,now);j.hit(3,Float.NaN,now);j.hit(PACK,0,now);
        j.record(0,at,strength,now);
        j.record(PACK,BendRoad.point(1803,5.5),null,now);
        j=reload(j);
        check(Arrays.equals(j.energy(0).save(),strength.save())&&j.placement(0,now+1).equals(at)&&
                j.hp(3)==14&&j.hp(PACK)==20,"real feet, life and fatigue");
        check(j.placement(0,now+41).subtract(at).horizontalDistance()<.18,"no early relocation");
        damaged(j,t->t.putInt("version",2));
        damaged(j,t->t.putLong("start",1));
        damaged(j,t->t.putUUID("batch",ROAD));
        damaged(j,t->t.putLong("next",1));
        damaged(j,t->t.putLong("tick",0));
        damaged(j,t->t.putString("result","LOSS"));
        damaged(j,t->t.getCompound("body0").putDouble("x",0));
        damaged(j,t->t.getCompound("body0").putLongArray("effort",new long[]{50,2}));
        damaged(j,t->t.getCompound("body4").putLongArray("effort",new long[]{20,0,0,0,4,0,0}));
        damaged(j,t->t.getCompound("body2").putFloat("hp",1));
        damaged(j,t->t.getCompound("body3").putFloat("hp",Float.NaN));
        damaged(j,t->t.remove("body4"));
        var resumed=reload(j);resumed.away(now+35);
        check(resumed.hp(3)==14&&resumed.hp(4)==20&&resumed.hp(0)==20&&resumed.hp(1)==20,"no double billing");
        resumed.away(now+36);
        check(resumed.hp(3)+resumed.hp(4)+resumed.hp(0)+resumed.hp(1)==69,"one offsite swing");
        var win=reload(j);win.hit(3,0,now+1);win.hit(4,0,now+2);win.hit(1,0,now+3);
        check(win.result()==WIN&&win.hp(1)==20&&BendRoad.mile(win.placement(PACK,now+500))>1850,"delivered");
        var loss=reload(j);loss.hit(0,0,now+1);loss.hit(1,0,now+2);
        check(loss.result()==LOSS&&BendRoad.side(loss.placement(PACK,now+500))>15,"captured");
        var draw=reload(j);draw.nearby(LIMIT,false,false);
        check(draw.result()==HOLD&&draw.hp(3)==14,"survivors disengage");
        for(var old:new BendJourney[]{win,loss,draw}){
            var back=reload(old);
            back.away(PERIOD-1);back.hit(0,0,PERIOD-1);
            check(back.result()==old.result()&&back.hp(0)==old.hp(0)&&batch.equals(back.batch()),"cannot refight");
        }
    }
    private static void geometry(){
        var j=new BendJourney(ROAD);j.away(DEPART);j.warn(DEPART);
        var arrived=new HashSet<Integer>();
        for(int i=0;i<=PACK;i++){
            Vec3 last=null;
            for(int t=DEPART;t<=LIMIT;t++){
                var at=BendRoad.goal(j,i,t,null);
                double mile=BendRoad.mile(at),side=BendRoad.side(at);
                check(side>4&&side<17.5&&at.y>90&&at.y<110,"shoulder "+i+" "+at+" "+side);
                if(last!=null)check(at.subtract(last).horizontalDistance()<1&&Math.abs(at.y-last.y)<=1.5,"cliff "+at);
                if(mile>=1810&&mile<=1824){
                    check(!BendRoad.field(at)&&side>15,"not on bandits' lane");
                    arrived.add(i);
                }
                last=at;
            }
        }
        check(arrived.size()==3&&BendRoad.field(BendRoad.point(1814,7))&&
                !BendRoad.field(BendRoad.point(1814,0)),"open centre");
    }
    public static void main(String[] args)throws IOException{
        geometry();detour();contact();
        int wins=0,losses=0,holds=0;
        for(int k=1;k<=512;k++){
            var a=new BendJourney(new UUID(1,k));var b=new BendJourney(new UUID(1,k));
            a.away(LIMIT);
            for(int i=0;i<LIMIT;i+=73){
                b.away(i);
                if(i==73*53)b=reload(b);
            }
            b.away(LIMIT);
            check(a.ended()==b.ended()&&a.result()==b.result()&&a.opened()==CONTACT&&a.ended()>CONTACT,"clock split");
            for(int i=0;i<SIZE;i++)check(a.hp(i)==b.hp(i)&&(i==PACK||
                    Arrays.equals(a.energy(i).save(),b.energy(i).save())),"away replay");
            switch(a.result()){
                case LOSS->losses++;case WIN->wins++;case HOLD->holds++;
                default->throw new AssertionError("offsite fight unresolved");
            }
        }
        var late=new BendJourney(ROAD);
        late.away(60000000003600L);
        check(late.start()==60000000000000L&&late.result()==RUNNING&&wins>0&&losses>0,"skip inactive schedules");
        System.out.printf("BEND_OK checks=%d reloads=%d corrupt=%d win=%d loss=%d hold=%d%n",
                checks,reloads,corrupt,wins,losses,holds);
    }
}
