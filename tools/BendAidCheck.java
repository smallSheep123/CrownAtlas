package cn.crownatlas;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.world.entity.player.Player;
import static cn.crownatlas.BendAid.*;
import static cn.crownatlas.BendJourney.*;

public final class BendAidCheck {
    private static final UUID HERO=new UUID(234,1),ROAD=new UUID(234,2);
    private static int checks,files;
    private static void check(boolean ok,String why){
        if(!ok)throw new AssertionError("aid "+checks+" "+why);
        checks++;
    }
    private static CompoundTag disk(CompoundTag src)throws IOException{
        var out=new ByteArrayOutputStream();NbtIo.writeCompressed(src,out);
        var dst=NbtIo.readCompressed(new ByteArrayInputStream(out.toByteArray()));
        check(src.equals(dst),"tag round trip");files++;return dst;
    }
    private static BendJourney disk(BendJourney run)throws IOException{
        var dto=disk(run.save(new CompoundTag()));var next=BendJourney.read(dto);
        check(!next.locked()&&dto.equals(next.save(new CompoundTag()))&&dto.getInt("version")==1,"legacy bend");
        return next;
    }
    public static void main(String[] args)throws Exception{
        for(var s:State.values())for(int i=-1;i<7;i++)for(int mask=0;mask<4;mask++){
            boolean sword=(mask&1)!=0,close=(mask&2)!=0;
            check(admits(s,i,sword,close)==((i==3||i==4)&&close&&(s==State.IN||s==State.OPEN&&sword)),
                    "not an unambiguous decision");
        }
        check(inside(BendRoad.point(1812,7))&&!inside(BendRoad.point(1830,7))&&
                !inside(BendRoad.point(1812,7).add(0,40,0)),"field perimeter");
        var run=new BendJourney(ROAD);var data=new CompoundTag();
        run.away(DEPART);UUID batch=run.batch();
        check(state(data,HERO,batch)==State.OPEN,"initial observer");
        check(!engage(data,HERO,run,DEPART,true,20,12)&&data.isEmpty(),"provocation on the road");
        var warned=disk(run);check(warned.warn(FORK-1),"warn");
        warned.nearby(CLEAR,false,true);
        check(warned.result()==BendJourney.Result.SAFE&&!engage(data,HERO,warned,CLEAR,true,20,12),"safe detour");
        run.nearby(CONTACT,true,false);
        check(live(run,CONTACT)&&!live(run,CONTACT-1)&&!live(run,LIMIT),"closed battle");
        check(!engage(data,HERO,run,CONTACT,false,20,14),"cancelled attack");
        for(float after:new float[]{-1f,Float.NaN,Float.POSITIVE_INFINITY,20,22})
            check(!engage(data,HERO,run,CONTACT,true,20,after)&&data.isEmpty(),"unchanged health or invalid hit");
        var key=new RoadEngagement(RoadEngagement.Site.BEND,batch);
        for(int i=0;i<7;i++)for(int banner=0;banner<9;banner++)
            check(key.member(banner,i,batch)==(i>=3&&i<=4&&banner==7),"other roster entered");
        check(!key.escort()&&!key.member(7,3,ROAD)&&!key.matches(RoadEngagement.picket(batch).shot(true)),
                "sharing casualties or payment");
        check(engage(data,HERO,run,CONTACT,true,20,14),"first real hit");
        run.hit(3,14,CONTACT);run=disk(run);data=disk(data);
        check(state(data,HERO,batch)==State.IN&&state(data,ROAD,batch)==State.DAMAGED&&run.hp(3)==14,
                "wrong participant after login");
        check(!engage(data,HERO,run,CONTACT+8,true,14,10),"duplicate enlistment");
        // Same field reserve on both sides of a reconnect; no job record or promotion.
        var profile=RoadEffort.profile(data,HERO,true);var effort=RoadEffort.field(HERO,profile,CONTACT);
        check(effort.swing()&&effort.swing()&&effort.points()==80&&RoadEffort.rank(profile)==0&&
                !profile.contains("fight"),"duplicate payment");
        data=disk(data);profile=RoadEffort.profile(data,HERO,false);
        check(RoadEffort.field(HERO,profile,CONTACT+100).points()==80&&state(data,HERO,batch)==State.IN,"free recovery");
        var clone=new CompoundTag();
        clone.put(Player.PERSISTED_NBT_TAG,data.getCompound(Player.PERSISTED_NBT_TAG).copy());
        check(state(clone,HERO,batch)==State.OUT&&!engage(clone,HERO,run,CONTACT+100,true,14,8),"respawn re-entry");
        check(leave(data,HERO,batch)&&!leave(data,HERO,batch),"one withdrawal");
        data=disk(data);check(state(data,HERO,batch)==State.OUT&&
                !engage(data,HERO,run,CONTACT+60,true,14,0),"same encounter after going away");
        run.hit(3,0,CONTACT+70);run.hit(4,0,CONTACT+80);run=disk(run);
        check(!engage(new CompoundTag(),HERO,run,CONTACT+81,true,20,0)&&run.result()==BendJourney.Result.WIN&&
                run.hp(3)==0&&run.hp(PACK)==20,"terminal attack");
        run.away(PERIOD+CONTACT);
        check(state(data,HERO,run.batch())==State.OPEN&&run.hp(3)==20&&run.hp(4)==20&&
                engage(data,HERO,run,PERIOD+CONTACT,true,20,0),"new caravan");
        var malformed=disk(data);
        malformed.putString(Player.PERSISTED_NBT_TAG,"x");var unchanged=malformed.copy();
        check(state(malformed,HERO,run.batch())==State.DAMAGED&&
                !engage(malformed,HERO,run,PERIOD+CONTACT,true,20,16)&&unchanged.equals(malformed),"malformed file");
        System.out.println("BEND_AID_OK checks="+checks+" compressed="+files+
                " naturalContact=true lockedReturn=true neutral=true charge=20");
    }
}
